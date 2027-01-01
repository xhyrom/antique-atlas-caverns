package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveRegionStore;
import dev.xhyrom.caverns.core.ChunkSliceProfile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Static facade over {@link CaveRegionStore}. Disk IO runs on a single daemon
 * worker thread so the client render thread never blocks on gzip compression
 * or region file reads.
 */
public final class CaveSliceStore {
	private static final CaveRegionStore STORE = new CaveRegionStore(baseDir(), newIoExecutor());

	private CaveSliceStore() {
	}

	private static Path baseDir() {
		return FabricLoader.getInstance().getGameDir()
			.resolve("data")
			.resolve("antique-atlas-caverns");
	}

	private static ExecutorService newIoExecutor() {
		return Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, "antique-atlas-caverns-io");
			thread.setDaemon(true);
			return thread;
		});
	}

	public static void resetForJoin(String key) {
		STORE.resetForWorld(key);
	}

	public static ChunkSliceProfile getProfile(RegistryKey<World> dimension, ChunkPos pos) {
		return STORE.getProfile(dimension, pos);
	}

	public static boolean isRegionReady(RegistryKey<World> dimension, ChunkPos pos) {
		return STORE.isRegionReady(dimension, pos);
	}

	public static CaveRegionStore.ProfileState profileState(RegistryKey<World> dimension, ChunkPos pos) {
		return STORE.profileState(dimension, pos);
	}

	public static boolean isRegionLoadFailed(RegistryKey<World> dimension, ChunkPos pos) {
		return STORE.isRegionLoadFailed(dimension, pos);
	}

	public static void putProfile(RegistryKey<World> dimension, ChunkPos pos, ChunkSliceProfile profile) {
		STORE.putProfile(dimension, pos, profile);
	}

	public static void tickFlush() {
		STORE.tickFlush();
	}

	public static void flushAll() {
		STORE.flushAll();
	}

	public static boolean flushAllAndWait(long timeoutMs) {
		return STORE.flushAllAndWait(timeoutMs);
	}

	public static void clear() {
		STORE.clear();
	}
}
