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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveRegionStoreDurabilityTest {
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

	@Test
	void duplicateFlushWhileWritingDoesNotQueueSecondWrite() {
		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore store = new CaveRegionStore(tempDir, queued);
		store.resetForWorld("world");
		store.putProfile(OVERWORLD, POS, profile(-20));
		queued.tasks.clear();

		store.flushAll();
		assertEquals(1, queued.tasks.size());
		store.flushAll();
		assertEquals(1, queued.tasks.size(), "in-flight write must coalesce");
		queued.runAll();
		store.flushAll();
		assertTrue(queued.tasks.isEmpty(), "completed write must not be resubmitted");

		store.putProfile(OVERWORLD, POS, profile(-21));
		store.flushAll();
		assertEquals(1, queued.tasks.size(), "new change must schedule a new write");
	}

	@Test
	void failedWriteKeepsDirtyForNextFlush() throws IOException {
		Path blocked = tempDir.resolve("blocked");
		Files.writeString(blocked, "not a directory");
		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore store = new CaveRegionStore(blocked, queued);
		store.resetForWorld("world");
		store.putProfile(OVERWORLD, POS, profile(-20));
		queued.tasks.clear();

		store.flushAll();
		assertEquals(1, queued.tasks.size());
		queued.runAll();
		store.tickFlush();
		assertTrue(queued.tasks.isEmpty(), "failed completion must clear in-flight state without resubmitting on tick");

		Files.delete(blocked);
		Files.createDirectories(blocked);
		store.flushAll();
		assertEquals(1, queued.tasks.size(), "dirty version must still be pending after failure");
	}

	@Test
	void corruptRegionFileIsNotMarkedLoadedAndRetries() throws Exception {
		CaveRegionStore writer = new CaveRegionStore(tempDir, Runnable::run);
		writer.resetForWorld("world");
		writer.putProfile(OVERWORLD, POS, profile(-20));
		writer.flushAll();
		Path file = tempDir.resolve("world/caverns_test_overworld/r.0.0.bin");
		assertTrue(Files.exists(file));
		Files.write(file, new byte[]{1, 2, 3, 4, 5});

		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore reader = new CaveRegionStore(tempDir, queued);
		reader.resetForWorld("world");
		assertEquals(CaveRegionStore.ProfileState.REGION_LOADING, reader.profileState(OVERWORLD, POS));
		assertEquals(1, queued.tasks.size());
		queued.runAll();

		assertFalse(reader.isRegionReady(OVERWORLD, POS), "corrupt file must not be treated as loaded");
		assertEquals(CaveRegionStore.ProfileState.REGION_LOADING, reader.profileState(OVERWORLD, POS));
		assertTrue(queued.tasks.isEmpty(), "retry waits for cooldown");

		Thread.sleep(120L);
		assertEquals(CaveRegionStore.ProfileState.REGION_LOADING, reader.profileState(OVERWORLD, POS));
		assertEquals(1, queued.tasks.size(), "expired cooldown schedules a retry");
	}

	@Test
	void flushAllAndWaitCompletesQueuedWrites() throws Exception {
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			CaveRegionStore store = new CaveRegionStore(tempDir, executor);
			store.resetForWorld("world");
			store.putProfile(OVERWORLD, POS, profile(-20));

			assertTrue(store.flushAllAndWait(2_000L));
			Path file = tempDir.resolve("world/caverns_test_overworld/r.0.0.bin");
			assertTrue(Files.exists(file));
		} finally {
			executor.shutdownNow();
			executor.awaitTermination(2, TimeUnit.SECONDS);
		}
	}

	@Test
	void evictsLeastRecentlyUsedCleanRegions() {
		CaveRegionStore writer = new CaveRegionStore(tempDir, Runnable::run);
		writer.resetForWorld("world");
		for (int region = 0; region < 49; region++) {
			ChunkPos pos = new ChunkPos(region * 32, 0);
			writer.putProfile(OVERWORLD, pos, profile(-20));
		}
		writer.flushAll();

		QueueExecutor queued = new QueueExecutor();
		CaveRegionStore reader = new CaveRegionStore(tempDir, queued);
		reader.resetForWorld("world");
		for (int region = 0; region < 49; region++) {
			ChunkPos pos = new ChunkPos(region * 32, 0);
			reader.profileState(OVERWORLD, pos);
			queued.runAll();
		}
		assertTrue(reader.loadedRegionCount() <= 48, "loaded clean regions must be bounded");
	}
}
