package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.AtlasMode;
import dev.xhyrom.caverns.core.AtlasModeCycle;
import dev.xhyrom.caverns.core.CaveLayer;
import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.CaveTickPolicy;
import folk.sisby.antique_atlas.AntiqueAtlas;
import folk.sisby.antique_atlas.AntiqueAtlasConfig;
import folk.sisby.antique_atlas.TileTexture;
import folk.sisby.antique_atlas.WorldAtlasData;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.antique_atlas.reloader.TileTextures;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.client.SurveyorClient;
import folk.sisby.surveyor.util.RegionPos;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Map;

public final class CavernsAtlas {
	private static final Map<WorldAtlasData, CaveAtlasData> DATA = new IdentityHashMap<>();
	private static final AtlasModeCycle CYCLE = new AtlasModeCycle(CaveLayers.phaseTwo());

	private CavernsAtlas() {
	}

	public static boolean isCaveViewActive() {
		return !CYCLE.current().isSurface();
	}

	public static AtlasMode currentMode() {
		return CYCLE.current();
	}

	public static @Nullable CaveLayer currentLayer() {
		return CYCLE.current().layer();
	}

	public static boolean isSupported(@Nullable RegistryKey<World> dimension) {
		return CavernsConfig.INSTANCE.isSupported(dimension);
	}

	private static CaveAtlasData data(WorldAtlasData atlasData) {
		return DATA.computeIfAbsent(atlasData, ignored -> new CaveAtlasData());
	}

	private static void seedFromWorld(WorldAtlasData atlasData, CaveAtlasData data) {
		if (atlasData instanceof WorldAtlasDataAccess access) {
			Map<ChunkPos, TileTexture> tiles = access.caverns$getBiomeTiles();
			if (!tiles.isEmpty()) {
				data.addExplored(tiles.keySet());
			}
		}
	}

	public static void onTerrainUpdated(WorldAtlasData atlasData, WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		CaveAtlasData data = data(atlasData);
		seedFromWorld(atlasData, data);
		data.onTerrainUpdated(summary, chunks);
	}

	public static boolean shouldOverride(WorldAtlasData atlasData) {
		CaveAtlasData data = DATA.get(atlasData);
		return data != null && isCaveViewActive() && isSupported(data.dimension());
	}

	public static @Nullable TileTexture visibleTile(WorldAtlasData atlasData, ChunkPos pos) {
		return emptyTile();
	}

	public static boolean isCaveLoading(WorldAtlasData atlasData) {
		if (!shouldOverride(atlasData)) return false;
		CaveLayer layer = currentLayer();
		CaveAtlasData data = DATA.get(atlasData);
		return layer != null && data != null && data.isLoading(layer);
	}

	public static boolean toggle(@Nullable RegistryKey<World> dimension) {
		if (!isSupported(dimension)) return false;
		CYCLE.next();
		CaveLayer layer = currentLayer();
		if (layer != null) {
			WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
			CaveAtlasData data = data(atlasData);
			data.touchDimension(dimension);
			seedFromWorld(atlasData, data);
			WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
			if (summary != null && summary.terrain() != null) {
				data.ensureLayer(summary, layer);
			}
		}
		return true;
	}

	public static void tick(MinecraftClient client) {
		if (client.player == null || client.world == null) return;
		ClientPlayNetworkHandler handler = client.getNetworkHandler();
		if (handler == null) return;
		if (!(client.currentScreen instanceof AtlasScreen screen)) return;

		CaveLayer layer = currentLayer();
		RegistryKey<World> dimension = screen.dim();
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		if (summary == null || summary.terrain() == null) {
			CaveMapRenderer.uploadDirty();
			return;
		}

		WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
		CaveAtlasData data = data(atlasData);
		data.touchDimension(dimension);
		if (layer != null) {
			seedFromWorld(atlasData, data);
		}
		boolean supported = isSupported(dimension);
		boolean ensured = layer != null && data.isLayerEnsured(layer);
		CaveTickPolicy.Action action = CaveTickPolicy.plan(true, layer != null, supported, true, ensured);
		if (action == CaveTickPolicy.Action.INITIALIZE_AND_TICK) {
			data.ensureLayer(summary, layer);
		}
		if (action != CaveTickPolicy.Action.SKIP) {
			int limit = Math.max(1, Math.min(1000, CavernsConfig.INSTANCE.caveChunkTickLimit));
			data.tick(summary, layer, limit);
		}
		CaveMapRenderer.uploadDirty();
	}

	public static void reset() {
		CYCLE.reset();
		DATA.clear();
		CaveMapRenderer.reset();
	}

	private static @Nullable TileTexture emptyTile() {
		if (AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS) {
			return TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds"));
		}
		return null;
	}
}
