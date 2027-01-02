package dev.xhyrom.caverns;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.xhyrom.caverns.core.CaveCellGrid;
import dev.xhyrom.caverns.core.CaveLayer;
import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.ChunkSliceProfile;
import dev.xhyrom.caverns.core.RegionDirtyTiles;
import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.antique_atlas.util.DrawBatcher;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.terrain.WorldTerrain;
import folk.sisby.surveyor.util.RegionPos;
import folk.sisby.surveyor.util.RegistryPalette;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Renders cave slices as Antique Atlas style ink drawings on parchment.
 * Each explored chunk is 16x16 pixels (one pixel per block) in a lazily
 * allocated 512x512 dynamic region texture. Ink is RGB (51, 0, 0) with alpha;
 * transparent pixels let the book paper show through.
 */
public final class CaveMapRenderer {
	private static final String TEXTURE_PREFIX = "caverns/cave_map";
	private static final int REGION_PIXELS = RegionPos.BLOCK_SIZE;
	private static final int TOP_Y = 999;
	private static final int INK_RED = 51;
	private static final int MAX_REGION_TEXTURES = 32;
	private static final int MAX_PLAYER_Y_TEXTURES = 24;
	private static final int MAX_BAND_CACHE = 64;

	private static final Map<BucketKey, Bucket> BUCKETS = new LinkedHashMap<>();
	private static final Map<BandCacheKey, BandChunkData> BAND_CACHE = new LinkedHashMap<>(32, 0.75F, true);
	private static final Map<Biome, Integer> BIOME_CLASSES = new IdentityHashMap<>();
	private static final Map<Block, Boolean> BLOCK_DEEPSLATE = new IdentityHashMap<>();
	private static final SliceView VIEW = new SliceView();
	private static final CaveCellGrid GRID = new CaveCellGrid();
	private static int totalTextures;
	private static double lastViewMinX = Double.NEGATIVE_INFINITY;
	private static double lastViewMinZ = Double.NEGATIVE_INFINITY;
	private static double lastViewMaxX = Double.POSITIVE_INFINITY;
	private static double lastViewMaxZ = Double.POSITIVE_INFINITY;

	private CaveMapRenderer() {
	}

	private record BucketKey(RegistryKey<World> dimension, String layerId, int playerY) {
	}

	private record BandCacheKey(RegistryKey<World> dimension, int minY, int maxY, long chunkPos) {
	}

	private static final class RegionTexture {
		final Identifier id;
		final NativeImageBackedTexture texture;
		final RegionDirtyTiles dirty = new RegionDirtyTiles();

		RegionTexture(Identifier id, NativeImageBackedTexture texture) {
			this.id = id;
			this.texture = texture;
		}
	}

	private static final class Bucket {
		final LinkedHashMap<RegionPos, RegionTexture> regions = new LinkedHashMap<>(16, 0.75F, true);
	}

	public static void invalidateBandCache() {
		BAND_CACHE.clear();
	}

	public static boolean bakeChunk(RegistryKey<World> dimension, @Nullable WorldSummary summary, CaveLayer layer, ChunkPos pos, int playerY) {
		boolean playerYLayer = layer.selector() instanceof CaveLayer.PlayerY;
		boolean profileLayer = playerYLayer || layer.selector() instanceof CaveLayer.AllDepths;
		int yTag = playerYLayer ? playerY : Integer.MIN_VALUE;

		if (profileLayer) {
			if (CaveSliceStore.getProfile(dimension, pos) == null) return false;
		} else if (!(layer.selector() instanceof CaveLayer.Band)) {
			return false;
		} else if (summary == null || summary.terrain() == null || summary.terrain().get(pos) == null) {
			return false;
		}

		SliceView view = VIEW;
		view.reset(dimension, summary, layer, playerY, pos);
		GRID.clear();
		int startX = pos.getStartX();
		int startZ = pos.getStartZ();
		for (int gz = 0; gz < CaveCellGrid.SIZE; gz++) {
			for (int gx = 0; gx < CaveCellGrid.SIZE; gx++) {
				GRID.set(gx, gz, view.cellAt(startX - 2 + gx, startZ - 2 + gz));
			}
		}
		GRID.computeNearSolid(2);

		RegionPos regionPos = RegionPos.of(pos);
		BucketKey key = new BucketKey(dimension, layer.id(), yTag);
		RegionTexture region = regionTexture(key, regionPos);
		NativeImageBackedTexture texture = region.texture;
		if (texture.getImage() == null) return false;

		int baseX = (pos.x - regionPos.chunkX()) * 16;
		int baseZ = (pos.z - regionPos.chunkZ()) * 16;
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				int worldX = startX + x;
				int worldZ = startZ + z;
				int alpha = inkAlpha(GRID.get(x + 2, z + 2), GRID, x + 2, z + 2, worldX, worldZ);
				texture.getImage().setColor(baseX + x, baseZ + z, (alpha << 24) | INK_RED);
			}
		}

		region.dirty.mark(baseX, baseZ);
		return true;
	}

	private static int inkAlpha(long cell, CaveCellGrid grid, int gx, int gz, int worldX, int worldZ) {
		if (CaveCellGrid.isUnknown(cell)) return 0;
		int n = hash8(worldX, worldZ);

		if (!CaveCellGrid.isOpen(cell)) {
			if (n < 6) return 40 + n * 5;
			if (n == 6) return 90;
			return 0;
		}

		boolean edge = grid.isKnownSolid(gx + 1, gz) || grid.isKnownSolid(gx - 1, gz)
			|| grid.isKnownSolid(gx, gz + 1) || grid.isKnownSolid(gx, gz - 1);
		if (edge) return 235;

		boolean near = grid.nearSolid(gx, gz);
		int alpha;
		int fluid = CaveCellGrid.fluid(cell);
		if (fluid == ChunkSliceProfile.FLUID_WATER) {
			alpha = Math.floorMod(worldZ + Math.floorDiv(worldX, 2), 2) == 0 && n < 170 ? 150 : (n < 12 ? 90 : 0);
		} else if (fluid == ChunkSliceProfile.FLUID_LAVA) {
			alpha = n < 50 ? 200 : (near ? 80 : 0);
		} else {
			int biomeClass = CaveCellGrid.biomeClass(cell);
			if (biomeClass == 1) {
				if (n < 45) {
					alpha = 170;
				} else if (Math.floorMod(worldX + worldZ * 3, 5) == 0) {
					alpha = 105;
				} else {
					alpha = near ? 55 : 0;
				}
			} else if (biomeClass == 2) {
				if ((Math.floorMod(worldX, 3) == 0 && Math.floorMod(worldZ, 2) == 0) || n < 22) {
					alpha = 145;
				} else {
					alpha = near ? 65 : 0;
				}
			} else if (biomeClass == 3) {
				if (Math.floorMod(worldX + worldZ, 3) == 0 && n < 190) {
					alpha = 120;
				} else {
					alpha = n < 16 ? 170 : 0;
				}
			} else if (CaveCellGrid.deep(cell)) {
				if (near && Math.floorMod(worldX + worldZ, 2) == 0) {
					alpha = 85;
				} else if (Math.floorMod(worldX + worldZ, 3) == 0 && n < 170) {
					alpha = 110;
				} else {
					alpha = n < 14 ? 150 : 0;
				}
			} else if (near && Math.floorMod(worldX + worldZ, 2) == 0) {
				alpha = 65;
			} else if (near && n < 85) {
				alpha = 40;
			} else if (n < 12) {
				alpha = 140;
			} else {
				alpha = n < 28 ? 40 : 0;
			}
		}

		int distance = CaveCellGrid.distance(cell);
		if (distance > 1 && alpha > 0) {
			int fade = Math.max(55, 100 - (distance - 1) * 5);
			alpha = alpha * fade / 100;
		}
		return alpha;
	}

	private static int hash8(int x, int z) {
		int h = x * 374761393 + z * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		h = h ^ (h >>> 16);
		return h & 255;
	}

	private static int biomeClass(@Nullable Biome biome, Registry<Biome> registry) {
		if (biome == null) return 0;
		Integer cached = BIOME_CLASSES.get(biome);
		if (cached != null) return cached;
		String path = registry.getId(biome).getPath();
		int value = switch (path) {
			case "lush_caves" -> 1;
			case "dripstone_caves" -> 2;
			case "deep_dark" -> 3;
			default -> 0;
		};
		BIOME_CLASSES.put(biome, value);
		return value;
	}

	private static boolean blockDeepslate(@Nullable Block block) {
		if (block == null) return false;
		Boolean cached = BLOCK_DEEPSLATE.get(block);
		if (cached != null) return cached;
		boolean value = Registries.BLOCK.getId(block).getPath().contains("deepslate");
		BLOCK_DEEPSLATE.put(block, value);
		return value;
	}

	private static final class SliceView {
		private RegistryKey<World> dimension;
		private @Nullable WorldSummary summary;
		private CaveLayer layer;
		private int playerY;
		private int playerYRange;
		private boolean playerYLayer;
		private boolean allDepthsLayer;
		private int baseChunkX;
		private int baseChunkZ;
		private final boolean[] explored = new boolean[9];
		private final Map<Long, ChunkSliceProfile> profiles = new HashMap<>();
		private final Set<Long> missingProfiles = new HashSet<>();
		private final Map<Long, BandChunkData> bandChunks = new HashMap<>();
		private final Set<Long> missingBandChunks = new HashSet<>();
		private final Map<ChunkSliceProfile, byte[]> profileBiomeClasses = new IdentityHashMap<>();
		private final Map<ChunkSliceProfile, boolean[]> profileBlockDeepslate = new IdentityHashMap<>();

		private void reset(RegistryKey<World> dimension, @Nullable WorldSummary summary, CaveLayer layer, int playerY, ChunkPos centerChunk) {
			this.dimension = dimension;
			this.summary = summary;
			this.layer = layer;
			this.playerY = playerY;
			this.playerYRange = Math.max(0, Math.min(24, CavernsConfig.INSTANCE.playerYRange));
			this.playerYLayer = layer.selector() instanceof CaveLayer.PlayerY;
			this.allDepthsLayer = layer.selector() instanceof CaveLayer.AllDepths;
			this.baseChunkX = centerChunk.x;
			this.baseChunkZ = centerChunk.z;
			for (int dz = -1; dz <= 1; dz++) {
				for (int dx = -1; dx <= 1; dx++) {
					explored[(dz + 1) * 3 + (dx + 1)] = CavernsAtlas.isExplored(dimension, ChunkPos.toLong(centerChunk.x + dx, centerChunk.z + dz));
				}
			}
			profiles.clear();
			missingProfiles.clear();
			bandChunks.clear();
			missingBandChunks.clear();
			profileBiomeClasses.clear();
			profileBlockDeepslate.clear();
		}

		private boolean explored(int chunkX, int chunkZ) {
			int dx = chunkX - baseChunkX;
			int dz = chunkZ - baseChunkZ;
			if (dx >= -1 && dx <= 1 && dz >= -1 && dz <= 1) {
				return explored[(dz + 1) * 3 + (dx + 1)];
			}
			return CavernsAtlas.isExplored(dimension, ChunkPos.toLong(chunkX, chunkZ));
		}

		private long cellAt(int worldX, int worldZ) {
			int chunkX = worldX >> 4;
			int chunkZ = worldZ >> 4;
			int localX = worldX & 15;
			int localZ = worldZ & 15;
			if (!explored(chunkX, chunkZ)) return CaveCellGrid.unknownCell();

			if (playerYLayer || allDepthsLayer) {
				long key = ChunkPos.toLong(chunkX, chunkZ);
				if (missingProfiles.contains(key)) return CaveCellGrid.unknownCell();
				ChunkSliceProfile profile = profiles.get(key);
				if (profile == null) {
					profile = CaveSliceStore.getProfile(dimension, new ChunkPos(chunkX, chunkZ));
					if (profile == null) {
						missingProfiles.add(key);
						return CaveCellGrid.unknownCell();
					}
					profiles.put(key, profile);
				}
				byte[] biomeClasses = profileBiomeClasses.computeIfAbsent(profile, SliceView::computeBiomeClasses);
				boolean[] blockDeep = profileBlockDeepslate.computeIfAbsent(profile, SliceView::computeBlockDeepslate);
				if (playerYLayer) {
					ChunkSliceProfile.Span best = null;
					int bestDistance = Integer.MAX_VALUE;
					for (ChunkSliceProfile.Span span : profile.columns()[localX * 16 + localZ]) {
						int lowestFeet = span.floorY() + 1;
						int highestFeet = span.ceilingY() - 2;
						int distance;
						if (span.containsFeet(playerY)) {
							distance = 0;
						} else if (playerY < lowestFeet) {
							distance = lowestFeet - playerY;
						} else {
							distance = playerY - highestFeet;
						}
						if (distance <= playerYRange && distance < bestDistance) {
							best = span;
							bestDistance = distance;
						}
					}
					if (best == null) return CaveCellGrid.rockCell();
					boolean deep = best.floorY() <= 0 || blockDeep[best.block()];
					return CaveCellGrid.cell(false, true, best.fluid(), biomeClasses[best.biome()], deep, bestDistance, best.floorY());
				}
				ChunkSliceProfile.Span span = profile.largestSpan(localX, localZ);
				if (span == null) return CaveCellGrid.rockCell();
				boolean deep = span.floorY() <= 0 || blockDeep[span.block()];
				return CaveCellGrid.cell(false, true, span.fluid(), biomeClasses[span.biome()], deep, 0, span.floorY());
			}

			long key = ChunkPos.toLong(chunkX, chunkZ);
			if (missingBandChunks.contains(key)) return CaveCellGrid.rockCell();
			BandChunkData data = bandChunks.get(key);
			if (data == null) {
				data = loadBandChunk(chunkX, chunkZ);
				if (data == null) {
					missingBandChunks.add(key);
					return CaveCellGrid.rockCell();
				}
				bandChunks.put(key, data);
			}
			if (data.raw == null || !data.raw.exists().get(localX * 16 + localZ)) return CaveCellGrid.rockCell();
			CaveLayer.Band band = (CaveLayer.Band) layer.selector();
			int i = localX * 16 + localZ;
			boolean bandDeep = band.maxY() <= 0;
			int waterDepth = data.raw.waterDepths()[i];
			if (!bandDeep && waterDepth > 0) return CaveCellGrid.rockCell();
			int floorY = TOP_Y - data.raw.depths()[i];
			Block block = data.blockPalette.get(data.raw.blocks()[i]);
			Biome biome = data.biomePalette.get(data.raw.biomes()[i]);
			byte fluid = !bandDeep ? ChunkSliceProfile.FLUID_NONE
				: (waterDepth > 0 ? ChunkSliceProfile.FLUID_WATER : ChunkSliceProfile.FLUID_NONE);
			boolean deep = bandDeep || blockDeepslate(block);
			return CaveCellGrid.cell(false, true, fluid, biomeClass(biome, data.biomeRegistry), deep, 0, floorY);
		}

		private @Nullable BandChunkData loadBandChunk(int chunkX, int chunkZ) {
			if (summary == null) return null;
			WorldTerrain terrain = summary.terrain();
			if (terrain == null) return null;
			CaveLayer.Band band = (CaveLayer.Band) layer.selector();
			long chunkPos = ChunkPos.toLong(chunkX, chunkZ);
			BandCacheKey cacheKey = new BandCacheKey(dimension, band.minY(), band.maxY(), chunkPos);
			BandChunkData cached = BAND_CACHE.get(cacheKey);
			if (cached != null) return cached;
			ChunkPos pos = new ChunkPos(chunkPos);
			ChunkSummary chunk = terrain.get(pos);
			if (chunk == null) return null;
			RegistryPalette<Biome>.ValueView biomePalette = terrain.getBiomePalette(pos);
			RegistryPalette<Block>.ValueView blockPalette = terrain.getBlockPalette(pos);
			LayerSummary.Raw raw = chunk.toSingleLayer(band.minY(), band.maxY(), TOP_Y);
			BandChunkData data = new BandChunkData(raw, biomePalette, blockPalette, biomePalette.registry());
			BAND_CACHE.put(cacheKey, data);
			if (BAND_CACHE.size() > MAX_BAND_CACHE) {
				Iterator<BandCacheKey> iterator = BAND_CACHE.keySet().iterator();
				if (iterator.hasNext()) {
					iterator.next();
					iterator.remove();
				}
			}
			return data;
		}

		private static byte[] computeBiomeClasses(ChunkSliceProfile profile) {
			String[] biomes = profile.biomes();
			byte[] result = new byte[biomes.length];
			for (int i = 0; i < biomes.length; i++) {
				result[i] = switch (biomes[i]) {
					case "minecraft:lush_caves" -> 1;
					case "minecraft:dripstone_caves" -> 2;
					case "minecraft:deep_dark" -> 3;
					default -> 0;
				};
			}
			return result;
		}

		private static boolean[] computeBlockDeepslate(ChunkSliceProfile profile) {
			String[] blocks = profile.blocks();
			boolean[] result = new boolean[blocks.length];
			for (int i = 0; i < blocks.length; i++) {
				result[i] = blocks[i].contains("deepslate");
			}
			return result;
		}
	}

	private record BandChunkData(@Nullable LayerSummary.Raw raw, RegistryPalette<Biome>.ValueView biomePalette, RegistryPalette<Block>.ValueView blockPalette, Registry<Biome> biomeRegistry) {
	}

	public static void uploadDirty() {
		for (Bucket bucket : BUCKETS.values()) {
			for (RegionTexture region : bucket.regions.values()) {
				if (region.dirty.isEmpty()) continue;
				NativeImage image = region.texture.getImage();
				if (image == null) {
					region.dirty.drain();
					continue;
				}
				region.texture.bindTexture();
				for (RegionDirtyTiles.DirtyRun run : region.dirty.drain()) {
					image.upload(0, run.x(), run.y(), run.x(), run.y(), run.width(), run.height(), false, false, false, false);
				}
			}
		}
	}

	public static void draw(AtlasScreen screen, DrawContext context) {
		CaveLayer layer = CavernsAtlas.currentLayer();
		if (layer == null || !CavernsAtlas.isEffective(screen.dim(), layer)) return;

		RegistryKey<World> dimension = screen.dim();
		if (layer.selector() instanceof CaveLayer.PlayerY) {
			drawPlayerY(screen, context, dimension, layer.id());
			return;
		}

		double minWorldX = screen.screenXToWorldX(screen.getGuiX() + AtlasRenderer.MAP_BORDER_WIDTH);
		double maxWorldX = screen.screenXToWorldX(screen.getGuiX() + AtlasRenderer.MAP_BORDER_WIDTH + screen.mapWidth());
		double minWorldZ = screen.screenYToWorldZ(screen.getGuiY() + AtlasRenderer.MAP_BORDER_HEIGHT);
		double maxWorldZ = screen.screenYToWorldZ(screen.getGuiY() + AtlasRenderer.MAP_BORDER_HEIGHT + screen.mapHeight());
		setViewportBounds(minWorldX, minWorldZ, maxWorldX, maxWorldZ);
		evictOtherNonPlayerLayers(dimension, layer.id());
		trimNonPlayerToViewport(dimension, layer.id());

		Bucket bucket = BUCKETS.get(new BucketKey(dimension, layer.id(), Integer.MIN_VALUE));
		if (bucket == null) return;
		double pixelsPerBlock = screen.getPixelsPerBlock();
		double regionSize = REGION_PIXELS * pixelsPerBlock;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		try {
			for (Map.Entry<RegionPos, RegionTexture> entry : bucket.regions.entrySet()) {
				RegionPos region = entry.getKey();
				RegionTexture regionTexture = entry.getValue();
				double left = screen.worldXToScreenX(region.blockX()) - screen.getGuiX();
				double top = screen.worldZToScreenY(region.blockZ()) - screen.getGuiY();
				if (left > screen.mapWidth() + 8 || top > screen.mapHeight() + 8 || left + regionSize < -8 || top + regionSize < -8) {
					continue;
				}
				MatrixStack matrices = context.getMatrices();
				matrices.push();
				matrices.translate(left, top, 0.0);
				matrices.scale((float) pixelsPerBlock, (float) pixelsPerBlock, 1.0F);
				context.drawTexture(regionTexture.id, 0, 0, REGION_PIXELS, REGION_PIXELS, 0.0F, 0.0F, REGION_PIXELS, REGION_PIXELS, REGION_PIXELS, REGION_PIXELS);
				matrices.pop();
			}
		} finally {
			RenderSystem.disableBlend();
		}
	}

	private static void drawPlayerY(AtlasScreen screen, DrawContext context, RegistryKey<World> dimension, String layerId) {
		int shownY = CavernsAtlas.displayedPlayerY(dimension);
		if (shownY == Integer.MIN_VALUE) return;
		evictOtherNonPlayerLayers(dimension, CaveLayers.PLAYER_Y.id());

		double pixelsPerBlock = screen.getPixelsPerBlock();
		double regionSize = REGION_PIXELS * pixelsPerBlock;
		float progress = CavernsAtlas.playerYTransitionProgress();
		int previousY = CavernsAtlas.previousPlayerY(dimension);

		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		try {
			if (previousY != Integer.MIN_VALUE && progress < 1.0F) {
				drawPlayerYSnapshot(screen, context, dimension, layerId, previousY, 1.0F - progress, pixelsPerBlock, regionSize);
				drawPlayerYSnapshot(screen, context, dimension, layerId, shownY, progress, pixelsPerBlock, regionSize);
			} else {
				drawPlayerYSnapshot(screen, context, dimension, layerId, shownY, 1.0F, pixelsPerBlock, regionSize);
			}
		} finally {
			RenderSystem.disableBlend();
		}
	}

	private static void drawPlayerYSnapshot(AtlasScreen screen, DrawContext context, RegistryKey<World> dimension, String layerId,
											int y, float alpha, double pixelsPerBlock, double regionSize) {
		if (alpha <= 0.001F) return;
		Bucket bucket = BUCKETS.get(new BucketKey(dimension, layerId, y));
		if (bucket == null) return;
		int alphaInt = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
		int argb = (alphaInt << 24) | 0x00FFFFFF;
		for (Map.Entry<RegionPos, RegionTexture> entry : bucket.regions.entrySet()) {
			RegionPos region = entry.getKey();
			double left = screen.worldXToScreenX(region.blockX()) - screen.getGuiX();
			double top = screen.worldZToScreenY(region.blockZ()) - screen.getGuiY();
			if (left > screen.mapWidth() + 8 || top > screen.mapHeight() + 8 || left + regionSize < -8 || top + regionSize < -8) {
				continue;
			}
			MatrixStack matrices = context.getMatrices();
			matrices.push();
			matrices.translate(left, top, 0.0);
			matrices.scale((float) pixelsPerBlock, (float) pixelsPerBlock, 1.0F);
			DrawBatcher.drawSingle(matrices, null, entry.getValue().id, REGION_PIXELS, REGION_PIXELS, AtlasRenderer.MAX_LIGHT,
				0, 0, 0.0F, REGION_PIXELS, REGION_PIXELS, 0, 0, REGION_PIXELS, REGION_PIXELS, argb, true);
			matrices.pop();
		}
	}

	public static void drawPlayerYWorld(DrawContext context, RegistryKey<World> dimension) {
		drawPlayerYWorld(context, dimension, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
	}

	public static void drawPlayerYWorld(DrawContext context, RegistryKey<World> dimension,
										double minX, double minZ, double maxX, double maxZ) {
		int shownY = CavernsAtlas.displayedPlayerY(dimension);
		if (shownY == Integer.MIN_VALUE) return;
		setViewportBounds(minX, minZ, maxX, maxZ);
		evictOtherNonPlayerLayers(dimension, CaveLayers.PLAYER_Y.id());

		float progress = CavernsAtlas.playerYTransitionProgress();
		int previousY = CavernsAtlas.previousPlayerY(dimension);
		String layerId = CaveLayers.PLAYER_Y.id();
		try (GuiRegionBatcher batcher = new GuiRegionBatcher(context.getMatrices())) {
			if (previousY != Integer.MIN_VALUE && progress < 1.0F) {
				drawPlayerYSnapshotWorld(batcher, dimension, layerId, previousY, 1.0F - progress, minX, minZ, maxX, maxZ);
				drawPlayerYSnapshotWorld(batcher, dimension, layerId, shownY, progress, minX, minZ, maxX, maxZ);
			} else {
				drawPlayerYSnapshotWorld(batcher, dimension, layerId, shownY, 1.0F, minX, minZ, maxX, maxZ);
			}
		}
	}

	private static void drawPlayerYSnapshotWorld(GuiRegionBatcher batcher, RegistryKey<World> dimension, String layerId, int y, float alpha,
												 double minX, double minZ, double maxX, double maxZ) {
		if (alpha <= 0.001F) return;
		Bucket bucket = BUCKETS.get(new BucketKey(dimension, layerId, y));
		if (bucket == null) return;
		int alphaInt = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
		int argb = (alphaInt << 24) | 0x00FFFFFF;
		for (Map.Entry<RegionPos, RegionTexture> entry : bucket.regions.entrySet()) {
			RegionPos region = entry.getKey();
			double regionMinX = region.blockX();
			double regionMinZ = region.blockZ();
			if (regionMinX + REGION_PIXELS < minX || regionMinX > maxX
				|| regionMinZ + REGION_PIXELS < minZ || regionMinZ > maxZ) {
				continue;
			}
			batcher.drawRegion(entry.getValue().id, regionMinX, regionMinZ, REGION_PIXELS, argb);
		}
	}

	public static void invalidateLayer(String layerId) {
		ArrayList<BucketKey> remove = new ArrayList<>();
		for (BucketKey key : BUCKETS.keySet()) {
			if (key.layerId().equals(layerId)) remove.add(key);
		}
		for (BucketKey key : remove) {
			Bucket bucket = BUCKETS.get(key);
			if (bucket != null) destroyBucket(key, bucket);
		}
	}

	public static int playerYTextureCount() {
		int count = 0;
		for (Map.Entry<BucketKey, Bucket> entry : BUCKETS.entrySet()) {
			if (entry.getKey().layerId().equals(CaveLayers.PLAYER_Y.id())) count += entry.getValue().regions.size();
		}
		return count;
	}

	public static int totalTextureCount() {
		return totalTextures;
	}

	public static void retainPlayerY(Map<RegistryKey<World>, Set<Integer>> keepByDimension) {
		ArrayList<BucketKey> remove = new ArrayList<>();
		for (BucketKey key : BUCKETS.keySet()) {
			if (!key.layerId().equals(CaveLayers.PLAYER_Y.id())) continue;
			Set<Integer> keep = keepByDimension.get(key.dimension());
			if (keep != null && keep.contains(key.playerY())) continue;
			remove.add(key);
		}
		for (BucketKey key : remove) {
			Bucket bucket = BUCKETS.get(key);
			if (bucket != null) destroyBucket(key, bucket);
		}
	}

	private static void setViewportBounds(double minX, double minZ, double maxX, double maxZ) {
		lastViewMinX = minX;
		lastViewMinZ = minZ;
		lastViewMaxX = maxX;
		lastViewMaxZ = maxZ;
	}

	private static boolean regionVisible(RegionPos region) {
		double minX = region.blockX();
		double minZ = region.blockZ();
		double maxX = minX + REGION_PIXELS;
		double maxZ = minZ + REGION_PIXELS;
		return maxX >= lastViewMinX - REGION_PIXELS && minX <= lastViewMaxX + REGION_PIXELS
			&& maxZ >= lastViewMinZ - REGION_PIXELS && minZ <= lastViewMaxZ + REGION_PIXELS;
	}

	private static void evictOtherNonPlayerLayers(RegistryKey<World> dimension, String keepLayerId) {
		ArrayList<BucketKey> remove = new ArrayList<>();
		for (BucketKey key : BUCKETS.keySet()) {
			if (key.layerId().equals(CaveLayers.PLAYER_Y.id())) continue;
			if (!key.dimension().equals(dimension) || !key.layerId().equals(keepLayerId)) remove.add(key);
		}
		for (BucketKey key : remove) {
			Bucket bucket = BUCKETS.get(key);
			if (bucket != null) destroyBucket(key, bucket);
		}
	}

	private static void trimNonPlayerToViewport(RegistryKey<World> dimension, String layerId) {
		if (layerId.equals(CaveLayers.PLAYER_Y.id())) return;
		BucketKey key = new BucketKey(dimension, layerId, Integer.MIN_VALUE);
		Bucket bucket = BUCKETS.get(key);
		if (bucket == null) return;
		for (RegionPos region : new ArrayList<>(bucket.regions.keySet())) {
			if (!regionVisible(region)) destroyRegion(key, bucket, region);
		}
	}

	private static void reserveSlot(BucketKey requesting, RegionPos requestedRegion) {
		while (totalTextures >= MAX_REGION_TEXTURES) {
			if (!evictOne(requesting, requestedRegion)) break;
		}
	}

	private static boolean evictOne(BucketKey requesting, RegionPos requestedRegion) {
		for (Map.Entry<BucketKey, Bucket> entry : new ArrayList<>(BUCKETS.entrySet())) {
			BucketKey key = entry.getKey();
			Bucket bucket = entry.getValue();
			if (bucket.regions.isEmpty()) continue;
			if (key.layerId().equals(CaveLayers.PLAYER_Y.id())) continue;
			if (!key.dimension().equals(requesting.dimension()) || !key.layerId().equals(requesting.layerId())) {
				return destroyOldestRegion(key, bucket);
			}
		}
		for (Map.Entry<BucketKey, Bucket> entry : new ArrayList<>(BUCKETS.entrySet())) {
			BucketKey key = entry.getKey();
			if (!key.layerId().equals(CaveLayers.PLAYER_Y.id())) continue;
			Bucket bucket = entry.getValue();
			if (bucket.regions.isEmpty()) continue;
			int displayed = CavernsAtlas.displayedPlayerY(key.dimension());
			int previous = CavernsAtlas.previousPlayerY(key.dimension());
			int target = CavernsAtlas.targetPlayerY(key.dimension());
			if (key.playerY() == displayed || key.playerY() == previous || key.playerY() == target) continue;
			return destroyOldestRegion(key, bucket);
		}
		return false;
	}

	private static boolean destroyOldestRegion(BucketKey key, Bucket bucket) {
		for (RegionPos region : new ArrayList<>(bucket.regions.keySet())) {
			return destroyRegion(key, bucket, region);
		}
		return false;
	}

	private static boolean destroyRegion(BucketKey key, Bucket bucket, RegionPos region) {
		RegionTexture removed = bucket.regions.remove(region);
		if (removed == null) return false;
		MinecraftClient.getInstance().getTextureManager().destroyTexture(removed.id);
		totalTextures--;
		if (key.layerId().equals(CaveLayers.PLAYER_Y.id())) {
			CavernsAtlas.onPlayerYRegionEvicted(key.dimension(), key.playerY(), region.x(), region.z());
		} else {
			CavernsAtlas.onLayerRegionEvicted(key.dimension(), key.layerId(), region.x(), region.z());
		}
		if (bucket.regions.isEmpty()) BUCKETS.remove(key);
		return true;
	}

	private static void destroyBucket(BucketKey key, Bucket bucket) {
		for (RegionTexture region : bucket.regions.values()) {
			MinecraftClient.getInstance().getTextureManager().destroyTexture(region.id);
			totalTextures--;
		}
		bucket.regions.clear();
		BUCKETS.remove(key);
		if (key.layerId().equals(CaveLayers.PLAYER_Y.id())) {
			CavernsAtlas.onPlayerYTexturesDropped(key.dimension(), key.playerY());
		} else {
			CavernsAtlas.onLayerTexturesEvicted(key.dimension(), key.layerId());
		}
	}

	public static void reset() {
		for (Bucket bucket : BUCKETS.values()) {
			for (RegionTexture region : bucket.regions.values()) {
				MinecraftClient.getInstance().getTextureManager().destroyTexture(region.id);
			}
		}
		BUCKETS.clear();
		BAND_CACHE.clear();
		totalTextures = 0;
	}

	private static RegionTexture regionTexture(BucketKey key, RegionPos regionPos) {
		Bucket bucket = BUCKETS.computeIfAbsent(key, ignored -> new Bucket());
		RegionTexture existing = bucket.regions.get(regionPos);
		if (existing != null) return existing;
		reserveSlot(key, regionPos);
		bucket = BUCKETS.computeIfAbsent(key, ignored -> new Bucket());
		existing = bucket.regions.get(regionPos);
		if (existing != null) return existing;
		NativeImageBackedTexture texture = new NativeImageBackedTexture(REGION_PIXELS, REGION_PIXELS, true);
		Identifier id = MinecraftClient.getInstance().getTextureManager().registerDynamicTexture(TEXTURE_PREFIX, texture);
		texture.setFilter(false, false);
		texture.upload();
		RegionTexture created = new RegionTexture(id, texture);
		bucket.regions.put(regionPos, created);
		totalTextures++;
		return created;
	}
}
