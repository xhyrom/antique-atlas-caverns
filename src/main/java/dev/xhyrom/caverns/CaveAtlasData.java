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
				for (String layerId : ensuredLayers) {
					queue(layerId).offer(pos);
				}
			}
		}
	}

	public void onTerrainUpdated(WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		touchDimension(summary.dimension());
		for (ChunkPos pos : RegionPos.regionsToChunks(chunks)) {
			if (!explored.contains(pos)) continue;
			for (String layerId : ensuredLayers) {
				queue(layerId).offer(pos);
			}
		}
	}

	public boolean isLayerEnsured(CaveLayer layer) {
		return ensuredLayers.contains(layer.id());
	}

	public void ensureLayer(WorldSummary summary, CaveLayer layer) {
		touchDimension(summary.dimension());
		ensuredLayers.add(layer.id());
		Set<ChunkPos> done = baked.computeIfAbsent(layer.id(), ignored -> new HashSet<>());
		CaveWorkQueue<ChunkPos> queue = queue(layer.id());
		for (ChunkPos pos : explored) {
			if (!done.contains(pos)) {
				queue.offer(pos);
			}
		}
	}

	public void tick(WorldSummary summary, CaveLayer layer, int limit) {
		touchDimension(summary.dimension());
		CaveWorkQueue<ChunkPos> queue = queues.get(layer.id());
		if (queue == null) return;
		Set<ChunkPos> done = baked.computeIfAbsent(layer.id(), ignored -> new HashSet<>());
		for (int i = 0; i < limit; i++) {
			ChunkPos pos = queue.poll();
			if (pos == null) break;
			if (CaveMapRenderer.bakeChunk(summary, layer, pos)) {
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
