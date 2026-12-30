package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveLayer;
import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.CaveWorkQueue;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.util.RegionPos;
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

public final class CaveAtlasData {
	private final Set<ChunkPos> explored = new HashSet<>();
	private final Set<String> ensuredKeys = new HashSet<>();
	private final Map<String, CaveWorkQueue<ChunkPos>> queues = new HashMap<>();
	private final Map<String, Set<ChunkPos>> baked = new HashMap<>();
	private @Nullable RegistryKey<World> dimension;
	private int lastBiomeTileCount = -1;

	public static String playerYKey(int y) {
		return CaveLayers.PLAYER_Y.id() + ":" + y;
	}

	public void touchDimension(@Nullable RegistryKey<World> dimension) {
		this.dimension = dimension;
	}

	public @Nullable RegistryKey<World> dimension() {
		return dimension;
	}

	public Set<ChunkPos> explored() {
		return explored;
	}

	public void addExplored(Collection<ChunkPos> chunks) {
		for (ChunkPos pos : chunks) {
			if (explored.add(pos)) {
				for (String key : new HashSet<>(ensuredKeys)) {
					requeueAround(key, pos, true);
				}
			}
		}
	}

	public void onTerrainUpdated(WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		touchDimension(summary.dimension());
		for (ChunkPos pos : RegionPos.regionsToChunks(chunks)) {
			if (!explored.contains(pos)) continue;
			for (String key : new HashSet<>(ensuredKeys)) {
				if (isProfileKey(key)) continue;
				requeueAround(key, pos, true);
			}
		}
	}

	public void onProfileChanged(ChunkPos pos) {
		for (String key : new HashSet<>(ensuredKeys)) {
			if (isProfileKey(key)) {
				requeueAround(key, pos, true);
			}
		}
	}

	private static boolean isProfileKey(String key) {
		return key.equals(CaveLayers.ALL.id()) || key.startsWith(CaveLayers.PLAYER_Y.id() + ":");
	}

	public boolean isLayerEnsured(CaveLayer layer) {
		return ensuredKeys.contains(layer.id());
	}

	public boolean isPlayerYEnsured(int y) {
		return ensuredKeys.contains(playerYKey(y));
	}

	public void ensureLayer(@Nullable WorldSummary summary, CaveLayer layer) {
		ensureKey(summary, layer.id());
	}

	public void ensurePlayerY(@Nullable WorldSummary summary, int y) {
		ensureKey(summary, playerYKey(y));
	}

	/**
	 * Ensures only explored, not yet baked chunks within {@code radius} chunks
	 * of {@code center} are queued for the player-Y bucket. {@code bakeable}
	 * lets callers skip chunks whose profile is not available yet (for example
	 * while the region cache is still loading asynchronously).
	 */
	public void ensurePlayerYArea(@Nullable WorldSummary summary, int y, ChunkPos center, int radius, java.util.function.Predicate<ChunkPos> bakeable) {
		String key = playerYKey(y);
		if (summary != null) touchDimension(summary.dimension());
		ensuredKeys.add(key);
		Set<ChunkPos> done = baked.computeIfAbsent(key, ignored -> new HashSet<>());
		CaveWorkQueue<ChunkPos> queue = queue(key);
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				ChunkPos pos = new ChunkPos(center.x + dx, center.z + dz);
				if (!explored.contains(pos) || done.contains(pos)) continue;
				if (!bakeable.test(pos)) continue;
				queue.offer(pos);
			}
		}
	}

	public void markPlayerYBaked(int y, ChunkPos pos) {
		baked.computeIfAbsent(playerYKey(y), ignored -> new HashSet<>()).add(pos);
	}

	void drainPlayerY(int y) {
		CaveWorkQueue<ChunkPos> queue = queues.get(playerYKey(y));
		if (queue == null) return;
		while (queue.poll() != null) {
		}
	}

	int pendingPlayerY(int y) {
		CaveWorkQueue<ChunkPos> queue = queues.get(playerYKey(y));
		return queue == null ? 0 : queue.size();
	}

	boolean pendingContainsPlayerY(int y, ChunkPos pos) {
		CaveWorkQueue<ChunkPos> queue = queues.get(playerYKey(y));
		return queue != null && queue.isQueued(pos);
	}

	public boolean noteBiomeTileCount(int size) {
		if (size == lastBiomeTileCount) return false;
		lastBiomeTileCount = size;
		return true;
	}

	private void ensureKey(@Nullable WorldSummary summary, String key) {
		if (summary != null) touchDimension(summary.dimension());
		ensuredKeys.add(key);
		Set<ChunkPos> done = baked.computeIfAbsent(key, ignored -> new HashSet<>());
		CaveWorkQueue<ChunkPos> queue = queue(key);
		for (ChunkPos pos : explored) {
			if (!done.contains(pos)) {
				queue.offer(pos);
			}
		}
	}

	public void invalidateLayer(String key) {
		ensuredKeys.remove(key);
		queues.remove(key);
		baked.remove(key);
	}

	public void dropPlayerY(int y) {
		invalidateLayer(playerYKey(y));
	}

	private void requeueAround(String key, ChunkPos center, boolean includeCenter) {
		if (!ensuredKeys.contains(key)) return;
		CaveWorkQueue<ChunkPos> queue = queue(key);
		Set<ChunkPos> done = baked.computeIfAbsent(key, ignored -> new HashSet<>());
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx == 0 && dz == 0 && !includeCenter) continue;
				ChunkPos pos = new ChunkPos(center.x + dx, center.z + dz);
				if (explored.contains(pos)) {
					done.remove(pos);
					queue.offer(pos);
				}
			}
		}
	}

	public void tick(@Nullable WorldSummary summary, CaveLayer layer, int limit) {
		tickKey(summary, layer.id(), layer, limit, 0);
	}

	public void tickPlayerY(@Nullable WorldSummary summary, int y, int limit) {
		tickKey(summary, playerYKey(y), CaveLayers.PLAYER_Y, limit, y);
	}

	private void tickKey(@Nullable WorldSummary summary, String key, CaveLayer layer, int limit, int playerY) {
		if (summary != null) touchDimension(summary.dimension());
		CaveWorkQueue<ChunkPos> queue = queues.get(key);
		if (queue == null) return;
		RegistryKey<World> dim = dimension;
		if (dim == null) return;
		Set<ChunkPos> done = baked.computeIfAbsent(key, ignored -> new HashSet<>());
		for (int i = 0; i < limit; i++) {
			ChunkPos pos = queue.poll();
			if (pos == null) break;
			if (CaveMapRenderer.bakeChunk(dim, summary, layer, pos, playerY)) {
				done.add(pos);
			}
		}
	}

	public boolean isLoading(CaveLayer layer) {
		return isLoadingKey(layer.id());
	}

	public boolean isLoadingPlayerY(int y) {
		return isLoadingKey(playerYKey(y));
	}

	private boolean isLoadingKey(String key) {
		CaveWorkQueue<ChunkPos> queue = queues.get(key);
		return queue != null && queue.isLoading();
	}

	private CaveWorkQueue<ChunkPos> queue(String key) {
		return queues.computeIfAbsent(key, ignored -> new CaveWorkQueue<>());
	}
}
