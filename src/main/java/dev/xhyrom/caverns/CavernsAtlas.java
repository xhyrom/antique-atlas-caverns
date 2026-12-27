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
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class CavernsAtlas {
	private static final int Y_DEBOUNCE_TICKS = 6;
	private static final int MAX_READY_YS = 3;
	private static final int MAX_PLAYER_Y_TEXTURES = 24;
	private static final Map<WorldAtlasData, CaveAtlasData> DATA = new IdentityHashMap<>();
	private static final AtlasModeCycle CYCLE = new AtlasModeCycle(CaveLayers.caveLayers());
	private static final LinkedHashSet<Integer> READY_YS = new LinkedHashSet<>();
	private static int activePlayerY = Integer.MIN_VALUE;
	private static int targetPlayerY = Integer.MIN_VALUE;
	private static int pendingPlayerY = Integer.MIN_VALUE;
	private static int pendingStableTicks;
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

	public static int displayedPlayerY() {
		return activePlayerY;
	}

	public static boolean isSupported(@Nullable RegistryKey<World> dimension) {
		return CavernsConfig.INSTANCE.isSupported(dimension);
	}

	public static boolean isEffective(@Nullable RegistryKey<World> dimension, @Nullable CaveLayer layer) {
		if (layer == null || !isSupported(dimension)) return false;
		if (layer.selector() instanceof CaveLayer.PlayerY || layer.selector() instanceof CaveLayer.AllDepths) {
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

	private static int chunkLimit() {
		return Math.max(1, Math.min(1000, CavernsConfig.INSTANCE.caveChunkTickLimit));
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
		data.onProfileChanged(pos);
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
		if (layer == null || data == null) return false;
		if (layer.selector() instanceof CaveLayer.PlayerY) {
			boolean loadingTarget = targetPlayerY != Integer.MIN_VALUE && data.isLoadingPlayerY(targetPlayerY);
			boolean loadingActive = activePlayerY != Integer.MIN_VALUE && data.isLoadingPlayerY(activePlayerY);
			return loadingTarget || loadingActive;
		}
		return data.isLoading(layer);
	}

	public static boolean toggle(@Nullable RegistryKey<World> dimension) {
		if (!isSupported(dimension)) return false;
		CYCLE.next();
		CaveLayer layer = currentLayer();
		if (layer == null) return true;
		WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
		CaveAtlasData data = data(atlasData);
		data.touchDimension(dimension);
		seedFromWorld(atlasData, data);
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		if (layer.selector() instanceof CaveLayer.PlayerY) {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client.world != null && client.player != null && dimension.equals(client.world.getRegistryKey())) {
				CaveProfileScanner.queuePlayerArea(client.world, client.player.getChunkPos(), 2, true);
				int playerY = client.player.getBlockY();
				pendingPlayerY = playerY;
				pendingStableTicks = Y_DEBOUNCE_TICKS;
				requestPlayerY(data, summary, playerY);
			}
		} else if (layer.selector() instanceof CaveLayer.AllDepths) {
			data.ensureLayer(summary, layer);
		} else if (summary != null && summary.terrain() != null) {
			data.ensureLayer(summary, layer);
		}
		return true;
	}

	private static void requestPlayerY(@Nullable CaveAtlasData data, @Nullable WorldSummary summary, int y) {
		if (data == null) return;
		if (activePlayerY == y && targetPlayerY == Integer.MIN_VALUE) return;
		if (READY_YS.contains(y)) {
			if (targetPlayerY != Integer.MIN_VALUE && targetPlayerY != y && !READY_YS.contains(targetPlayerY)) {
				data.dropPlayerY(targetPlayerY);
			}
			targetPlayerY = Integer.MIN_VALUE;
			activatePlayerY(data, y);
			return;
		}
		if (targetPlayerY == y) return;
		if (targetPlayerY != Integer.MIN_VALUE && targetPlayerY != activePlayerY && !READY_YS.contains(targetPlayerY)) {
			data.dropPlayerY(targetPlayerY);
		}
		targetPlayerY = y;
		data.ensurePlayerY(summary, y);
		retainKeepingCurrent(data);
	}

	private static void activatePlayerY(CaveAtlasData data, int y) {
		activePlayerY = y;
		READY_YS.remove(y);
		READY_YS.add(y);
		trimPlayerYCache(data);
	}

	private static void finishPlayerY(CaveAtlasData data, int y) {
		targetPlayerY = Integer.MIN_VALUE;
		activatePlayerY(data, y);
	}

	private static Set<Integer> keepPlayerYs() {
		Set<Integer> keep = new HashSet<>(READY_YS);
		if (activePlayerY != Integer.MIN_VALUE) keep.add(activePlayerY);
		if (targetPlayerY != Integer.MIN_VALUE) keep.add(targetPlayerY);
		return keep;
	}

	private static void retainKeepingCurrent(@Nullable CaveAtlasData data) {
		Set<Integer> keep = keepPlayerYs();
		if (data != null) {
			for (Integer candidate : new HashSet<>(READY_YS)) {
				if (!keep.contains(candidate)) data.dropPlayerY(candidate);
			}
		}
		CaveMapRenderer.retainPlayerY(keep);
	}

	private static void trimPlayerYCache(@Nullable CaveAtlasData data) {
		Set<Integer> keep = keepPlayerYs();
		CaveMapRenderer.retainPlayerY(keep);
		while (READY_YS.size() > 1 && (READY_YS.size() > MAX_READY_YS || CaveMapRenderer.playerYTextureCount() > MAX_PLAYER_Y_TEXTURES)) {
			Integer evict = null;
			for (Integer candidate : READY_YS) {
				if (candidate != activePlayerY && candidate != targetPlayerY) {
					evict = candidate;
					break;
				}
			}
			if (evict == null) break;
			READY_YS.remove(evict);
			keep.remove(evict);
			if (data != null) data.dropPlayerY(evict);
			CaveMapRenderer.retainPlayerY(keep);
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
		boolean justOpened = !atlasWasOpen;
		atlasWasOpen = true;

		CaveLayer layer = currentLayer();
		RegistryKey<World> dimension = screen.dim();
		int playerY = client.player.getBlockY();
		boolean playerYLayer = layer != null && layer.selector() instanceof CaveLayer.PlayerY;
		boolean effective = isEffective(dimension, layer);
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);

		WorldAtlasData atlasData = null;
		CaveAtlasData data = null;
		if (layer != null) {
			atlasData = WorldAtlasData.getOrCreate(dimension);
			data = data(atlasData);
			data.touchDimension(dimension);
			seedFromWorld(atlasData, data);
		}

		if (playerYLayer && effective && data != null) {
			if (justOpened) {
				CaveProfileScanner.queuePlayerArea(client.world, client.player.getChunkPos(), 2, true);
				pendingPlayerY = playerY;
				pendingStableTicks = Y_DEBOUNCE_TICKS;
				requestPlayerY(data, summary, playerY);
			} else {
				if (playerY == pendingPlayerY) {
					pendingStableTicks++;
				} else {
					pendingPlayerY = playerY;
					pendingStableTicks = 0;
				}
				if (pendingStableTicks >= Y_DEBOUNCE_TICKS) {
					requestPlayerY(data, summary, pendingPlayerY);
				}
			}
			if (targetPlayerY != Integer.MIN_VALUE) {
				if (!data.isPlayerYEnsured(targetPlayerY)) {
					data.ensurePlayerY(summary, targetPlayerY);
				}
				data.tickPlayerY(summary, targetPlayerY, chunkLimit());
				if (!data.isLoadingPlayerY(targetPlayerY)) {
					finishPlayerY(data, targetPlayerY);
				}
			}
			if (activePlayerY != Integer.MIN_VALUE && activePlayerY != targetPlayerY) {
				data.tickPlayerY(summary, activePlayerY, chunkLimit());
			}
			CaveMapRenderer.uploadDirty();
			return;
		}

		boolean allLayer = layer != null && layer.selector() instanceof CaveLayer.AllDepths;
		boolean hasTerrain = allLayer || (summary != null && summary.terrain() != null);
		boolean ensured = layer != null && data != null && data.isLayerEnsured(layer);
		CaveTickPolicy.Action action = CaveTickPolicy.plan(true, layer != null, effective, hasTerrain, ensured);
		if (action == CaveTickPolicy.Action.SKIP) {
			CaveMapRenderer.uploadDirty();
			return;
		}
		if (action == CaveTickPolicy.Action.INITIALIZE_AND_TICK) {
			data.ensureLayer(summary, layer);
		}
		data.tick(summary, layer, chunkLimit());
		CaveMapRenderer.uploadDirty();
	}

	public static void reset() {
		CYCLE.reset();
		DATA.clear();
		CaveMapRenderer.reset();
		READY_YS.clear();
		activePlayerY = Integer.MIN_VALUE;
		targetPlayerY = Integer.MIN_VALUE;
		pendingPlayerY = Integer.MIN_VALUE;
		pendingStableTicks = 0;
		atlasWasOpen = false;
	}

	private static @Nullable TileTexture emptyTile() {
		if (AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS) {
			return TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds"));
		}
		return null;
	}
}
