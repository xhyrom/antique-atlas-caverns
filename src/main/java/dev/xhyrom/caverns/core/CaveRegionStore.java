package dev.xhyrom.caverns.core;

import folk.sisby.surveyor.util.RegionPos;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Chunk slice profile storage backed by gzipped region files.
 *
 * <p>All disk IO runs on the supplied executor; callers on the client thread
 * only touch in-memory maps. Region loads and saves are asynchronous, and
 * results are applied to the in-memory state when the calling thread next
 * enters one of the public methods. A generation counter drops completions
 * that belong to a previously joined world.
 */
public final class CaveRegionStore {
	public enum ProfileState {
		READY_PROFILE,
		READY_EMPTY,
		REGION_LOADING
	}

	private static final Logger LOGGER = LogManager.getLogger("Antique Atlas: Caverns");
	private static final int MAGIC = 0x43415631; // CAV1
	private static final int VERSION = 1;
	private static final int FLUSH_INTERVAL_TICKS = 600;

	private final Path baseDir;
	private final Executor executor;
	private final Map<RegionKey, RegionData> regions = new HashMap<>();
	private final Set<RegionKey> loaded = new HashSet<>();
	private final Set<RegionKey> loading = new HashSet<>();
	private final Set<RegionKey> dirty = new HashSet<>();
	private final ConcurrentLinkedQueue<CompletedLoad> completedLoads = new ConcurrentLinkedQueue<>();

	private String worldKey = "unknown";
	private long generation;
	private int ticks;

	public CaveRegionStore(Path baseDir, Executor executor) {
		this.baseDir = baseDir;
		this.executor = executor;
	}

	public static int flushIntervalTicks() {
		return FLUSH_INTERVAL_TICKS;
	}

	private record RegionKey(RegistryKey<World> dimension, int x, int z) {
	}

	private static final class RegionData {
		final Map<Long, ChunkSliceProfile> chunks = new HashMap<>();
	}

	private record CompletedLoad(long generation, RegionKey key, RegionData data) {
	}

	public void resetForWorld(String key) {
		flushDirty();
		generation++;
		regions.clear();
		loaded.clear();
		loading.clear();
		dirty.clear();
		completedLoads.clear();
		ticks = 0;
		worldKey = sanitize(key);
	}

	public ChunkSliceProfile getProfile(RegistryKey<World> dimension, ChunkPos pos) {
		drainCompletedLoads();
		RegionKey key = regionKey(dimension, pos);
		RegionData existing = regions.get(key);
		if (existing != null) {
			ChunkSliceProfile profile = existing.chunks.get(pos.toLong());
			if (profile != null) return profile;
		}
		if (!loaded.contains(key)) {
			scheduleLoad(key);
			drainCompletedLoads();
			if (!loaded.contains(key)) {
				RegionData pending = regions.get(key);
				return pending == null ? null : pending.chunks.get(pos.toLong());
			}
		}
		RegionData data = regions.get(key);
		return data == null ? null : data.chunks.get(pos.toLong());
	}

	public ProfileState profileState(RegistryKey<World> dimension, ChunkPos pos) {
		drainCompletedLoads();
		RegionKey key = regionKey(dimension, pos);
		if (!loaded.contains(key)) {
			scheduleLoad(key);
			drainCompletedLoads();
			if (!loaded.contains(key)) return ProfileState.REGION_LOADING;
		}
		RegionData data = regions.get(key);
		return data != null && data.chunks.get(pos.toLong()) != null ? ProfileState.READY_PROFILE : ProfileState.READY_EMPTY;
	}

	/**
	 * Returns true once the region containing {@code pos} has been read (or
	 * found absent). Schedules the asynchronous load on first access and never
	 * blocks.
	 */
	public boolean isRegionReady(RegistryKey<World> dimension, ChunkPos pos) {
		drainCompletedLoads();
		RegionKey key = regionKey(dimension, pos);
		if (loaded.contains(key)) return true;
		scheduleLoad(key);
		drainCompletedLoads();
		return loaded.contains(key);
	}

	public void putProfile(RegistryKey<World> dimension, ChunkPos pos, ChunkSliceProfile profile) {
		drainCompletedLoads();
		RegionKey key = regionKey(dimension, pos);
		scheduleLoad(key);
		drainCompletedLoads();
		regions.computeIfAbsent(key, ignored -> new RegionData()).chunks.put(pos.toLong(), profile);
		dirty.add(key);
	}

	public void tickFlush() {
		drainCompletedLoads();
		if (++ticks % FLUSH_INTERVAL_TICKS == 0) {
			flushDirty();
		}
	}

	public void flushAll() {
		drainCompletedLoads();
		flushDirty();
	}

	public void clear() {
		flushDirty();
		generation++;
		regions.clear();
		loaded.clear();
		loading.clear();
		dirty.clear();
		completedLoads.clear();
		ticks = 0;
	}

	private RegionKey regionKey(RegistryKey<World> dimension, ChunkPos pos) {
		RegionPos regionPos = RegionPos.of(pos);
		return new RegionKey(dimension, regionPos.x(), regionPos.z());
	}

	private void scheduleLoad(RegionKey key) {
		if (loaded.contains(key) || !loading.add(key)) return;
		Path file = regionFile(key);
		long gen = generation;
		try {
			executor.execute(() -> {
				RegionData data = readRegion(file);
				completedLoads.add(new CompletedLoad(gen, key, data));
			});
		} catch (RejectedExecutionException e) {
			loading.remove(key);
		}
	}

	private void drainCompletedLoads() {
		CompletedLoad completed;
		while ((completed = completedLoads.poll()) != null) {
			RegionKey key = completed.key();
			if (completed.generation() != generation) continue;
			loading.remove(key);
			RegionData loadedData = completed.data();
			if (loadedData != null) {
				RegionData existing = regions.get(key);
				if (existing == null) {
					regions.put(key, loadedData);
				} else {
					loadedData.chunks.forEach(existing.chunks::putIfAbsent);
				}
			}
			loaded.add(key);
		}
	}

	private void flushDirty() {
		if (dirty.isEmpty()) return;
		ArrayList<RegionKey> keys = new ArrayList<>(dirty);
		dirty.clear();
		for (RegionKey key : keys) {
			RegionData data = regions.get(key);
			if (data == null || data.chunks.isEmpty()) continue;
			Map<Long, ChunkSliceProfile> snapshot = new HashMap<>(data.chunks);
			Path file = regionFile(key);
			try {
				executor.execute(() -> writeRegion(file, snapshot));
			} catch (RejectedExecutionException e) {
				LOGGER.debug("[Antique Atlas: Caverns] Skipped cave cache write for {}.", file);
			}
		}
	}

	private Path regionFile(RegionKey key) {
		String dimension = sanitize(key.dimension().getValue().getNamespace() + "_" + key.dimension().getValue().getPath());
		return baseDir
			.resolve(worldKey)
			.resolve(dimension)
			.resolve("r." + key.x() + "." + key.z() + ".bin");
	}

	private static RegionData readRegion(Path file) {
		if (!Files.isRegularFile(file)) return null;
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
			int magic = in.readInt();
			int version = in.readInt();
			if (magic != MAGIC || version != VERSION) {
				LOGGER.warn("[Antique Atlas: Caverns] Ignoring cave cache {} with unsupported header.", file);
				return null;
			}
			int count = in.readInt();
			RegionData data = new RegionData();
			for (int i = 0; i < count; i++) {
				long chunkPos = in.readLong();
				data.chunks.put(chunkPos, CaveSliceCodec.read(in));
			}
			return data;
		} catch (Exception e) {
			LOGGER.warn("[Antique Atlas: Caverns] Failed to read cave cache {}.", file, e);
			return null;
		}
	}

	private static void writeRegion(Path file, Map<Long, ChunkSliceProfile> chunks) {
		try {
			Files.createDirectories(file.getParent());
			try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(
				file, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE
			))))) {
				out.writeInt(MAGIC);
				out.writeInt(VERSION);
				out.writeInt(chunks.size());
				for (Map.Entry<Long, ChunkSliceProfile> entry : chunks.entrySet()) {
					out.writeLong(entry.getKey());
					CaveSliceCodec.write(out, entry.getValue());
				}
			}
		} catch (IOException e) {
			LOGGER.warn("[Antique Atlas: Caverns] Failed to write cave cache {}.", file, e);
		}
	}

	public static String sanitize(String value) {
		StringBuilder out = new StringBuilder(value.length());
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.') {
				out.append(c);
			} else {
				out.append('_');
			}
		}
		return out.toString();
	}
}
