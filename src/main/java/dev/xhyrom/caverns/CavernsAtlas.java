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
import folk.sisby.antique_atlas.gui.AtlasRenderer;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class CavernsAtlas {
	private static final int BUCKET_SIZE = 4;
	private static final int BACKGROUND_CURRENT_LIMIT = 16;
	private static final int BACKGROUND_NEIGHBOR_LIMIT = 4;
	private static final int MAX_READY_SNAPSHOTS = 5;
	private static final int MAX_PLAYER_Y_TEXTURES = 24;
	private static final int HUD_VIEW_CHUNKS = 8;
	private static final int NEIGHBOR_VIEW_CHUNKS = 4;
	private static final int MAX_BOOK_VIEW_CHUNKS = 48;
	private static final int[] NEIGHBOR_OFFSETS = {-4, 4};
	private static final long TRANSITION_NANOS = 350_000_000L;

	private static final Map<WorldAtlasData, CaveAtlasData> DATA = new IdentityHashMap<>();
	private static final AtlasModeCycle CYCLE = new AtlasModeCycle(CaveLayers.caveLayers());
	private static final LinkedHashSet<SnapshotKey> READY = new LinkedHashSet<>();
	private static @Nullable SnapshotKey activeSnapshot;
	private static @Nullable SnapshotKey previousSnapshot;
	private static @Nullable SnapshotKey targetSnapshot;
	private static long transitionStartNanos;

	private CavernsAtlas() {
	}

	private record SnapshotKey(RegistryKey<World> dimension, int y) {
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

	public static int displayedPlayerY(RegistryKey<World> dimension) {
		return activeSnapshot != null && activeSnapshot.dimension().equals(dimension) ? activeSnapshot.y() : Integer.MIN_VALUE;
	}

	public static int previousPlayerY(RegistryKey<World> dimension) {
		if (previousSnapshot != null && transitionStartNanos > 0L && previousSnapshot.dimension().equals(dimension)) {
			return previousSnapshot.y();
		}
		return Integer.MIN_VALUE;
	}

	public static float playerYTransitionProgress() {
		if (transitionStartNanos <= 0L) return 1.0F;
		long elapsed = System.nanoTime() - transitionStartNanos;
		if (elapsed >= TRANSITION_NANOS) return 1.0F;
		return Math.max(0.0F, Math.min(1.0F, (float) elapsed / (float) TRANSITION_NANOS));
	}

	private static int bucketCenter(int playerY) {
		return Math.floorDiv(playerY, BUCKET_SIZE) * BUCKET_SIZE + BUCKET_SIZE / 2;
	}

	public static boolean isSupported(@Nullable RegistryKey<World> dimension) {
		return CavernsConfig.INSTANCE.isSupported(dimension);
	}

	public static boolean isEffective(@Nullable RegistryKey<World> dimension, @Nullable CaveLayer layer) {
		return layer != null && isSupported(dimension);
	}

	public static int exploredVersion(RegistryKey<World> dimension) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		CaveAtlasData data = atlasData == null ? null : DATA.get(atlasData);
		return data == null ? 0 : data.exploredVersion();
	}

	public static boolean isExplored(RegistryKey<World> dimension, ChunkPos pos) {
		return isExplored(dimension, pos.toLong());
	}

	public static boolean isExplored(RegistryKey<World> dimension, long pos) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		if (atlasData == null) return false;
		CaveAtlasData data = DATA.get(atlasData);
		return data != null && data.isExplored(pos);
	}

	private static CaveAtlasData data(WorldAtlasData atlasData) {
		return DATA.computeIfAbsent(atlasData, ignored -> new CaveAtlasData());
	}

	private static void seedFromWorld(WorldAtlasData atlasData, CaveAtlasData data) {
		if (atlasData instanceof WorldAtlasDataAccess access) {
			Map<ChunkPos, TileTexture> tiles = access.caverns$getBiomeTiles();
			if (data.noteBiomeTileCount(tiles.size()) && !tiles.isEmpty()) {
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
			RegistryKey<World> dim = data.dimension();
			if (dim == null) return false;
			boolean loadingTarget = targetSnapshot != null && targetSnapshot.dimension().equals(dim) && data.isLoadingPlayerY(targetSnapshot.y());
			boolean loadingActive = activeSnapshot != null && activeSnapshot.dimension().equals(dim) && data.isLoadingPlayerY(activeSnapshot.y());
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
			if (client.player != null) {
				if (client.world != null && dimension.equals(client.world.getRegistryKey())) {
					CaveProfileScanner.queuePlayerArea(client.world, client.player.getChunkPos(), 2, false);
				}
				ChunkPos center = client.player.getChunkPos();
				int radius = HUD_VIEW_CHUNKS;
				if (client.currentScreen instanceof AtlasScreen atlasScreen) {
					center = screenCenterChunk(atlasScreen);
					radius = bookViewChunkRadius(atlasScreen);
				}
				// Works for any configured dimension, even when viewing a different dimension than the player stands in.
				tickPlayerYForDimension(dimension, client.player.getBlockY(), true, chunkLimit(), true, center, radius);
			}
		} else if (layer.selector() instanceof CaveLayer.AllDepths) {
			data.ensureLayer(summary, layer);
		} else if (summary != null && summary.terrain() != null) {
			data.ensureLayer(summary, layer);
		}
		return true;
	}

	private static void dropSnapshot(@Nullable SnapshotKey key) {
		if (key == null) return;
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(key.dimension());
		CaveAtlasData data = atlasData == null ? null : DATA.get(atlasData);
		if (data != null) data.dropPlayerY(key.y());
	}

	private static void activateSnapshot(CaveAtlasData data, SnapshotKey key) {
		if (!key.equals(activeSnapshot)) {
			previousSnapshot = activeSnapshot;
			transitionStartNanos = System.nanoTime();
		}
		activeSnapshot = key;
		READY.remove(key);
		READY.add(key);
		trimCache(data, key);
	}

	private static Map<RegistryKey<World>, Set<Integer>> keepMap(@Nullable SnapshotKey protectedKey) {
		Map<RegistryKey<World>, Set<Integer>> keep = new HashMap<>();
		for (SnapshotKey key : READY) keep.computeIfAbsent(key.dimension(), k -> new HashSet<>()).add(key.y());
		addKeep(keep, activeSnapshot);
		addKeep(keep, targetSnapshot);
		addKeep(keep, protectedKey);
		if (previousSnapshot != null && transitionStartNanos > 0L) addKeep(keep, previousSnapshot);
		return keep;
	}

	private static void addKeep(Map<RegistryKey<World>, Set<Integer>> keep, @Nullable SnapshotKey key) {
		if (key != null) keep.computeIfAbsent(key.dimension(), k -> new HashSet<>()).add(key.y());
	}

	private static void trimCache(@Nullable CaveAtlasData contextData, @Nullable SnapshotKey protectedKey) {
		Map<RegistryKey<World>, Set<Integer>> keep = keepMap(protectedKey);
		CaveMapRenderer.retainPlayerY(keep);
		while (READY.size() > 1 && (READY.size() > MAX_READY_SNAPSHOTS || CaveMapRenderer.playerYTextureCount() > MAX_PLAYER_Y_TEXTURES)) {
			SnapshotKey evict = null;
			for (SnapshotKey candidate : READY) {
				if (candidate.equals(activeSnapshot) || candidate.equals(targetSnapshot) || candidate.equals(protectedKey)) continue;
				if (previousSnapshot != null && transitionStartNanos > 0L && candidate.equals(previousSnapshot)) continue;
				evict = candidate;
				break;
			}
			if (evict == null) break;
			READY.remove(evict);
			dropSnapshot(evict);
			keep = keepMap(protectedKey);
			CaveMapRenderer.retainPlayerY(keep);
		}
	}

	private static @Nullable ChunkPos screenCenterChunk(AtlasScreen screen) {
		double centerScreenX = screen.getGuiX() + AtlasRenderer.MAP_BORDER_WIDTH + screen.mapWidth() / 2.0;
		double centerScreenY = screen.getGuiY() + AtlasRenderer.MAP_BORDER_HEIGHT + screen.mapHeight() / 2.0;
		int centerX = screen.screenXToWorldX(centerScreenX);
		int centerZ = screen.screenYToWorldZ(centerScreenY);
		return new ChunkPos(centerX >> 4, centerZ >> 4);
	}

	private static int bookViewChunkRadius(AtlasScreen screen) {
		double pixelsPerBlock = Math.max(0.05, screen.getPixelsPerBlock());
		double blocks = Math.hypot(screen.mapWidth() / 2.0, screen.mapHeight() / 2.0) / pixelsPerBlock + 32.0;
		return Math.max(2, Math.min(MAX_BOOK_VIEW_CHUNKS, (int) Math.ceil(blocks / 16.0)));
	}

	private static boolean hasBakeableProfile(RegistryKey<World> dimension, ChunkPos pos) {
		return CaveSliceStore.isRegionReady(dimension, pos) && CaveSliceStore.getProfile(dimension, pos) != null;
	}

	/**
	 * Keeps one dimension's Y bucket and its neighbours pre-baked around the
	 * viewer while something actually displays the slice. When
	 * {@code activateDesired} is true, the desired bucket becomes the displayed
	 * one once ready (with a crossfade from the previous displayed bucket).
	 */
	private static void tickPlayerYForDimension(RegistryKey<World> dimension, int playerY,
												boolean activateDesired, int currentBudget, boolean prefetchNeighbors,
												ChunkPos center, int radius) {
		if (!isSupported(dimension)) return;
		WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
		CaveAtlasData data = data(atlasData);
		data.touchDimension(dimension);
		seedFromWorld(atlasData, data);
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);

		SnapshotKey desired = new SnapshotKey(dimension, bucketCenter(playerY));
		boolean desiredReady;
		if (READY.contains(desired)) {
			if (activateDesired && !desired.equals(activeSnapshot)) {
				if (targetSnapshot != null && !targetSnapshot.equals(desired) && !targetSnapshot.equals(activeSnapshot) && !READY.contains(targetSnapshot)) {
					dropSnapshot(targetSnapshot);
				}
				targetSnapshot = null;
				activateSnapshot(data, desired);
			}
			data.ensurePlayerYArea(summary, desired.y(), center, radius, pos -> hasBakeableProfile(dimension, pos));
			data.tickPlayerY(summary, desired.y(), currentBudget);
			desiredReady = true;
		} else {
			if (activateDesired && !desired.equals(targetSnapshot)) {
				if (targetSnapshot != null && !targetSnapshot.equals(activeSnapshot) && !READY.contains(targetSnapshot)) {
					dropSnapshot(targetSnapshot);
				}
				targetSnapshot = desired;
				CaveMapRenderer.retainPlayerY(keepMap(null));
			}
			data.ensurePlayerYArea(summary, desired.y(), center, radius, pos -> hasBakeableProfile(dimension, pos));
			data.tickPlayerY(summary, desired.y(), currentBudget);
			desiredReady = !data.isLoadingPlayerY(desired.y());
			if (desiredReady) {
				READY.add(desired);
				if (activateDesired) {
					targetSnapshot = null;
					activateSnapshot(data, desired);
				} else if (!desired.equals(activeSnapshot)) {
					trimCache(data, desired);
				}
			}
		}

		if (!desiredReady) {
			if (activeSnapshot != null && activeSnapshot.dimension().equals(dimension) && !activeSnapshot.equals(desired)) {
				data.tickPlayerY(summary, activeSnapshot.y(), BACKGROUND_NEIGHBOR_LIMIT);
			}
			return;
		}

		if (!prefetchNeighbors) return;
		if (CaveMapRenderer.playerYTextureCount() >= MAX_PLAYER_Y_TEXTURES - 2) return;
		int neighborRadius = Math.min(radius, NEIGHBOR_VIEW_CHUNKS);
		for (int offset : NEIGHBOR_OFFSETS) {
			SnapshotKey neighbor = new SnapshotKey(dimension, desired.y() + offset);
			if (READY.contains(neighbor) || neighbor.equals(activeSnapshot) || neighbor.equals(targetSnapshot)) continue;
			if (CaveMapRenderer.playerYTextureCount() >= MAX_PLAYER_Y_TEXTURES - 2) break;
			data.ensurePlayerYArea(summary, neighbor.y(), center, neighborRadius, pos -> hasBakeableProfile(dimension, pos));
			data.tickPlayerY(summary, neighbor.y(), BACKGROUND_NEIGHBOR_LIMIT);
			if (!data.isLoadingPlayerY(neighbor.y())) {
				READY.add(neighbor);
				trimCache(data, neighbor);
				if (!READY.contains(neighbor)) break;
			}
		}
	}

	private static void finishTransitionIfDone(MinecraftClient client) {
		if (transitionStartNanos <= 0L || System.nanoTime() - transitionStartNanos < TRANSITION_NANOS) return;
		transitionStartNanos = 0L;
		previousSnapshot = null;
		if (activeSnapshot != null) {
			WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(activeSnapshot.dimension());
			trimCache(atlasData == null ? null : DATA.get(atlasData), activeSnapshot);
		}
	}

	public static void tick(MinecraftClient client) {
		if (client.player == null || client.world == null) return;
		ClientPlayNetworkHandler handler = client.getNetworkHandler();
		if (handler == null) return;
		finishTransitionIfDone(client);

		AtlasScreen screen = client.currentScreen instanceof AtlasScreen atlasScreen ? atlasScreen : null;
		if (screen != null && screen.dim() == null) {
			CaveMapRenderer.uploadDirty();
			return;
		}
		CaveLayer layer = currentLayer();
		RegistryKey<World> playerDim = client.world.getRegistryKey();
		int playerY = client.player.getBlockY();
		boolean playerYLayer = layer != null && layer.selector() instanceof CaveLayer.PlayerY;
		boolean viewingPlayerYHere = screen != null && playerYLayer
			&& screen.dim().equals(playerDim) && isEffective(screen.dim(), layer);
		boolean viewingPlayerYElsewhere = screen != null && playerYLayer
			&& !screen.dim().equals(playerDim) && isEffective(screen.dim(), layer);
		// The HUD is hidden while any screen is open; only honor its demand during gameplay.
		boolean hudDemand = screen == null && isSupported(playerDim) && CavernsHud.hasHudDemand(playerDim);

		if (CaveTickPolicy.shouldMaintainPlayerY(hudDemand, viewingPlayerYHere, isSupported(playerDim))) {
			if (viewingPlayerYHere) {
				tickPlayerYForDimension(playerDim, playerY, true, chunkLimit(), true,
					screenCenterChunk(screen), bookViewChunkRadius(screen));
			} else if (hudDemand) {
				int radius = Math.max(1, CavernsHud.hudRadiusChunks(playerDim));
				tickPlayerYForDimension(playerDim, playerY, true, BACKGROUND_CURRENT_LIMIT, false,
					client.player.getChunkPos(), radius);
			}
		}

		if (screen == null) {
			CaveMapRenderer.uploadDirty();
			return;
		}

		RegistryKey<World> dimension = screen.dim();
		boolean effective = isEffective(dimension, layer);
		if (viewingPlayerYHere || viewingPlayerYElsewhere) {
			if (viewingPlayerYElsewhere) {
				tickPlayerYForDimension(dimension, playerY, true, chunkLimit(), true,
					screenCenterChunk(screen), bookViewChunkRadius(screen));
			}
			CaveMapRenderer.uploadDirty();
			return;
		}

		if (!effective) {
			CaveMapRenderer.uploadDirty();
			return;
		}

		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
		CaveAtlasData data = data(atlasData);
		data.touchDimension(dimension);
		seedFromWorld(atlasData, data);

		boolean allLayer = layer.selector() instanceof CaveLayer.AllDepths;
		boolean hasTerrain = allLayer || (summary != null && summary.terrain() != null);
		boolean ensured = data.isLayerEnsured(layer);
		CaveTickPolicy.Action action = CaveTickPolicy.plan(true, true, true, hasTerrain, ensured);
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
		READY.clear();
		activeSnapshot = null;
		previousSnapshot = null;
		targetSnapshot = null;
		transitionStartNanos = 0L;
	}

	private static @Nullable TileTexture emptyTile() {
		if (AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS) {
			return TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds"));
		}
		return null;
	}
}
