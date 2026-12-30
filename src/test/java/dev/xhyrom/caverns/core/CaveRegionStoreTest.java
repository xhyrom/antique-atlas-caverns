package dev.xhyrom.caverns.core;

import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveRegionStoreTest {
	private static final RegistryKey<World> OVERWORLD = RegistryKey.of(RegistryKeys.WORLD, Identifier.of("caverns_test", "overworld"));
	private static final ChunkPos POS = new ChunkPos(3, 5);

	@TempDir
	Path tempDir;

	private static final class QueueExecutor implements Executor {
		final List<Runnable> tasks = new ArrayList<>();

		@Override
		public void execute(Runnable command) {
			tasks.add(command);
		}

		void runAll() {
			List<Runnable> copy = new ArrayList<>(tasks);
			tasks.clear();
			copy.forEach(Runnable::run);
		}
	}

	private static ChunkSliceProfile profile(int floorY) {
		@SuppressWarnings("unchecked")
		List<ChunkSliceProfile.Span>[] columns = new List[256];
		for (int i = 0; i < 256; i++) columns[i] = List.of();
		columns[0] = List.of(new ChunkSliceProfile.Span((short) floorY, (short) (floorY + 4), (short) 0, (short) 0, ChunkSliceProfile.FLUID_NONE));
		return new ChunkSliceProfile(new String[]{"minecraft:stone"}, new String[]{"minecraft:plains"}, columns);
	}

	private static void assertProfileEquals(ChunkSliceProfile expected, ChunkSliceProfile actual) {
		assertNotNull(actual);
		assertEquals(expected.blocks()[0], actual.blocks()[0]);
		assertEquals(expected.columns()[0], actual.columns()[0]);
	}

	@Test
	void getProfileDoesNotBlockOnDiskIoAndLoadsAfterExecutorRuns() throws IOException {
		CaveRegionStore writer = new CaveRegionStore(tempDir, Runnable::run);
		writer.resetForWorld("world");
		writer.putProfile(OVERWORLD, POS, profile(-20));
		writer.flushAll();

		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore reader = new CaveRegionStore(tempDir, queued);
		reader.resetForWorld("world");

		assertTrue(queued.tasks.isEmpty(), "reset must not block on load");
		assertNull(reader.getProfile(OVERWORLD, POS), "getProfile must not run blocking IO on the caller thread");
		assertFalse(reader.isRegionReady(OVERWORLD, POS));
		queued.runAll();

		assertTrue(reader.isRegionReady(OVERWORLD, POS));
		assertProfileEquals(profile(-20), reader.getProfile(OVERWORLD, POS));
	}

	@Test
	void flushRunsOnExecutorAndRoundTrips() {
		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore store = new CaveRegionStore(tempDir, queued);
		store.resetForWorld("world");
		store.putProfile(OVERWORLD, POS, profile(12));
		store.flushAll();

		assertFalse(Files.exists(tempDir.resolve("world/caverns_test_overworld/r.0.0.bin")), "flush must hand off IO to the executor");
		queued.runAll();
		assertTrue(Files.exists(tempDir.resolve("world/caverns_test_overworld/r.0.0.bin")));

		CaveRegionStore direct = new CaveRegionStore(tempDir, Runnable::run);
		direct.resetForWorld("world");
		assertProfileEquals(profile(12), direct.getProfile(OVERWORLD, POS));
	}

	@Test
	void tickFlushWaitsForInterval() {
		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore store = new CaveRegionStore(tempDir, queued);
		store.resetForWorld("world");
		store.putProfile(OVERWORLD, POS, profile(1));
		queued.runAll(); // settle the async region load scheduled by putProfile
		queued.tasks.clear();
		int interval = CaveRegionStore.flushIntervalTicks();
		for (int i = 0; i < interval - 1; i++) store.tickFlush();
		assertTrue(queued.tasks.isEmpty());
		store.tickFlush();
		assertEquals(1, queued.tasks.size());
	}

	@Test
	void resetForWorldIgnoresStaleLoadCompletions() {
		CaveRegionStore writer = new CaveRegionStore(tempDir, Runnable::run);
		writer.resetForWorld("world_a");
		writer.putProfile(OVERWORLD, POS, profile(7));
		writer.flushAll();

		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore store = new CaveRegionStore(tempDir, queued);
		store.resetForWorld("world_a");
		assertNull(store.getProfile(OVERWORLD, POS));
		store.resetForWorld("world_b");
		queued.runAll();

		assertNull(store.getProfile(OVERWORLD, POS), "stale world_a load must not leak into world_b");
		queued.runAll();
		assertNull(store.getProfile(OVERWORLD, POS));
	}

	@Test
	void scannedProfileSurvivesMergeWithOlderDiskLoad() {
		CaveRegionStore writer = new CaveRegionStore(tempDir, Runnable::run);
		writer.resetForWorld("world");
		writer.putProfile(OVERWORLD, POS, profile(-30));
		writer.flushAll();

		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore store = new CaveRegionStore(tempDir, queued);
		store.resetForWorld("world");
		assertNull(store.getProfile(OVERWORLD, POS)); // schedules async load
		store.putProfile(OVERWORLD, POS, profile(40)); // newer scanned profile
		queued.runAll();

		assertProfileEquals(profile(40), store.getProfile(OVERWORLD, POS));
	}
}
