package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.CaveWorkQueue;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.terrain.WorldTerrain;
import folk.sisby.surveyor.util.RegionPos;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

public final class CaveAtlasData {
	private final Map<ChunkPos, CaveTileResult> tiles = new HashMap<>();
	private final CaveWorkQueue<ChunkPos> queue = new CaveWorkQueue<>();
	private boolean initialized;
	private @Nullable RegistryKey<World> dimension;

	public void touchDimension(@Nullable RegistryKey<World> dimension) {
		this.dimension = dimension;
	}

	public @Nullable RegistryKey<World> dimension() {
		return dimension;
	}

	public boolean isInitialized() {
		return initialized;
	}

	public void onTerrainUpdated(WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		touchDimension(summary.dimension());
		if (!initialized) return;
		for (ChunkPos pos : RegionPos.regionsToChunks(chunks)) {
			if (!tiles.containsKey(pos)) {
				queue.offer(pos);
			}
		}
	}

	public void ensureInitialized(WorldSummary summary) {
		touchDimension(summary.dimension());
		initialized = true;
		WorldTerrain terrain = summary.terrain();
		if (terrain == null) return;
		for (ChunkPos pos : RegionPos.regionsToChunks(terrain.bitSet(null))) {
			if (!tiles.containsKey(pos)) {
				queue.offer(pos);
			}
		}
	}

	public void tick(WorldSummary summary, int limit) {
		touchDimension(summary.dimension());
		if (!initialized) return;
		for (int i = 0; i < limit; i++) {
			ChunkPos pos = queue.poll();
			if (pos == null) break;
			CaveTileResult result = CaveTiling.build(summary, pos, CaveLayers.UNDER_SURFACE);
			if (result != null) {
				tiles.put(pos, result);
			}
		}
	}

	public @Nullable CaveTileResult get(ChunkPos pos) {
		return tiles.get(pos);
	}

	public boolean isLoading() {
		return queue.isLoading();
	}
}
