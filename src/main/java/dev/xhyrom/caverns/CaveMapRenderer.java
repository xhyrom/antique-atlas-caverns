package dev.xhyrom.caverns;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.xhyrom.caverns.core.CaveLayer;
import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.ChunkSliceProfile;
import dev.xhyrom.caverns.core.DirtyRect;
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
	private static final int INK_ALPHA = 0xFF000000;

	private static final Map<TextureKey, RegionTexture> TEXTURES = new HashMap<>();
	private static final Map<TextureKey, DirtyRect> DIRTY = new LinkedHashMap<>();

	private CaveMapRenderer() {
	}

	private record TextureKey(RegistryKey<World> dimension, String layerId, RegionPos region, int playerY) {
	}

	private record RegionTexture(Identifier id, NativeImageBackedTexture texture) {
	}

	private record Cell(boolean unknown, boolean open, String blockId, String biomeId, byte fluid, int floorY, int distance) {
		static final Cell UNKNOWN = new Cell(true, false, "", "", ChunkSliceProfile.FLUID_NONE, 0, 0);
		static final Cell ROCK = new Cell(false, false, "", "", ChunkSliceProfile.FLUID_NONE, 0, 0);
	}

	public static boolean bakeChunk(RegistryKey<World> dimension, @Nullable WorldSummary summary, CaveLayer layer, ChunkPos pos, int playerY) {
		boolean playerYLayer = layer.selector() instanceof CaveLayer.PlayerY;
		boolean profileLayer = playerYLayer || layer.selector() instanceof CaveLayer.AllDepths;
		int yTag = playerYLayer ? playerY : Integer.MIN_VALUE;

		if (profileLayer) {
			if (CaveSliceStore.getProfile(dimension, pos) == null) return false;
		} else if (!(layer.selector() instanceof CaveLayer.Band band)) {
			return false;
		} else {
			if (summary == null || summary.terrain() == null || summary.terrain().get(pos) == null) return false;
		}

		SliceView view = new SliceView(dimension, summary, layer, playerY);
		Cell[][] grid = new Cell[20][20];
		int startX = pos.getStartX();
		int startZ = pos.getStartZ();
		for (int gz = 0; gz < 20; gz++) {
			for (int gx = 0; gx < 20; gx++) {
				grid[gz][gx] = view.cellAt(startX - 2 + gx, startZ - 2 + gz);
			}
		}

		RegionPos regionPos = RegionPos.of(pos);
		TextureKey key = new TextureKey(dimension, layer.id(), regionPos, yTag);
		RegionTexture region = regionTexture(key);
		NativeImageBackedTexture texture = region.texture();
		if (texture.getImage() == null) return false;

		int baseX = (pos.x - regionPos.chunkX()) * 16;
		int baseZ = (pos.z - regionPos.chunkZ()) * 16;
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				int worldX = startX + x;
				int worldZ = startZ + z;
				int alpha = inkAlpha(grid[z + 2][x + 2], grid, x + 2, z + 2, worldX, worldZ);
				texture.getImage().setColor(baseX + x, baseZ + z, (alpha << 24) | (0 << 16) | (0 << 8) | INK_RED);
			}
		}

		DIRTY.computeIfAbsent(key, ignored -> new DirtyRect()).mark(baseX, baseZ, 16, 16);
		return true;
	}

	private static int inkAlpha(Cell cell, Cell[][] grid, int gx, int gz, int worldX, int worldZ) {
		if (cell.unknown()) return 0;
		int n = hash8(worldX, worldZ);

		if (!cell.open()) {
			if (n < 6) return 40 + n * 5;
			if (n == 6) return 90;
			return 0;
		}

		boolean edge = isKnownSolid(grid, gx + 1, gz) || isKnownSolid(grid, gx - 1, gz) || isKnownSolid(grid, gx, gz + 1) || isKnownSolid(grid, gx, gz - 1);
		if (edge) return 235;

		boolean near = false;
		for (int dz = -2; dz <= 2 && !near; dz++) {
			for (int dx = -2; dx <= 2; dx++) {
				if (dx == 0 && dz == 0) continue;
				if (isKnownSolid(grid, gx + dx, gz + dz)) {
					near = true;
					break;
				}
			}
		}

		int alpha;
		if (cell.fluid() == ChunkSliceProfile.FLUID_WATER) {
			alpha = Math.floorMod(worldZ + Math.floorDiv(worldX, 2), 2) == 0 && n < 170 ? 150 : (n < 12 ? 90 : 0);
		} else if (cell.fluid() == ChunkSliceProfile.FLUID_LAVA) {
			alpha = n < 50 ? 200 : (near ? 80 : 0);
		} else {
			String biome = cell.biomeId();
			if ("minecraft:lush_caves".equals(biome)) {
				if (n < 45) {
					alpha = 170;
				} else if (Math.floorMod(worldX + worldZ * 3, 5) == 0) {
					alpha = 105;
				} else {
					alpha = near ? 55 : 0;
				}
			} else if ("minecraft:dripstone_caves".equals(biome)) {
				if ((Math.floorMod(worldX, 3) == 0 && Math.floorMod(worldZ, 2) == 0) || n < 22) {
					alpha = 145;
				} else {
					alpha = near ? 65 : 0;
				}
			} else if ("minecraft:deep_dark".equals(biome)) {
				if (Math.floorMod(worldX + worldZ, 3) == 0 && n < 190) {
					alpha = 120;
				} else {
					alpha = n < 16 ? 170 : 0;
				}
			} else {
				boolean deep = cell.floorY() <= 0 || cell.blockId().contains("deepslate");
				if (deep) {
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
		}

		if (cell.distance() > 1 && alpha > 0) {
			int fade = Math.max(55, 100 - (cell.distance() - 1) * 5);
			alpha = alpha * fade / 100;
		}
		return alpha;
	}

	private static boolean isKnownSolid(Cell[][] grid, int gx, int gz) {
		if (gx < 0 || gz < 0 || gx >= 20 || gz >= 20) return false;
		Cell cell = grid[gz][gx];
		return !cell.unknown() && !cell.open();
	}

	private static int hash8(int x, int z) {
		int h = x * 374761393 + z * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		h = h ^ (h >>> 16);
		return h & 255;
	}

	private static final class SliceView {
		private final RegistryKey<World> dimension;
		private final @Nullable WorldSummary summary;
		private final CaveLayer layer;
		private final int playerY;
		private final Map<Long, ChunkSliceProfile> profiles = new HashMap<>();
		private final Set<Long> missingProfiles = new HashSet<>();
		private final Map<Long, BandChunkData> bandChunks = new HashMap<>();
		private final Set<Long> missingBandChunks = new HashSet<>();
		private final Map<Block, String> blockNames = new IdentityHashMap<>();
		private final Map<Biome, Identifier> biomeNames = new IdentityHashMap<>();

		private SliceView(RegistryKey<World> dimension, @Nullable WorldSummary summary, CaveLayer layer, int playerY) {
			this.dimension = dimension;
			this.summary = summary;
			this.layer = layer;
			this.playerY = playerY;
		}

		private Cell cellAt(int worldX, int worldZ) {
			int chunkX = worldX >> 4;
			int chunkZ = worldZ >> 4;
			int localX = worldX & 15;
			int localZ = worldZ & 15;
			if (!CavernsAtlas.isExplored(dimension, new ChunkPos(chunkX, chunkZ))) {
				return Cell.UNKNOWN;
			}

			if (layer.selector() instanceof CaveLayer.PlayerY || layer.selector() instanceof CaveLayer.AllDepths) {
				long key = ChunkPos.toLong(chunkX, chunkZ);
				ChunkSliceProfile profile;
				if (missingProfiles.contains(key)) {
					return Cell.UNKNOWN;
				}
				profile = profiles.get(key);
				if (profile == null) {
					profile = CaveSliceStore.getProfile(dimension, new ChunkPos(chunkX, chunkZ));
					if (profile == null) {
						missingProfiles.add(key);
						return Cell.UNKNOWN;
					}
					profiles.put(key, profile);
				}
				if (layer.selector() instanceof CaveLayer.PlayerY) {
					int range = Math.max(0, Math.min(24, CavernsConfig.INSTANCE.playerYRange));
					ChunkSliceProfile.SpanMatch match = profile.matchNear(localX, localZ, playerY, range);
					if (match == null) {
						return Cell.ROCK;
					}
					ChunkSliceProfile.Span span = match.span();
					return new Cell(
						false,
						true,
						profile.blocks()[span.block()],
						profile.biomes()[span.biome()],
						span.fluid(),
						span.floorY(),
						match.distance()
					);
				}
				ChunkSliceProfile.Span span = profile.largestSpan(localX, localZ);
				if (span == null) {
					return Cell.ROCK;
				}
				return new Cell(
					false,
					true,
					profile.blocks()[span.block()],
					profile.biomes()[span.biome()],
					span.fluid(),
					span.floorY(),
					0
				);
			}
			CaveLayer.Band band = (CaveLayer.Band) layer.selector();
			long key = ChunkPos.toLong(chunkX, chunkZ);
			if (missingBandChunks.contains(key)) {
				return Cell.ROCK;
			}
			BandChunkData data = bandChunks.get(key);
			if (data == null) {
				data = loadBandChunk(chunkX, chunkZ);
				if (data == null) {
					missingBandChunks.add(key);
					return Cell.ROCK;
				}
				bandChunks.put(key, data);
			}
			if (data.raw == null || !data.raw.exists().get(localX * 16 + localZ)) {
				return Cell.ROCK;
			}
			int i = localX * 16 + localZ;
			boolean deep = band.maxY() <= 0;
			int waterDepth = data.raw.waterDepths()[i];
			if (!deep && waterDepth > 0) {
				return Cell.ROCK;
			}
			int floorY = TOP_Y - data.raw.depths()[i];
			Block block = data.blockPalette.get(data.raw.blocks()[i]);
			Biome biome = data.biomePalette.get(data.raw.biomes()[i]);
			String blockId = block == null ? "minecraft:stone" : blockNames.computeIfAbsent(block, b -> Registries.BLOCK.getId(b).toString());
			Registry<Biome> biomeRegistry = data.biomeRegistry;
			Identifier biomeId = biome == null ? null : biomeNames.computeIfAbsent(biome, b -> biomeRegistry.getId(b));
			return new Cell(
				false,
				true,
				blockId,
				biomeId == null ? "" : biomeId.toString(),
				!deep ? ChunkSliceProfile.FLUID_NONE : (waterDepth > 0 ? ChunkSliceProfile.FLUID_WATER : ChunkSliceProfile.FLUID_NONE),
				floorY,
				0
			);
		}

		private @Nullable BandChunkData loadBandChunk(int chunkX, int chunkZ) {
			if (summary == null) return null;
			WorldTerrain terrain = summary.terrain();
			if (terrain == null) return null;
			CaveLayer.Band band = (CaveLayer.Band) layer.selector();
			ChunkPos pos = new ChunkPos(chunkX, chunkZ);
			ChunkSummary chunk = terrain.get(pos);
			if (chunk == null) return null;
			RegistryPalette<Biome>.ValueView biomePalette = terrain.getBiomePalette(pos);
			RegistryPalette<Block>.ValueView blockPalette = terrain.getBlockPalette(pos);
			Registry<Biome> biomeRegistry = biomePalette.registry();
			LayerSummary.Raw raw = chunk.toSingleLayer(band.minY(), band.maxY(), TOP_Y);
			return new BandChunkData(raw, biomePalette, blockPalette, biomeRegistry);
		}
	}

	private record BandChunkData(@Nullable LayerSummary.Raw raw, RegistryPalette<Biome>.ValueView biomePalette, RegistryPalette<Block>.ValueView blockPalette, Registry<Biome> biomeRegistry) {
	}

	public static void uploadDirty() {
		if (DIRTY.isEmpty()) return;
		for (Map.Entry<TextureKey, DirtyRect> entry : DIRTY.entrySet()) {
			RegionTexture region = TEXTURES.get(entry.getKey());
			DirtyRect rect = entry.getValue();
			if (region == null || rect.isEmpty()) continue;
			NativeImage image = region.texture().getImage();
			if (image == null) continue;
			region.texture().bindTexture();
			// Upload only the changed sub-rectangle: (level, offsetX, offsetY, sourceSkipX, sourceSkipY, width, height, blur, clamp, mipmap, close)
			image.upload(0, rect.minX(), rect.minY(), rect.minX(), rect.minY(), rect.width(), rect.height(), false, false, false, false);
		}
		DIRTY.clear();
	}

	public static void draw(AtlasScreen screen, DrawContext context) {
		CaveLayer layer = CavernsAtlas.currentLayer();
		if (layer == null || !CavernsAtlas.isEffective(screen.dim(), layer)) return;

		RegistryKey<World> dimension = screen.dim();
		if (layer.selector() instanceof CaveLayer.PlayerY) {
			drawPlayerY(screen, context, dimension, layer.id());
			return;
		}

		double pixelsPerBlock = screen.getPixelsPerBlock();
		double regionSize = REGION_PIXELS * pixelsPerBlock;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		try {
			for (Map.Entry<TextureKey, RegionTexture> entry : TEXTURES.entrySet()) {
				TextureKey key = entry.getKey();
				if (!key.dimension().equals(dimension) || !key.layerId().equals(layer.id())) continue;
				RegionTexture regionTexture = entry.getValue();

				RegionPos region = key.region();
				double left = screen.worldXToScreenX(region.blockX()) - screen.getGuiX();
				double top = screen.worldZToScreenY(region.blockZ()) - screen.getGuiY();
				if (left > screen.mapWidth() + 8 || top > screen.mapHeight() + 8 || left + regionSize < -8 || top + regionSize < -8) {
					continue;
				}

				MatrixStack matrices = context.getMatrices();
				matrices.push();
				matrices.translate(left, top, 0.0);
				matrices.scale((float) pixelsPerBlock, (float) pixelsPerBlock, 1.0F);
				context.drawTexture(regionTexture.id(), 0, 0, REGION_PIXELS, REGION_PIXELS, 0.0F, 0.0F, REGION_PIXELS, REGION_PIXELS, REGION_PIXELS, REGION_PIXELS);
				matrices.pop();
			}
		} finally {
			RenderSystem.disableBlend();
		}
	}

	private static void drawPlayerY(AtlasScreen screen, DrawContext context, RegistryKey<World> dimension, String layerId) {
		int shownY = CavernsAtlas.displayedPlayerY(dimension);
		if (shownY == Integer.MIN_VALUE) return;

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
		int alphaInt = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
		int argb = (alphaInt << 24) | 0x00FFFFFF;
		for (Map.Entry<TextureKey, RegionTexture> entry : TEXTURES.entrySet()) {
			TextureKey key = entry.getKey();
			if (!key.dimension().equals(dimension) || !key.layerId().equals(layerId) || key.playerY() != y) continue;

			RegionPos region = key.region();
			double left = screen.worldXToScreenX(region.blockX()) - screen.getGuiX();
			double top = screen.worldZToScreenY(region.blockZ()) - screen.getGuiY();
			if (left > screen.mapWidth() + 8 || top > screen.mapHeight() + 8 || left + regionSize < -8 || top + regionSize < -8) {
				continue;
			}

			MatrixStack matrices = context.getMatrices();
			matrices.push();
			matrices.translate(left, top, 0.0);
			matrices.scale((float) pixelsPerBlock, (float) pixelsPerBlock, 1.0F);
			DrawBatcher.drawSingle(matrices, null, entry.getValue().id(), REGION_PIXELS, REGION_PIXELS, AtlasRenderer.MAX_LIGHT,
				0, 0, 0.0F, REGION_PIXELS, REGION_PIXELS, 0, 0, REGION_PIXELS, REGION_PIXELS, argb, true);
			matrices.pop();
		}
	}

	/**
	 * Draws the active player-Y snapshot in world base pixels (1 px per block,
	 * +Z down) so a HUD can draw it under its own map transform. The caller is
	 * responsible for blending state and clipping.
	 */
	public static void drawPlayerYWorld(DrawContext context, RegistryKey<World> dimension) {
		drawPlayerYWorld(context, dimension, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
	}

	public static void drawPlayerYWorld(DrawContext context, RegistryKey<World> dimension,
										double minX, double minZ, double maxX, double maxZ) {
		int shownY = CavernsAtlas.displayedPlayerY(dimension);
		if (shownY == Integer.MIN_VALUE) return;

		float progress = CavernsAtlas.playerYTransitionProgress();
		int previousY = CavernsAtlas.previousPlayerY(dimension);
		String layerId = CaveLayers.PLAYER_Y.id();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		try {
			if (previousY != Integer.MIN_VALUE && progress < 1.0F) {
				drawPlayerYSnapshotWorld(context, dimension, layerId, previousY, 1.0F - progress, minX, minZ, maxX, maxZ);
				drawPlayerYSnapshotWorld(context, dimension, layerId, shownY, progress, minX, minZ, maxX, maxZ);
			} else {
				drawPlayerYSnapshotWorld(context, dimension, layerId, shownY, 1.0F, minX, minZ, maxX, maxZ);
			}
		} finally {
			RenderSystem.disableBlend();
		}
	}

	private static void drawPlayerYSnapshotWorld(DrawContext context, RegistryKey<World> dimension, String layerId, int y, float alpha,
												 double minX, double minZ, double maxX, double maxZ) {
		if (alpha <= 0.001F) return;
		int alphaInt = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
		int argb = (alphaInt << 24) | 0x00FFFFFF;
		MatrixStack matrices = context.getMatrices();
		for (Map.Entry<TextureKey, RegionTexture> entry : TEXTURES.entrySet()) {
			TextureKey key = entry.getKey();
			if (!key.dimension().equals(dimension) || !key.layerId().equals(layerId) || key.playerY() != y) continue;

			RegionPos region = key.region();
			double regionMinX = region.blockX();
			double regionMinZ = region.blockZ();
			if (regionMinX + REGION_PIXELS < minX || regionMinX > maxX
				|| regionMinZ + REGION_PIXELS < minZ || regionMinZ > maxZ) {
				continue;
			}
			matrices.push();
			matrices.translate(region.blockX(), region.blockZ(), 0.0);
			DrawBatcher.drawSingle(matrices, null, entry.getValue().id(), REGION_PIXELS, REGION_PIXELS, AtlasRenderer.MAX_LIGHT,
				0, 0, 0.0F, REGION_PIXELS, REGION_PIXELS, 0, 0, REGION_PIXELS, REGION_PIXELS, argb, true);
			matrices.pop();
		}
	}

	public static void invalidateLayer(String layerId) {
		ArrayList<Map.Entry<TextureKey, RegionTexture>> entries = new ArrayList<>(TEXTURES.entrySet());
		for (Map.Entry<TextureKey, RegionTexture> entry : entries) {
			if (!entry.getKey().layerId().equals(layerId)) continue;
			MinecraftClient.getInstance().getTextureManager().destroyTexture(entry.getValue().id());
			TEXTURES.remove(entry.getKey());
		}
		DIRTY.keySet().removeIf(key -> key.layerId().equals(layerId));
	}

	public static int playerYTextureCount() {
		int count = 0;
		for (TextureKey key : TEXTURES.keySet()) {
			if (key.layerId().equals(CaveLayers.PLAYER_Y.id())) count++;
		}
		return count;
	}

	public static void retainPlayerY(Map<RegistryKey<World>, Set<Integer>> keepByDimension) {
		ArrayList<Map.Entry<TextureKey, RegionTexture>> entries = new ArrayList<>(TEXTURES.entrySet());
		for (Map.Entry<TextureKey, RegionTexture> entry : entries) {
			TextureKey key = entry.getKey();
			if (!key.layerId().equals(CaveLayers.PLAYER_Y.id())) continue;
			Set<Integer> keep = keepByDimension.get(key.dimension());
			if (keep != null && keep.contains(key.playerY())) continue;
			MinecraftClient.getInstance().getTextureManager().destroyTexture(entry.getValue().id());
			TEXTURES.remove(key);
		}
		DIRTY.keySet().removeIf(key -> {
			if (!key.layerId().equals(CaveLayers.PLAYER_Y.id())) return false;
			Set<Integer> keep = keepByDimension.get(key.dimension());
			return keep == null || !keep.contains(key.playerY());
		});
	}

	public static void reset() {
		for (RegionTexture region : TEXTURES.values()) {
			MinecraftClient.getInstance().getTextureManager().destroyTexture(region.id());
		}
		TEXTURES.clear();
		DIRTY.clear();
	}

	private static RegionTexture regionTexture(TextureKey key) {
		return TEXTURES.computeIfAbsent(key, ignored -> {
			NativeImageBackedTexture texture = new NativeImageBackedTexture(REGION_PIXELS, REGION_PIXELS, true);
			Identifier id = MinecraftClient.getInstance().getTextureManager().registerDynamicTexture(TEXTURE_PREFIX, texture);
			texture.setFilter(false, false);
			return new RegionTexture(id, texture);
		});
	}
}
