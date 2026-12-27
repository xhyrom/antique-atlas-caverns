package dev.xhyrom.caverns;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.xhyrom.caverns.core.CaveLayer;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.terrain.WorldTerrain;
import folk.sisby.surveyor.util.RegionPos;
import folk.sisby.surveyor.util.RegistryPalette;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Bakes Surveyor's per-column cave floor layers into dark 512x512 region
 * textures (one pixel per block) and draws them over the AA map.
 */
public final class CaveMapRenderer {
	private static final String TEXTURE_PREFIX = "caverns/cave_map";
	private static final int REGION_PIXELS = RegionPos.BLOCK_SIZE;
	private static final int TOP_Y = 999;

	private static final Map<TextureKey, RegionTexture> TEXTURES = new HashMap<>();
	private static final Set<TextureKey> DIRTY = new LinkedHashSet<>();

	private CaveMapRenderer() {
	}

	private record TextureKey(RegistryKey<World> dimension, String layerId, RegionPos region) {
	}

	private record RegionTexture(Identifier id, NativeImageBackedTexture texture) {
	}

	public static boolean bakeChunk(WorldSummary summary, CaveLayer layer, ChunkPos pos) {
		if (!(layer.selector() instanceof CaveLayer.Band band)) return false;

		WorldTerrain terrain = summary.terrain();
		if (terrain == null) return false;
		ChunkSummary chunk = terrain.get(pos);
		if (chunk == null) return false;

		RegionPos regionPos = RegionPos.of(pos);
		TextureKey key = new TextureKey(summary.dimension(), layer.id(), regionPos);
		RegionTexture region = regionTexture(key);
		NativeImageBackedTexture texture = region.texture();
		if (texture.getImage() == null) return false;

		LayerSummary.Raw raw = chunk.toSingleLayer(band.minY(), band.maxY(), TOP_Y);
		RegistryPalette<Biome>.ValueView biomePalette = terrain.getBiomePalette(pos);
		RegistryPalette<Block>.ValueView blockPalette = terrain.getBlockPalette(pos);
		Registry<Biome> biomeRegistry = biomePalette.registry();

		int baseX = (pos.x - regionPos.chunkX()) * 16;
		int baseZ = (pos.z - regionPos.chunkZ()) * 16;
		int startX = pos.getStartX();
		int startZ = pos.getStartZ();
		boolean deep = band.maxY() <= 0;

		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int i = x * 16 + z;
				int worldX = startX + x;
				int worldZ = startZ + z;
				int noise = noise(worldX, worldZ);
				int r;
				int g;
				int b;

				boolean rock = raw == null || !raw.exists().get(i);
				// In the shallow band, water on a column is the surface ocean/lake
				// above the sea floor, not cave space, so draw it as rock.
				if (!rock && !deep && raw.waterDepths()[i] > 0) {
					rock = true;
				}

				if (rock) {
					int shade = noise / 2;
					if (deep) {
						r = clamp(16 + shade);
						g = clamp(18 + shade);
						b = clamp(22 + shade);
					} else {
						r = clamp(22 + shade);
						g = clamp(20 + shade);
						b = clamp(18 + shade);
					}
				} else {
					int floorY = TOP_Y - raw.depths()[i];
					int light = raw.lightLevels()[i];
					int lift = Math.max(0, light - 7) * 2;
					Block block = blockPalette.get(raw.blocks()[i]);
					Biome biome = biomePalette.get(raw.biomes()[i]);
					Identifier biomeId = biome == null ? null : biomeRegistry.getId(biome);

					if (raw.waterDepths()[i] > 0) {
						int depth = Math.min(8, raw.waterDepths()[i]);
						int waterLift = raw.waterLights()[i] >= 8 ? 10 : 0;
						int baseR = deep ? 46 : 58;
						int baseG = deep ? 88 : 104;
						int baseB = deep ? 128 : 140;
						r = clamp(baseR - depth * 2 + noise + waterLift);
						g = clamp(baseG - depth * 2 + noise + waterLift);
						b = clamp(baseB - depth * 2 + noise + waterLift);
					} else if (block == Blocks.LAVA) {
						r = clamp(224 + noise * 2);
						g = clamp(116 + noise);
						b = clamp(52 + noise);
					} else if (block == Blocks.ICE) {
						r = clamp(150 + noise + lift);
						g = clamp(190 + noise + lift);
						b = clamp(210 + noise + lift);
					} else if (BiomeKeys.LUSH_CAVES.getValue().equals(biomeId)) {
						r = clamp(92 + noise + lift);
						g = clamp(150 + noise + lift);
						b = clamp(98 + noise + lift);
					} else if (BiomeKeys.DRIPSTONE_CAVES.getValue().equals(biomeId)) {
						r = clamp(176 + noise + lift);
						g = clamp(138 + noise + lift);
						b = clamp(100 + noise + lift);
					} else if (BiomeKeys.DEEP_DARK.getValue().equals(biomeId)) {
						r = clamp(48 + noise + lift);
						g = clamp(92 + noise + lift);
						b = clamp(94 + noise + lift);
					} else if (deep) {
						float t = clamp01((floorY + 63) / 63.0F);
						r = clamp(lerp(75, 135, t) + noise + lift);
						g = clamp(lerp(93, 157, t) + noise + lift);
						b = clamp(lerp(115, 181, t) + noise + lift);
					} else {
						float t = clamp01((floorY - 1) / 60.0F);
						r = clamp(lerp(143, 201, t) + noise + lift);
						g = clamp(lerp(115, 170, t) + noise + lift);
						b = clamp(lerp(86, 126, t) + noise + lift);
					}
				}

				texture.getImage().setColor(baseX + x, baseZ + z, abgr(r, g, b));
			}
		}

		DIRTY.add(key);
		return true;
	}

	public static void uploadDirty() {
		if (DIRTY.isEmpty()) return;
		for (TextureKey key : DIRTY) {
			RegionTexture region = TEXTURES.get(key);
			if (region != null) {
				region.texture().upload();
			}
		}
		DIRTY.clear();
	}

	public static void draw(AtlasScreen screen, DrawContext context) {
		CaveLayer layer = CavernsAtlas.currentLayer();
		if (layer == null || !CavernsAtlas.isSupported(screen.dim())) return;

		RegistryKey<World> dimension = screen.dim();
		double pixelsPerBlock = screen.getPixelsPerBlock();
		double regionSize = REGION_PIXELS * pixelsPerBlock;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		try {
			for (Map.Entry<TextureKey, RegionTexture> entry : TEXTURES.entrySet()) {
				TextureKey key = entry.getKey();
				if (!key.dimension().equals(dimension) || !key.layerId().equals(layer.id())) continue;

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
				context.drawTexture(entry.getValue().id(), 0, 0, REGION_PIXELS, REGION_PIXELS, 0.0F, 0.0F, REGION_PIXELS, REGION_PIXELS, REGION_PIXELS, REGION_PIXELS);
				matrices.pop();
			}
		} finally {
			RenderSystem.disableBlend();
		}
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

	private static int noise(int worldX, int worldZ) {
		int hash = worldX * 374761393 + worldZ * 668265263;
		hash = (hash ^ (hash >>> 13)) * 1274126177;
		return ((hash ^ (hash >>> 16)) & 7) - 3;
	}

	private static float clamp01(float value) {
		return Math.max(0.0F, Math.min(1.0F, value));
	}

	private static int lerp(int from, int to, float t) {
		return Math.round(from + (to - from) * t);
	}

	private static int clamp(int value) {
		return Math.max(0, Math.min(255, value));
	}

	private static int abgr(int r, int g, int b) {
		return 0xFF000000 | (b << 16) | (g << 8) | r;
	}
}
