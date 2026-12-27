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
	private static final int BUCKET_SIZE = 4;
	private static final int BACKGROUND_CURRENT_LIMIT = 16;
	private static final int BACKGROUND_NEIGHBOR_LIMIT = 4;
	private static final int MAX_READY_YS = 5;
	private static final int MAX_PLAYER_Y_TEXTURES = 24;
	private static final int[] NEIGHBOR_OFFSETS = {-4, 4, -8, 8};

	private static final Map<WorldAtlasData, CaveAtlasData> DATA = new IdentityHashMap<>();
	private static final AtlasModeCycle CYCLE = new AtlasModeCycle(CaveLayers.caveLayers());
	private static final LinkedHashSet<Integer> READY_YS = new LinkedHashSet<>();
	private static int activePlayerY = Integer.MIN_VALUE;
	private static int targetPlayerY = Integer.MIN_VALUE;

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

	/**
	 * Representative Y of the bucket snapshot currently displayed for Caves at Y.
	 */
	public static int displayedPlayerY() {
		return activePlayerY;
	}

	private static int bucketCenter(int playerY) {
		return Math.floorDiv(playerY, BUCKET_SIZE) * BUCKET_SIZE + BUCKET_SIZE / 2;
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
				// Activate a ready bucket immediately, or start/pause-free build using the atlas-open budget.
				tickPlayerYBackground(client, null);
			}
		} else if (layer.selector() instanceof CaveLayer.AllDepths) {
			data.ensureLayer(summary, layer);
		} else if (summary != null && summary.terrain() != null) {
			data.ensureLayer(summary, layer);
		}
		return true;
	}

	private static void activatePlayerY(CaveAtlasData data, int y) {
		activePlayerY = y;
		READY_YS.remove(y);
		READY_YS.add(y);
		trimPlayerYCache(data, y);
	}

	private static Set<Integer> keepPlayerYs(int protectedY) {
		Set<Integer> keep = new HashSet<>(READY_YS);
		if (activePlayerY != Integer.MIN_VALUE) keep.add(activePlayerY);
		if (targetPlayerY != Integer.MIN_VALUE) keep.add(targetPlayerY);
		if (protectedY != Integer.MIN_VALUE) keep.add(protectedY);
		return keep;
	}

	private static void retainKeepingCurrent(@Nullable CaveAtlasData data) {
		Set<Integer> keep = keepPlayerYs(Integer.MIN_VALUE);
		if (data != null) {
			for (Integer candidate : new HashSet<>(READY_YS)) {
				if (!keep.contains(candidate)) data.dropPlayerY(candidate);
			}
		}
		CaveMapRenderer.retainPlayerY(keep);
	}

	private static void trimPlayerYCache(@Nullable CaveAtlasData data, int protectedY) {
		Set<Integer> keep = keepPlayerYs(protectedY);
		CaveMapRenderer.retainPlayerY(keep);
		while (READY_YS.size() > 1 && (READY_YS.size() > MAX_READY_YS || CaveMapRenderer.playerYTextureCount() > MAX_PLAYER_Y_TEXTURES)) {
			Integer evict = null;
			for (Integer candidate : READY_YS) {
				if (candidate != activePlayerY && candidate != targetPlayerY && candidate != protectedY) {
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

	/**
	 * Keeps the current Y bucket and its neighbours pre-baked in the background,
	 * even while the atlas is closed. Switching to a ready bucket is instant.
	 */
	private static void tickPlayerYBackground(MinecraftClient client, @Nullable AtlasScreen screen) {
		if (client.player == null || client.world == null) return;
		RegistryKey<World> dimension = client.world.getRegistryKey();
		if (!isSupported(dimension)) return;

		WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
		CaveAtlasData data = data(atlasData);
		data.touchDimension(dimension);
		seedFromWorld(atlasData, data);
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);

		int desired = bucketCenter(client.player.getBlockY());
		CaveLayer current = currentLayer();
		boolean atlasOnPlayerY = screen != null && current != null
			&& current.selector() instanceof CaveLayer.PlayerY
			&& isEffective(screen.dim(), current);
		int currentBudget = atlasOnPlayerY ? chunkLimit() : BACKGROUND_CURRENT_LIMIT;

		boolean desiredReady;
		if (READY_YS.contains(desired)) {
			if (activePlayerY != desired) {
				if (targetPlayerY != Integer.MIN_VALUE && targetPlayerY != desired && targetPlayerY != activePlayerY && !READY_YS.contains(targetPlayerY)) {
					data.dropPlayerY(targetPlayerY);
				}
				targetPlayerY = Integer.MIN_VALUE;
				activatePlayerY(data, desired);
			}
			desiredReady = true;
		} else {
			if (targetPlayerY != desired) {
				if (targetPlayerY != Integer.MIN_VALUE && targetPlayerY != activePlayerY && !READY_YS.contains(targetPlayerY)) {
					data.dropPlayerY(targetPlayerY);
				}
				targetPlayerY = desired;
				retainKeepingCurrent(data);
			}
			if (!data.isPlayerYEnsured(desired)) {
				data.ensurePlayerY(summary, desired);
			}
			data.tickPlayerY(summary, desired, currentBudget);
			desiredReady = !data.isLoadingPlayerY(desired);
			if (desiredReady) {
				targetPlayerY = Integer.MIN_VALUE;
				activatePlayerY(data, desired);
			}
		}

		if (desiredReady) {
			// Keep the active bucket fresh (new explored chunks / scanned profiles).
			data.tickPlayerY(summary, desired, BACKGROUND_NEIGHBOR_LIMIT);

			if (CaveMapRenderer.playerYTextureCount() < MAX_PLAYER_Y_TEXTURES - 2) {
				for (int offset : NEIGHBOR_OFFSETS) {
					int y = desired + offset;
					if (READY_YS.contains(y) || y == activePlayerY || y == targetPlayerY) continue;
					if (CaveMapRenderer.playerYTextureCount() >= MAX_PLAYER_Y_TEXTURES - 2) break;
					if (!data.isPlayerYEnsured(y)) {
						data.ensurePlayerY(summary, y);
					}
					data.tickPlayerY(summary, y, BACKGROUND_NEIGHBOR_LIMIT);
					if (!data.isLoadingPlayerY(y)) {
						READY_YS.add(y);
						trimPlayerYCache(data, y);
						if (!READY_YS.contains(y)) break;
					}
				}
			}
		} else if (activePlayerY != Integer.MIN_VALUE && activePlayerY != desired) {
			// Old complete bucket stays visible while the new one bakes; refresh it lightly.
			data.tickPlayerY(summary, activePlayerY, BACKGROUND_NEIGHBOR_LIMIT);
		}
	}

	public static void tick(MinecraftClient client) {
		if (client.player == null || client.world == null) return;
		ClientPlayNetworkHandler handler = client.getNetworkHandler();
		if (handler == null) return;

		AtlasScreen screen = client.currentScreen instanceof AtlasScreen atlasScreen ? atlasScreen : null;
		tickPlayerYBackground(client, screen);

		if (screen == null) {
			CaveMapRenderer.uploadDirty();
			return;
		}

		CaveLayer layer = currentLayer();
		RegistryKey<World> dimension = screen.dim();
		boolean playerYLayer = layer != null && layer.selector() instanceof CaveLayer.PlayerY;
		boolean effective = isEffective(dimension, layer);
		if (playerYLayer && effective) {
			CaveMapRenderer.uploadDirty();
			return;
		}

		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		WorldAtlasData atlasData = null;
		CaveAtlasData data = null;
		if (layer != null) {
			atlasData = WorldAtlasData.getOrCreate(dimension);
			data = data(atlasData);
			data.touchDimension(dimension);
			seedFromWorld(atlasData, data);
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
	}

	private static @Nullable TileTexture emptyTile() {
		if (AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS) {
			return TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds"));
		}
		return null;
	}
}
