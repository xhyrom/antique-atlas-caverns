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
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.zip.Deflater;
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
	private static final int MAX_LOADED_REGIONS = 48;
	private static final long READ_RETRY_COOLDOWN_NANOS = 100_000_000L;

	private final Path baseDir;
	private final Executor executor;
	private final LinkedHashMap<RegionKey, RegionData> regions = new LinkedHashMap<>(16, 0.75F, true);
	private final Set<RegionKey> loaded = new HashSet<>();
	private final Set<RegionKey> loading = new HashSet<>();
	private final Map<RegionKey, Long> dirtyVersions = new HashMap<>();
	private final Map<RegionKey, Long> writtenVersions = new HashMap<>();
	private final Set<RegionKey> writing = new HashSet<>();
	private final Map<RegionKey, Long> failedReads = new HashMap<>();
	private final Map<RegionKey, Integer> failedReadCounts = new HashMap<>();
	private final Set<RegionKey> loggedReadFailures = new HashSet<>();
	private final ConcurrentLinkedQueue<CompletedLoad> completedLoads = new ConcurrentLinkedQueue<>();
	private final ConcurrentLinkedQueue<CompletedWrite> completedWrites = new ConcurrentLinkedQueue<>();
	private volatile boolean pendingCompletions;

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
		final ConcurrentHashMap<Long, ChunkSliceProfile> chunks = new ConcurrentHashMap<>();
	}

	private record CompletedLoad(long generation, RegionKey key, RegionData data, boolean success) {
	}

	private record CompletedWrite(long generation, RegionKey key, long version, boolean success) {
	}

	private record ReadOutcome(RegionData data, boolean success) {
	}

	public void resetForWorld(String key) {
		flushDirty();
		generation++;
		regions.clear();
		loaded.clear();
		loading.clear();
		dirtyVersions.clear();
		writtenVersions.clear();
		writing.clear();
		failedReads.clear();
		failedReadCounts.clear();
		loggedReadFailures.clear();
		completedLoads.clear();
		completedWrites.clear();
		pendingCompletions = false;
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
		RegionData existing = regions.get(key);
		if (existing != null && existing.chunks.get(pos.toLong()) != null) return ProfileState.READY_PROFILE;
		if (!loaded.contains(key)) {
			scheduleLoad(key);
			drainCompletedLoads();
			if (!loaded.contains(key)) return ProfileState.REGION_LOADING;
		}
		RegionData data = regions.get(key);
		return data != null && data.chunks.get(pos.toLong()) != null ? ProfileState.READY_PROFILE : ProfileState.READY_EMPTY;
	}

	public boolean isRegionLoadFailed(RegistryKey<World> dimension, ChunkPos pos) {
		RegionKey key = regionKey(dimension, pos);
		Long failedUntil = failedReads.get(key);
		return failedUntil != null && System.nanoTime() < failedUntil;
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
		RegionData data = regions.computeIfAbsent(key, ignored -> new RegionData());
		data.chunks.put(pos.toLong(), profile);
		dirtyVersions.merge(key, 1L, Long::sum);
		evictCleanRegions();
	}

	public void tickFlush() {
		drainCompletedLoads();
		drainCompletedWrites();
		if (++ticks % FLUSH_INTERVAL_TICKS == 0) {
			flushDirty();
		}
	}

	public void flushAll() {
		drainCompletedLoads();
		drainCompletedWrites();
		flushDirty();
	}

	public boolean flushAllAndWait(long timeoutMs) {
		drainCompletedLoads();
		drainCompletedWrites();
		flushDirty();
		long deadline = System.nanoTime() + Math.max(0L, timeoutMs) * 1_000_000L;
		while (true) {
			drainCompletedWrites();
			drainCompletedLoads();
			if (!hasPendingWrites()) return true;
			if (System.nanoTime() >= deadline) return false;
			try {
				Thread.sleep(1L);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return false;
			}
		}
	}

	public void clear() {
		flushDirty();
		generation++;
		regions.clear();
		loaded.clear();
		loading.clear();
		dirtyVersions.clear();
		writtenVersions.clear();
		writing.clear();
		failedReads.clear();
		failedReadCounts.clear();
		loggedReadFailures.clear();
		completedLoads.clear();
		completedWrites.clear();
		pendingCompletions = false;
		ticks = 0;
	}

	int loadedRegionCount() {
		return regions.size();
	}

	private boolean hasPendingWrites() {
		if (!writing.isEmpty()) return true;
		for (Map.Entry<RegionKey, Long> entry : dirtyVersions.entrySet()) {
			if (entry.getValue() > writtenVersions.getOrDefault(entry.getKey(), 0L)) return true;
		}
		return false;
	}

	private RegionKey regionKey(RegistryKey<World> dimension, ChunkPos pos) {
		RegionPos regionPos = RegionPos.of(pos);
		return new RegionKey(dimension, regionPos.x(), regionPos.z());
	}

	private void scheduleLoad(RegionKey key) {
		if (loaded.contains(key) || loading.contains(key)) return;
		Long failedUntil = failedReads.get(key);
		if (failedUntil != null) {
			if (System.nanoTime() < failedUntil) return;
			failedReads.remove(key);
		}
		if (!loading.add(key)) return;
		Path file = regionFile(key);
		long gen = generation;
		try {
			executor.execute(() -> {
				ReadOutcome outcome = readRegion(file);
				completedLoads.add(new CompletedLoad(gen, key, outcome.data(), outcome.success()));
				pendingCompletions = true;
			});
		} catch (RejectedExecutionException e) {
			loading.remove(key);
		}
	}

	private void drainCompletedLoads() {
		if (!pendingCompletions) return;
		pendingCompletions = false;
		CompletedLoad completed;
		while ((completed = completedLoads.poll()) != null) {
			if (completed.generation() != generation) continue;
			RegionKey key = completed.key();
			loading.remove(key);
			if (!completed.success()) {
				int failures = failedReadCounts.merge(key, 1, Integer::sum);
				long cooldown = READ_RETRY_COOLDOWN_NANOS << Math.min(5, failures - 1);
				failedReads.put(key, System.nanoTime() + cooldown);
				if (loggedReadFailures.add(key)) {
					LOGGER.warn("[Antique Atlas: Caverns] Could not read cave cache for {}; will retry and rescan if needed.", key);
				}
				continue;
			}
			failedReads.remove(key);
			failedReadCounts.remove(key);
			loggedReadFailures.remove(key);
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
			evictCleanRegions();
		}
		if (!completedLoads.isEmpty() || !completedWrites.isEmpty()) pendingCompletions = true;
	}

	private void drainCompletedWrites() {
		CompletedWrite completed;
		while ((completed = completedWrites.poll()) != null) {
			if (completed.generation() != generation) continue;
			writing.remove(completed.key());
			if (completed.success()) {
				writtenVersions.merge(completed.key(), completed.version(), Math::max);
			}
		}
	}

	private void flushDirty() {
		if (dirtyVersions.isEmpty()) return;
		drainCompletedWrites();
		for (Map.Entry<RegionKey, Long> entry : new ArrayList<>(dirtyVersions.entrySet())) {
			RegionKey key = entry.getKey();
			long version = entry.getValue();
			if (writing.contains(key)) continue;
			if (version <= writtenVersions.getOrDefault(key, 0L)) continue;
			RegionData data = regions.get(key);
			if (data == null || data.chunks.isEmpty()) continue;
			Path file = regionFile(key);
			long gen = generation;
			writing.add(key);
			try {
				executor.execute(() -> {
					Map<Long, ChunkSliceProfile> snapshot = new HashMap<>(data.chunks);
					boolean success = writeRegion(file, snapshot);
					completedWrites.add(new CompletedWrite(gen, key, version, success));
					pendingCompletions = true;
				});
			} catch (RejectedExecutionException e) {
				writing.remove(key);
				LOGGER.debug("[Antique Atlas: Caverns] Skipped cave cache write for {}.", file);
			}
		}
	}

	private void evictCleanRegions() {
		if (regions.size() <= MAX_LOADED_REGIONS) return;
		Iterator<Map.Entry<RegionKey, RegionData>> iterator = regions.entrySet().iterator();
		while (regions.size() > MAX_LOADED_REGIONS && iterator.hasNext()) {
			RegionKey key = iterator.next().getKey();
			if (writing.contains(key) || loading.contains(key)) continue;
			long dirty = dirtyVersions.getOrDefault(key, 0L);
			long written = writtenVersions.getOrDefault(key, 0L);
			if (dirty > written) continue;
			iterator.remove();
			loaded.remove(key);
		}
	}

	private Path regionFile(RegionKey key) {
		String dimension = sanitize(key.dimension().getValue().getNamespace() + "_" + key.dimension().getValue().getPath());
		return baseDir
			.resolve(worldKey)
			.resolve(dimension)
			.resolve("r." + key.x() + "." + key.z() + ".bin");
	}

	private static ReadOutcome readRegion(Path file) {
		if (!Files.isRegularFile(file)) return new ReadOutcome(null, true);
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
			int magic = in.readInt();
			int version = in.readInt();
			if (magic != MAGIC || version != VERSION) {
				return new ReadOutcome(null, false);
			}
			int count = in.readInt();
			RegionData data = new RegionData();
			for (int i = 0; i < count; i++) {
				long chunkPos = in.readLong();
				data.chunks.put(chunkPos, CaveSliceCodec.read(in));
			}
			return new ReadOutcome(data, true);
		} catch (Exception e) {
			return new ReadOutcome(null, false);
		}
	}

	private static boolean writeRegion(Path file, Map<Long, ChunkSliceProfile> chunks) {
		try {
			Files.createDirectories(file.getParent());
			try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FastGzipOutputStream(Files.newOutputStream(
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
			return true;
		} catch (IOException e) {
			LOGGER.warn("[Antique Atlas: Caverns] Failed to write cave cache {}.", file, e);
			return false;
		}
	}

	private static final class FastGzipOutputStream extends GZIPOutputStream {
		FastGzipOutputStream(OutputStream out) throws IOException {
			super(out, 8192);
			def.setLevel(Deflater.BEST_SPEED);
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
