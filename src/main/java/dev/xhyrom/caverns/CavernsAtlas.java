package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.AtlasMode;
import dev.xhyrom.caverns.core.AtlasModeCycle;
import dev.xhyrom.caverns.core.CaveBadgeLabel;
import dev.xhyrom.caverns.core.CaveLayer;
import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.CaveSnapshotPolicy;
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

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Predicate;

public final class CavernsAtlas {
	private static final int BACKGROUND_CURRENT_LIMIT = 16;
	private static final int BACKGROUND_NEIGHBOR_LIMIT = 4;
	private static final int MAX_READY_SNAPSHOTS = 5;
	private static final int MAX_PLAYER_Y_TEXTURES = 24;
	private static final int HUD_VIEW_CHUNKS = 8;
	private static final int NEIGHBOR_VIEW_CHUNKS = 4;
	private static final int MAX_BOOK_VIEW_CHUNKS = 48;
	private static final int BOOTSTRAP_RADIUS = 1;
	private static final long ACTIVATION_GRACE_NANOS = 1_500_000_000L;
	private static final long TARGET_SETTLE_NANOS = 150_000_000L;
	private static final int[] NEIGHBOR_OFFSETS = {-4, 4};
	private static final long TRANSITION_NANOS = 350_000_000L;

	private static final Map<WorldAtlasData, CaveAtlasData> DATA = new IdentityHashMap<>();
	private static final AtlasModeCycle CYCLE = new AtlasModeCycle(CaveLayers.caveLayers());
	private static final LinkedHashSet<SnapshotKey> READY = new LinkedHashSet<>();
	private static @Nullable SnapshotKey activeSnapshot;
	private static @Nullable SnapshotKey previousSnapshot;
	private static @Nullable SnapshotKey targetSnapshot;
	private static @Nullable SnapshotKey pendingTarget;
	private static long transitionStartNanos;
	private static long pendingTargetSinceNanos;
	private static long targetAdoptedNanos;
	private static @Nullable RegistryKey<World> lastPlayerDimension;
	private static volatile boolean hasAnyTrackedData;
	private static final ConcurrentLinkedQueue<TerrainUpdate> PENDING_TERRAIN_UPDATES = new ConcurrentLinkedQueue<>();
	private static @Nullable TileTexture cachedEmptyTile;
	private static boolean emptyTileReady;

	private record TerrainUpdate(WorldAtlasData atlasData, WorldSummary summary, long[] chunkPositions) {
	}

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

	public static int bucketCenter(int playerY) {
		return CaveSnapshotPolicy.bucketCenter(playerY);
	}

	public static int badgeLabelY(RegistryKey<World> dimension, int playerBlockY) {
		return CaveBadgeLabel.labelY(playerBlockY, displayedPlayerY(dimension), bucketCenter(playerBlockY));
	}

	public static boolean isSupported(@Nullable RegistryKey<World> dimension) {
		return CavernsConfig.INSTANCE.isSupported(dimension);
	}

	public static boolean isEffective(@Nullable RegistryKey<World> dimension, @Nullable CaveLayer layer) {
		return layer != null && isSupported(dimension);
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

	public static int exploredVersion(RegistryKey<World> dimension) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		CaveAtlasData data = atlasData == null ? null : DATA.get(atlasData);
		return data == null ? 0 : data.exploredVersion();
	}

	private static CaveAtlasData data(WorldAtlasData atlasData) {
		CaveAtlasData existing = DATA.get(atlasData);
		if (existing != null) return existing;
		CaveAtlasData created = new CaveAtlasData();
		seedFromWorld(atlasData, created);
		DATA.put(atlasData, created);
		hasAnyTrackedData = true;
		return created;
	}

	public static boolean hasData(WorldAtlasData atlasData) {
		return DATA.containsKey(atlasData);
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
		data.onTerrainUpdated(summary, chunks);
		CaveMapRenderer.invalidateBandCache();
	}

	public static void queueTerrainUpdate(WorldAtlasData atlasData, WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		if (!hasAnyTrackedData) return;
		ArrayList<Long> positions = new ArrayList<>();
		for (Map.Entry<RegionPos, BitSet> entry : chunks.entrySet()) {
			RegionPos region = entry.getKey();
			BitSet bits = entry.getValue();
			for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
				ChunkPos pos = region.toChunk(i);
				positions.add(pos.toLong());
			}
		}
		if (positions.isEmpty()) return;
		long[] packed = new long[positions.size()];
		for (int i = 0; i < packed.length; i++) packed[i] = positions.get(i);
		PENDING_TERRAIN_UPDATES.add(new TerrainUpdate(atlasData, summary, packed));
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
		return emptyTileReady ? cachedEmptyTile : emptyTile();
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

	public static boolean isHudSnapshotUsable(RegistryKey<World> dimension, ChunkPos center, int playerBlockY) {
		SnapshotKey active = activeSnapshot;
		if (active == null || !active.dimension().equals(dimension)) return false;
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		CaveAtlasData data = atlasData == null ? null : DATA.get(atlasData);
		if (data == null) return false;
		if (active.y() == bucketCenter(playerBlockY)) return true;
		return data.isPlayerYAreaBaked(active.y(), center, 0);
	}

	public static boolean isHudSnapshotUsable(RegistryKey<World> dimension, ChunkPos center) {
		MinecraftClient client = MinecraftClient.getInstance();
		int playerY = client.player == null ? 0 : client.player.getBlockY();
		return isHudSnapshotUsable(dimension, center, playerY);
	}

	public static boolean toggle(@Nullable RegistryKey<World> dimension) {
		if (!isSupported(dimension)) return false;
		CYCLE.next();
		CaveLayer layer = currentLayer();
		if (layer == null) return true;
		WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
		CaveAtlasData data = data(atlasData);
		data.touchDimension(dimension);
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		MinecraftClient client = MinecraftClient.getInstance();
		ChunkPos center = client.player != null ? client.player.getChunkPos() : new ChunkPos(0, 0);
		int radius = HUD_VIEW_CHUNKS;
		if (client.currentScreen instanceof AtlasScreen atlasScreen) {
			center = screenCenterChunk(atlasScreen);
			radius = bookViewChunkRadius(atlasScreen);
		}
		if (layer.selector() instanceof CaveLayer.PlayerY) {
			if (client.player != null) {
				if (client.world != null && dimension.equals(client.world.getRegistryKey())) {
					CaveProfileScanner.queuePlayerArea(client.world, client.player.getChunkPos(), 2, false);
					CaveProfileScanner.requestArea(dimension, client.world, center, radius);
				}
				tickPlayerYForDimension(dimension, client.player.getBlockY(), true, chunkLimit(), true, center, radius);
			}
		} else {
			Predicate<ChunkPos> bakeable = layerBakeable(dimension, summary, layer);
			data.ensureLayerArea(summary, layer, center, radius, bakeable);
		}
		return true;
	}

	private static Predicate<ChunkPos> layerBakeable(RegistryKey<World> dimension, @Nullable WorldSummary summary, CaveLayer layer) {
		if (layer.selector() instanceof CaveLayer.AllDepths) {
			return pos -> hasBakeableProfile(dimension, pos);
		}
		return pos -> summary != null && summary.terrain() != null && summary.terrain().get(pos) != null;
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

	private static void clearSnapshotState() {
		READY.clear();
		activeSnapshot = null;
		previousSnapshot = null;
		targetSnapshot = null;
		pendingTarget = null;
		transitionStartNanos = 0L;
		pendingTargetSinceNanos = 0L;
		targetAdoptedNanos = 0L;
	}

	private static void onDimensionChanged() {
		clearSnapshotState();
		CaveMapRenderer.retainPlayerY(Map.of());
		for (CaveAtlasData data : DATA.values()) data.dropAllPlayerY();
	}

	public static int targetPlayerY(RegistryKey<World> dimension) {
		SnapshotKey target = targetSnapshot;
		return target != null && target.dimension().equals(dimension) ? target.y() : Integer.MIN_VALUE;
	}

	public static void onLayerTexturesEvicted(RegistryKey<World> dimension, String layerId) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		CaveAtlasData data = atlasData == null ? null : DATA.get(atlasData);
		if (data != null) data.invalidateLayer(layerId);
	}

	public static void onLayerRegionEvicted(RegistryKey<World> dimension, String layerId, int regionX, int regionZ) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		CaveAtlasData data = atlasData == null ? null : DATA.get(atlasData);
		if (data != null) data.invalidateLayerRegion(layerId, regionX, regionZ);
	}

	public static void onPlayerYRegionEvicted(RegistryKey<World> dimension, int y, int regionX, int regionZ) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		CaveAtlasData data = atlasData == null ? null : DATA.get(atlasData);
		if (data != null) data.invalidatePlayerYRegion(y, regionX, regionZ);
	}

	public static void onPlayerYTexturesDropped(RegistryKey<World> dimension, int y) {
		WorldAtlasData atlasData = WorldAtlasData.WORLDS.get(dimension);
		CaveAtlasData data = atlasData == null ? null : DATA.get(atlasData);
		if (data != null) data.dropPlayerY(y);
	}

	private static void cancelUnreadyTarget() {
		pendingTarget = null;
		if (targetSnapshot != null && !targetSnapshot.equals(activeSnapshot) && !READY.contains(targetSnapshot)) {
			dropSnapshot(targetSnapshot);
			targetSnapshot = null;
		}
	}

	private static Map<RegistryKey<World>, Set<Integer>> keepMap(@Nullable SnapshotKey protectedKey) {
		Map<RegistryKey<World>, Set<Integer>> keep = new HashMap<>();
		for (SnapshotKey key : READY) keep.computeIfAbsent(key.dimension(), k -> new HashSet<>()).add(key.y());
		addKeep(keep, activeSnapshot);
		addKeep(keep, targetSnapshot);
		addKeep(keep, pendingTarget);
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
				if (candidate.equals(pendingTarget)) continue;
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
	 * viewer while something actually displays the slice. The desired bucket
	 * only becomes the target after a short settle window while an active slice
	 * is usable, and activates once its bootstrap ring is baked (or grace expires).
	 */
	private static void tickPlayerYForDimension(RegistryKey<World> dimension, int playerY,
												boolean activateDesired, int currentBudget, boolean prefetchNeighbors,
												ChunkPos center, int radius) {
		if (!isSupported(dimension)) return;
		WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
		CaveAtlasData data = data(atlasData);
		data.touchDimension(dimension);
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		long now = System.nanoTime();
		SnapshotKey desired = new SnapshotKey(dimension, bucketCenter(playerY));
		boolean activeMatches = activeSnapshot != null && activeSnapshot.dimension().equals(dimension);
		boolean activeUsable = activeMatches
			&& (activeSnapshot.y() == desired.y() || data.isPlayerYAreaBaked(activeSnapshot.y(), center, 0));

		if (desired.equals(activeSnapshot)) {
			pendingTarget = null;
			if (targetSnapshot != null && !targetSnapshot.equals(activeSnapshot) && !READY.contains(targetSnapshot)) {
				dropSnapshot(targetSnapshot);
			}
			targetSnapshot = null;
		} else if (activateDesired) {
			if (!desired.equals(pendingTarget)) {
				pendingTarget = desired;
				pendingTargetSinceNanos = now;
			}
			int activeY = activeMatches ? activeSnapshot.y() : Integer.MIN_VALUE;
			if (CaveSnapshotPolicy.shouldRetarget(now, pendingTargetSinceNanos, TARGET_SETTLE_NANOS, activeUsable, activeY, desired.y())) {
				pendingTarget = null;
				if (!desired.equals(targetSnapshot)) {
					if (targetSnapshot != null && !targetSnapshot.equals(activeSnapshot) && !READY.contains(targetSnapshot)) {
						dropSnapshot(targetSnapshot);
					}
					targetSnapshot = desired;
					targetAdoptedNanos = now;
					CaveMapRenderer.retainPlayerY(keepMap(null));
				}
			}
		}

		boolean workingDesired = desired.equals(activeSnapshot) || desired.equals(targetSnapshot);
		if (workingDesired) {
			data.setPlayerYViewport(desired.y(), center, radius);
			data.ensurePlayerYArea(summary, desired.y(), center, radius, pos -> hasBakeableProfile(dimension, pos));
			data.tickPlayerY(summary, desired.y(), currentBudget);
		}

		boolean desiredActive = desired.equals(activeSnapshot);
		if (!desiredActive && desired.equals(targetSnapshot) && activateDesired) {
			boolean usable = data.isPlayerYAreaBaked(desired.y(), center, BOOTSTRAP_RADIUS)
				|| now - targetAdoptedNanos >= ACTIVATION_GRACE_NANOS;
			if (usable) {
				READY.add(desired);
				targetSnapshot = null;
				pendingTarget = null;
				activateSnapshot(data, desired);
				desiredActive = true;
			}
		}

		if (!desiredActive) {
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
			if (READY.contains(neighbor) || neighbor.equals(activeSnapshot) || neighbor.equals(targetSnapshot) || neighbor.equals(pendingTarget)) continue;
			if (CaveMapRenderer.playerYTextureCount() >= MAX_PLAYER_Y_TEXTURES - 2) break;
			data.ensurePlayerYArea(summary, neighbor.y(), center, neighborRadius, pos -> hasBakeableProfile(dimension, pos));
			data.tickPlayerY(summary, neighbor.y(), BACKGROUND_NEIGHBOR_LIMIT);
			if (!data.isLoadingPlayerY(neighbor.y()) && data.isPlayerYAreaBaked(neighbor.y(), center, BOOTSTRAP_RADIUS)) {
				READY.add(neighbor);
				trimCache(data, neighbor);
				if (!READY.contains(neighbor)) break;
			}
		}
		if (READY.size() > MAX_READY_SNAPSHOTS || CaveMapRenderer.playerYTextureCount() > MAX_PLAYER_Y_TEXTURES) {
			trimCache(data, targetSnapshot != null ? targetSnapshot : activeSnapshot);
		}
	}

	private static void refreshEmptyTile() {
		if (AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS) {
			cachedEmptyTile = TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds"));
		} else {
			cachedEmptyTile = null;
		}
		emptyTileReady = true;
	}

	private static void seedTrackedAtlases() {
		for (Map.Entry<WorldAtlasData, CaveAtlasData> entry : DATA.entrySet()) {
			seedFromWorld(entry.getKey(), entry.getValue());
		}
	}

	private static void drainTerrainUpdates() {
		int remaining = 256;
		boolean processed = false;
		while (remaining > 0) {
			TerrainUpdate update = PENDING_TERRAIN_UPDATES.poll();
			if (update == null) break;
			CaveAtlasData data = DATA.get(update.atlasData());
			if (data == null || !isSupported(update.summary().dimension())) continue;
			data.touchDimension(update.summary().dimension());
			long[] positions = update.chunkPositions();
			int take = Math.min(remaining, positions.length);
			for (int i = 0; i < take; i++) {
				data.onTerrainChunkUpdated(new ChunkPos(positions[i]));
				remaining--;
				processed = true;
			}
			if (take < positions.length) {
				long[] rest = new long[positions.length - take];
				System.arraycopy(positions, take, rest, 0, rest.length);
				PENDING_TERRAIN_UPDATES.add(new TerrainUpdate(update.atlasData(), update.summary(), rest));
				break;
			}
		}
		if (processed) CaveMapRenderer.invalidateBandCache();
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
		refreshEmptyTile();
		drainTerrainUpdates();
		seedTrackedAtlases();

		RegistryKey<World> playerDim = client.world.getRegistryKey();
		if (lastPlayerDimension != null && !lastPlayerDimension.equals(playerDim)) {
			onDimensionChanged();
		}
		lastPlayerDimension = playerDim;

		AtlasScreen screen = client.currentScreen instanceof AtlasScreen atlasScreen ? atlasScreen : null;
		if (screen != null && screen.dim() == null) {
			CaveMapRenderer.uploadDirty();
			return;
		}
		CaveLayer layer = currentLayer();
		int playerY = client.player.getBlockY();
		boolean playerYLayer = layer != null && layer.selector() instanceof CaveLayer.PlayerY;
		boolean viewingPlayerYHere = screen != null && playerYLayer
			&& screen.dim().equals(playerDim) && isEffective(screen.dim(), layer);
		boolean viewingPlayerYElsewhere = screen != null && playerYLayer
			&& !screen.dim().equals(playerDim) && isEffective(screen.dim(), layer);
		boolean hudDemand = screen == null && isSupported(playerDim) && CavernsHud.hasHudDemand(playerDim);

		if (CaveTickPolicy.shouldMaintainPlayerY(hudDemand, viewingPlayerYHere, isSupported(playerDim))) {
			if (viewingPlayerYHere) {
				ChunkPos center = screenCenterChunk(screen);
				int radius = bookViewChunkRadius(screen);
				CaveProfileScanner.requestArea(playerDim, client.world, center, radius);
				tickPlayerYForDimension(playerDim, playerY, true, chunkLimit(), true, center, radius);
			} else if (hudDemand) {
				ChunkPos center = client.player.getChunkPos();
				int radius = Math.max(1, CavernsHud.hudRadiusChunks(playerDim));
				CaveProfileScanner.requestArea(playerDim, client.world, center, radius);
				tickPlayerYForDimension(playerDim, playerY, true, chunkLimit(), true, center, radius);
			}
		}

		if (screen == null) {
			if (!hudDemand) cancelUnreadyTarget();
			CaveMapRenderer.uploadDirty();
			return;
		}

		RegistryKey<World> dimension = screen.dim();
		boolean effective = isEffective(dimension, layer);
		if (viewingPlayerYHere || viewingPlayerYElsewhere) {
			if (viewingPlayerYElsewhere) {
				ChunkPos center = screenCenterChunk(screen);
				int radius = bookViewChunkRadius(screen);
				CaveProfileScanner.requestArea(dimension, client.world, center, radius);
				tickPlayerYForDimension(dimension, playerY, true, chunkLimit(), true, center, radius);
			}
			CaveMapRenderer.uploadDirty();
			return;
		}

		if (!effective || layer == null) {
			CaveMapRenderer.uploadDirty();
			return;
		}

		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
		CaveAtlasData data = data(atlasData);
		data.touchDimension(dimension);

		ChunkPos center = screenCenterChunk(screen);
		int radius = bookViewChunkRadius(screen);
		CaveProfileScanner.requestArea(dimension, client.world, center, radius);
		data.ensureLayerArea(summary, layer, center, radius, layerBakeable(dimension, summary, layer));
		data.tick(summary, layer, chunkLimit());
		CaveMapRenderer.uploadDirty();
	}

	public static void reset() {
		CYCLE.reset();
		DATA.clear();
		hasAnyTrackedData = false;
		CaveMapRenderer.reset();
		clearSnapshotState();
		lastPlayerDimension = null;
		PENDING_TERRAIN_UPDATES.clear();
		cachedEmptyTile = null;
		emptyTileReady = false;
	}

	private static @Nullable TileTexture emptyTile() {
		if (AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS) {
			return TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds"));
		}
		return null;
	}
}
