package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveAreaOrder;
import dev.xhyrom.caverns.core.CaveLayer;
import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.LongWorkQueue;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.util.RegionPos;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public final class CaveAtlasData {
	private static final long BAKE_BUDGET_NANOS = 2_000_000L;
	private final LongOpenHashSet explored = new LongOpenHashSet();
	private final Set<Key> ensuredKeys = new HashSet<>();
	private final Map<Key, LongWorkQueue> queues = new HashMap<>();
	private final Map<Key, LongOpenHashSet> baked = new HashMap<>();
	private final Map<Key, Viewport> viewports = new HashMap<>();
	private final Map<Key, Viewport> lastEnsuredViewports = new HashMap<>();
	private final Map<Key, Long> lastEnsureNanos = new HashMap<>();
	private final Map<Key, Integer> ensureExploredVersions = new HashMap<>();
	private final Map<Key, Integer> ensureProfileVersions = new HashMap<>();
	private @Nullable RegistryKey<World> dimension;
	private int lastBiomeTileCount = -1;
	private int exploredVersion;
	private int profileVersion;

	private record Key(String layerId, int playerY) {
	}

	private record Viewport(int centerX, int centerZ, int radius) {
		boolean contains(int x, int z) {
			return Math.abs(x - centerX) <= radius && Math.abs(z - centerZ) <= radius;
		}
	}

	public static String playerYKey(int y) {
		return CaveLayers.PLAYER_Y.id() + ":" + y;
	}

	private static Key layerKey(String layerId) {
		return new Key(layerId, Integer.MIN_VALUE);
	}

	private static Key playerYKeyFor(int y) {
		return new Key(CaveLayers.PLAYER_Y.id(), y);
	}

	private static boolean isProfileKey(Key key) {
		return key.layerId().equals(CaveLayers.ALL.id()) || key.layerId().equals(CaveLayers.PLAYER_Y.id());
	}

	public void touchDimension(@Nullable RegistryKey<World> dimension) {
		this.dimension = dimension;
	}

	public @Nullable RegistryKey<World> dimension() {
		return dimension;
	}

	public boolean isExplored(ChunkPos pos) {
		return explored.contains(pos.toLong());
	}

	public boolean isExplored(long pos) {
		return explored.contains(pos);
	}

	public int exploredVersion() {
		return exploredVersion;
	}

	public int profileVersion() {
		return profileVersion;
	}

	public void addExplored(Collection<ChunkPos> chunks) {
		boolean added = false;
		Key[] keys = ensuredKeys.isEmpty() ? null : ensuredKeys.toArray(Key[]::new);
		for (ChunkPos pos : chunks) {
			long packed = pos.toLong();
			if (!explored.add(packed)) continue;
			added = true;
			if (keys != null) {
				for (Key key : keys) requeueAround(key, pos, true);
			}
		}
		if (added) exploredVersion++;
	}

	public void onTerrainUpdated(WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		touchDimension(summary.dimension());
		Key[] keys = ensuredKeys.isEmpty() ? null : ensuredKeys.toArray(Key[]::new);
		if (keys == null) return;
		for (ChunkPos pos : RegionPos.regionsToChunks(chunks)) {
			if (!explored.contains(pos.toLong())) continue;
			for (Key key : keys) {
				if (isProfileKey(key)) continue;
				requeueAround(key, pos, true);
			}
		}
	}

	public void onTerrainChunkUpdated(ChunkPos pos) {
		if (!explored.contains(pos.toLong())) return;
		Key[] keys = ensuredKeys.isEmpty() ? null : ensuredKeys.toArray(Key[]::new);
		if (keys == null) return;
		for (Key key : keys) {
			if (isProfileKey(key)) continue;
			requeueAround(key, pos, true);
		}
	}

	public void onProfileChanged(ChunkPos pos) {
		profileVersion++;
		Key[] keys = ensuredKeys.isEmpty() ? null : ensuredKeys.toArray(Key[]::new);
		if (keys == null) return;
		for (Key key : keys) {
			if (isProfileKey(key)) requeueAround(key, pos, true);
		}
	}

	public boolean isLayerEnsured(CaveLayer layer) {
		return ensuredKeys.contains(layerKey(layer.id()));
	}

	public boolean isPlayerYEnsured(int y) {
		return ensuredKeys.contains(playerYKeyFor(y));
	}

	public void ensureLayer(@Nullable WorldSummary summary, CaveLayer layer) {
		if (summary != null) touchDimension(summary.dimension());
		Key key = layerKey(layer.id());
		ensuredKeys.add(key);
		LongOpenHashSet done = baked.computeIfAbsent(key, ignored -> new LongOpenHashSet());
		LongWorkQueue queue = queue(key);
		for (long pos : explored.toLongArray()) {
			if (!done.contains(pos)) queue.offer(pos);
		}
	}

	public void ensureLayerArea(@Nullable WorldSummary summary, CaveLayer layer, ChunkPos center, int radius, Predicate<ChunkPos> bakeable) {
		if (summary != null) touchDimension(summary.dimension());
		Key key = layerKey(layer.id());
		ensuredKeys.add(key);
		Viewport viewport = new Viewport(center.x, center.z, Math.max(0, radius));
		viewports.put(key, viewport);
		if (shouldEnumerate(key, viewport)) enqueueArea(key, center, radius, bakeable);
	}

	public void ensurePlayerY(@Nullable WorldSummary summary, int y) {
		if (summary != null) touchDimension(summary.dimension());
		Key key = playerYKeyFor(y);
		ensuredKeys.add(key);
		LongOpenHashSet done = baked.computeIfAbsent(key, ignored -> new LongOpenHashSet());
		LongWorkQueue queue = queue(key);
		for (long pos : explored.toLongArray()) {
			if (!done.contains(pos)) queue.offer(pos);
		}
	}

	/**
	 * Ensures only explored, not yet baked chunks within {@code radius} chunks
	 * of {@code center} are queued for the player-Y bucket. Chunks are offered
	 * in ring order so the center bakes first. {@code bakeable} lets callers
	 * skip chunks whose profile is not available yet.
	 */
	public void ensurePlayerYArea(@Nullable WorldSummary summary, int y, ChunkPos center, int radius, Predicate<ChunkPos> bakeable) {
		if (summary != null) touchDimension(summary.dimension());
		Key key = playerYKeyFor(y);
		ensuredKeys.add(key);
		Viewport viewport = new Viewport(center.x, center.z, Math.max(0, radius));
		viewports.put(key, viewport);
		if (shouldEnumerate(key, viewport)) enqueueArea(key, center, radius, bakeable);
	}

	private boolean shouldEnumerate(Key key, Viewport viewport) {
		long now = System.nanoTime();
		Viewport previous = lastEnsuredViewports.get(key);
		Long lastNanos = lastEnsureNanos.get(key);
		Integer lastExplored = ensureExploredVersions.get(key);
		Integer lastProfile = ensureProfileVersions.get(key);
		boolean changed = previous == null || !previous.equals(viewport)
			|| lastExplored == null || lastExplored != exploredVersion
			|| lastProfile == null || lastProfile != profileVersion;
		if (!changed && lastNanos != null && now - lastNanos < 250_000_000L) return false;
		lastEnsuredViewports.put(key, viewport);
		lastEnsureNanos.put(key, now);
		ensureExploredVersions.put(key, exploredVersion);
		ensureProfileVersions.put(key, profileVersion);
		return true;
	}

	public void setPlayerYViewport(int y, ChunkPos center, int radius) {
		viewports.put(playerYKeyFor(y), new Viewport(center.x, center.z, Math.max(0, radius)));
	}

	public void setLayerViewport(CaveLayer layer, ChunkPos center, int radius) {
		viewports.put(layerKey(layer.id()), new Viewport(center.x, center.z, Math.max(0, radius)));
	}

	public boolean isPlayerYAreaBaked(int y, ChunkPos center, int radius) {
		Key key = playerYKeyFor(y);
		LongOpenHashSet done = baked.get(key);
		int r = Math.max(0, radius);
		boolean[] allBaked = {true};
		CaveAreaOrder.forEachChunk(center, r, pos -> {
			if (!allBaked[0]) return;
			if (!explored.contains(pos)) return;
			if (done == null || !done.contains(pos)) allBaked[0] = false;
		});
		return allBaked[0];
	}

	public boolean isPlayerYChunkBaked(int y, ChunkPos center) {
		LongOpenHashSet done = baked.get(playerYKeyFor(y));
		return done != null && done.contains(center.toLong());
	}

	public void markPlayerYBaked(int y, ChunkPos pos) {
		baked.computeIfAbsent(playerYKeyFor(y), ignored -> new LongOpenHashSet()).add(pos.toLong());
	}

	void drainPlayerY(int y) {
		LongWorkQueue queue = queues.get(playerYKeyFor(y));
		if (queue == null) return;
		while (!queue.isEmpty()) queue.pollLong();
	}

	int pendingPlayerY(int y) {
		LongWorkQueue queue = queues.get(playerYKeyFor(y));
		return queue == null ? 0 : queue.size();
	}

	boolean pendingContainsPlayerY(int y, ChunkPos pos) {
		LongWorkQueue queue = queues.get(playerYKeyFor(y));
		return queue != null && queue.isQueued(pos.toLong());
	}

	long pollNextPlayerY(int y) {
		LongWorkQueue queue = queues.get(playerYKeyFor(y));
		return queue == null || queue.isEmpty() ? Long.MIN_VALUE : queue.pollLong();
	}

	public boolean noteBiomeTileCount(int size) {
		if (size == lastBiomeTileCount) return false;
		lastBiomeTileCount = size;
		return true;
	}

	private void enqueueArea(Key key, ChunkPos center, int radius, Predicate<ChunkPos> bakeable) {
		LongOpenHashSet done = baked.computeIfAbsent(key, ignored -> new LongOpenHashSet());
		LongWorkQueue queue = queue(key);
		CaveAreaOrder.forEachChunk(center, radius, packed -> {
			if (!explored.contains(packed) || done.contains(packed)) return;
			ChunkPos pos = new ChunkPos(packed);
			if (!bakeable.test(pos)) return;
			queue.offer(packed);
		});
	}

	public long pollNextBakedPlayerY(int y) {
		return pollNextPlayerY(y);
	}

	public void invalidateLayer(String layerId) {
		ensuredKeys.removeIf(key -> key.layerId().equals(layerId));
		queues.keySet().removeIf(key -> key.layerId().equals(layerId));
		baked.keySet().removeIf(key -> key.layerId().equals(layerId));
		viewports.keySet().removeIf(key -> key.layerId().equals(layerId));
		lastEnsuredViewports.keySet().removeIf(key -> key.layerId().equals(layerId));
	}

	public void invalidateLayerRegion(String layerId, int regionX, int regionZ) {
		for (Map.Entry<Key, LongOpenHashSet> entry : baked.entrySet()) {
			if (!entry.getKey().layerId().equals(layerId)) continue;
			removeRegionBaked(entry.getValue(), regionX, regionZ);
		}
	}

	public void invalidatePlayerYRegion(int y, int regionX, int regionZ) {
		LongOpenHashSet set = baked.get(playerYKeyFor(y));
		if (set != null) removeRegionBaked(set, regionX, regionZ);
	}

	private static void removeRegionBaked(LongOpenHashSet set, int regionX, int regionZ) {
		LongIterator iterator = set.iterator();
		while (iterator.hasNext()) {
			long packed = iterator.nextLong();
			if ((ChunkPos.getPackedX(packed) >> 5) == regionX && (ChunkPos.getPackedZ(packed) >> 5) == regionZ) {
				iterator.remove();
			}
		}
	}

	public void dropAllPlayerY() {
		String playerYId = CaveLayers.PLAYER_Y.id();
		ensuredKeys.removeIf(key -> key.layerId().equals(playerYId));
		queues.keySet().removeIf(key -> key.layerId().equals(playerYId));
		baked.keySet().removeIf(key -> key.layerId().equals(playerYId));
		viewports.keySet().removeIf(key -> key.layerId().equals(playerYId));
		lastEnsuredViewports.keySet().removeIf(key -> key.layerId().equals(playerYId));
	}

	public void dropPlayerY(int y) {
		Key key = playerYKeyFor(y);
		ensuredKeys.remove(key);
		queues.remove(key);
		baked.remove(key);
		viewports.remove(key);
		lastEnsuredViewports.remove(key);
		lastEnsureNanos.remove(key);
		ensureExploredVersions.remove(key);
		ensureProfileVersions.remove(key);
	}

	private void requeueAround(Key key, ChunkPos center, boolean includeCenter) {
		if (!ensuredKeys.contains(key)) return;
		Viewport viewport = viewports.get(key);
		if (viewport == null) return;
		LongWorkQueue queue = queue(key);
		LongOpenHashSet done = baked.computeIfAbsent(key, ignored -> new LongOpenHashSet());
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx == 0 && dz == 0 && !includeCenter) continue;
				int x = center.x + dx;
				int z = center.z + dz;
				long packed = ChunkPos.toLong(x, z);
				if (!explored.contains(packed)) continue;
				boolean wasBaked = done.contains(packed);
				if (!viewport.contains(x, z) && !wasBaked) continue;
				done.remove(packed);
				queue.offer(packed);
			}
		}
	}

	public void tick(@Nullable WorldSummary summary, CaveLayer layer, int limit) {
		tickKey(summary, layerKey(layer.id()), layer, limit, 0);
	}

	public void tickPlayerY(@Nullable WorldSummary summary, int y, int limit) {
		tickKey(summary, playerYKeyFor(y), CaveLayers.PLAYER_Y, limit, y);
	}

	private void tickKey(@Nullable WorldSummary summary, Key key, CaveLayer layer, int limit, int playerY) {
		if (summary != null) touchDimension(summary.dimension());
		LongWorkQueue queue = queues.get(key);
		if (queue == null) return;
		RegistryKey<World> dim = dimension;
		if (dim == null) return;
		LongOpenHashSet done = baked.computeIfAbsent(key, ignored -> new LongOpenHashSet());
		Viewport viewport = viewports.get(key);
		long budgetStartNanos = System.nanoTime();
		int attempts = 0;
		while (attempts < limit && !queue.isEmpty()) {
			if (attempts > 0 && System.nanoTime() - budgetStartNanos >= BAKE_BUDGET_NANOS) break;
			attempts++;
			long packed = queue.pollLong();
			if (viewport != null) {
				int x = ChunkPos.getPackedX(packed);
				int z = ChunkPos.getPackedZ(packed);
				if (!viewport.contains(x, z)) continue;
			}
			ChunkPos pos = new ChunkPos(packed);
			if (CaveMapRenderer.bakeChunk(dim, summary, layer, pos, playerY)) {
				done.add(packed);
			}
		}
	}

	public boolean isLoading(CaveLayer layer) {
		return isLoadingKey(layerKey(layer.id()));
	}

	public boolean isLoadingPlayerY(int y) {
		return isLoadingKey(playerYKeyFor(y));
	}

	private boolean isLoadingKey(Key key) {
		LongWorkQueue queue = queues.get(key);
		return queue != null && !queue.isEmpty();
	}

	private LongWorkQueue queue(Key key) {
		return queues.computeIfAbsent(key, ignored -> new LongWorkQueue());
	}
}
