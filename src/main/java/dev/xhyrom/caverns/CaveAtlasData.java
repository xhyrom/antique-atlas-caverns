package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveLayer;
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
	private final Set<String> ensuredLayers = new HashSet<>();
	private final Map<String, CaveWorkQueue<ChunkPos>> queues = new HashMap<>();
	private final Map<String, Set<ChunkPos>> baked = new HashMap<>();
	private @Nullable RegistryKey<World> dimension;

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
				for (String layerId : new HashSet<>(ensuredLayers)) {
					requeueAround(layerId, pos, true);
				}
			}
		}
	}

	public void onTerrainUpdated(WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		touchDimension(summary.dimension());
		for (ChunkPos pos : RegionPos.regionsToChunks(chunks)) {
			if (!explored.contains(pos)) continue;
			for (String layerId : new HashSet<>(ensuredLayers)) {
				requeueAround(layerId, pos, true);
			}
		}
	}

	public boolean isLayerEnsured(CaveLayer layer) {
		return ensuredLayers.contains(layer.id());
	}

	public void ensureLayer(@Nullable WorldSummary summary, CaveLayer layer) {
		if (summary != null) touchDimension(summary.dimension());
		ensuredLayers.add(layer.id());
		Set<ChunkPos> done = baked.computeIfAbsent(layer.id(), ignored -> new HashSet<>());
		CaveWorkQueue<ChunkPos> queue = queue(layer.id());
		for (ChunkPos pos : explored) {
			if (!done.contains(pos)) {
				queue.offer(pos);
			}
		}
	}

	public void invalidateLayer(String layerId) {
		ensuredLayers.remove(layerId);
		queues.remove(layerId);
		baked.remove(layerId);
	}

	public void requeueAround(CaveLayer layer, ChunkPos center) {
		requeueAround(layer.id(), center, true);
	}

	private void requeueAround(String layerId, ChunkPos center, boolean includeCenter) {
		if (!ensuredLayers.contains(layerId)) return;
		CaveWorkQueue<ChunkPos> queue = queue(layerId);
		Set<ChunkPos> done = baked.computeIfAbsent(layerId, ignored -> new HashSet<>());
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

	public void tick(@Nullable WorldSummary summary, CaveLayer layer, int limit, int playerY) {
		if (summary != null) touchDimension(summary.dimension());
		CaveWorkQueue<ChunkPos> queue = queues.get(layer.id());
		if (queue == null) return;
		RegistryKey<World> dim = dimension;
		if (dim == null) return;
		Set<ChunkPos> done = baked.computeIfAbsent(layer.id(), ignored -> new HashSet<>());
		for (int i = 0; i < limit; i++) {
			ChunkPos pos = queue.poll();
			if (pos == null) break;
			if (CaveMapRenderer.bakeChunk(dim, summary, layer, pos, playerY)) {
				done.add(pos);
			}
		}
	}

	public boolean isLoading(CaveLayer layer) {
		CaveWorkQueue<ChunkPos> queue = queues.get(layer.id());
		return queue != null && queue.isLoading();
	}

	private CaveWorkQueue<ChunkPos> queue(String layerId) {
		return queues.computeIfAbsent(layerId, ignored -> new CaveWorkQueue<>());
	}
}
