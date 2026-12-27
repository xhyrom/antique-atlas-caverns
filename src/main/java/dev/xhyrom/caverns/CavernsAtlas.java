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
	private static final AtlasModeCycle CYCLE = new AtlasModeCycle(CaveLayers.caveLayers());
	private static int bakedPlayerY = Integer.MIN_VALUE;
	private static boolean atlasWasOpen;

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

	public static boolean isEffective(@Nullable RegistryKey<World> dimension, @Nullable CaveLayer layer) {
		if (layer == null || !isSupported(dimension)) return false;
		if (layer.selector() instanceof CaveLayer.PlayerY) {
			MinecraftClient client = MinecraftClient.getInstance();
			return client.world != null && dimension.equals(client.world.getRegistryKey());
		}
		return true;
	}

	public static boolean isExplored(RegistryKey<World> dimension, ChunkPos pos) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		if (atlasData == null) return false;
		CaveAtlasData data = DATA.get(atlasData);
		return data != null && data.explored().contains(pos);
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

	public static void onProfileScanned(RegistryKey<World> dimension, ChunkPos pos) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		if (atlasData == null) return;
		CaveAtlasData data = DATA.get(atlasData);
		if (data == null) return;
		data.touchDimension(dimension);
		if (data.isLayerEnsured(CaveLayers.PLAYER_Y)) {
			data.requeueAround(CaveLayers.PLAYER_Y, pos);
		}
	}

	public static boolean shouldOverride(WorldAtlasData atlasData) {
		CaveAtlasData data = DATA.get(atlasData);
		return data != null && isEffective(data.dimension(), currentLayer());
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
			boolean playerYLayer = layer.selector() instanceof CaveLayer.PlayerY;
			WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
			if (playerYLayer) {
				MinecraftClient client = MinecraftClient.getInstance();
				if (client.world != null && client.player != null) {
					if (dimension.equals(client.world.getRegistryKey())) {
						CaveProfileScanner.queuePlayerArea(client.world, client.player.getChunkPos(), 1, true);
						invalidatePlayerY(data, client.player.getBlockY());
					}
				}
				data.ensureLayer(summary, layer);
			} else if (summary != null && summary.terrain() != null) {
				data.ensureLayer(summary, layer);
			}
		}
		return true;
	}

	private static void invalidatePlayerY(@Nullable CaveAtlasData data, int playerY) {
		if (bakedPlayerY == playerY) return;
		bakedPlayerY = playerY;
		CaveMapRenderer.invalidateLayer(CaveLayers.PLAYER_Y.id());
		if (data != null) {
			data.invalidateLayer(CaveLayers.PLAYER_Y.id());
		}
	}

	public static void tick(MinecraftClient client) {
		if (client.player == null || client.world == null) return;
		ClientPlayNetworkHandler handler = client.getNetworkHandler();
		if (handler == null) return;
		if (!(client.currentScreen instanceof AtlasScreen screen)) {
			atlasWasOpen = false;
			return;
		}

		CaveLayer layer = currentLayer();
		RegistryKey<World> dimension = screen.dim();
		int playerY = client.player.getBlockY();
		boolean playerYLayer = layer != null && layer.selector() instanceof CaveLayer.PlayerY;

		if (!atlasWasOpen) {
			atlasWasOpen = true;
			if (playerYLayer && dimension.equals(client.world.getRegistryKey())) {
				CaveProfileScanner.queuePlayerArea(client.world, client.player.getChunkPos(), 1, true);
			}
		}

		boolean effective = isEffective(dimension, layer);
		WorldAtlasData atlasData = null;
		CaveAtlasData data = null;
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		if (layer != null) {
			atlasData = WorldAtlasData.getOrCreate(dimension);
			data = data(atlasData);
			data.touchDimension(dimension);
			seedFromWorld(atlasData, data);
			if (playerYLayer && effective) {
				invalidatePlayerY(data, playerY);
			}
		}

		boolean hasTerrain = playerYLayer || (summary != null && summary.terrain() != null);
		boolean ensured = layer != null && data != null && data.isLayerEnsured(layer);
		CaveTickPolicy.Action action = CaveTickPolicy.plan(true, layer != null, effective, hasTerrain, ensured);
		if (action == CaveTickPolicy.Action.SKIP) {
			CaveMapRenderer.uploadDirty();
			return;
		}
		if (action == CaveTickPolicy.Action.INITIALIZE_AND_TICK) {
			data.ensureLayer(summary, layer);
		}
		int limit = Math.max(1, Math.min(1000, CavernsConfig.INSTANCE.caveChunkTickLimit));
		data.tick(summary, layer, limit, playerY);
		CaveMapRenderer.uploadDirty();
	}

	public static void reset() {
		CYCLE.reset();
		DATA.clear();
		CaveMapRenderer.reset();
		bakedPlayerY = Integer.MIN_VALUE;
		atlasWasOpen = false;
	}

	private static @Nullable TileTexture emptyTile() {
		if (AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS) {
			return TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds"));
		}
		return null;
	}
}
