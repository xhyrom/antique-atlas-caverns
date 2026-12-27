package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveCoverage;
import dev.xhyrom.caverns.core.CaveLayer;
import dev.xhyrom.caverns.core.CaveTilePolicy;
import folk.sisby.antique_atlas.FeatureTiles;
import folk.sisby.antique_atlas.TerrainTileProvider;
import folk.sisby.antique_atlas.TerrainTiling;
import folk.sisby.antique_atlas.TileElevation;
import folk.sisby.antique_atlas.TileTexture;
import folk.sisby.antique_atlas.reloader.BiomeTileProviders;
import folk.sisby.antique_atlas.util.ForgeTags;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.terrain.WorldTerrain;
import folk.sisby.surveyor.util.RegistryPalette;
import net.fabricmc.fabric.api.tag.convention.v1.ConventionalBiomeTags;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Adapts Antique Atlas 4's {@link TerrainTiling} vote logic to a lower Surveyor
 * floor layer. Adapted from Antique Atlas 4 (LGPL-3.0-or-later); differs by
 * skipping ravine votes, requiring 32 cave-floor columns, and routing ordinary
 * biomes to Caverns' generic cave tiles so surface biomes never leak underground.
 */
public final class CaveTiling {
	private static final int TOP_Y = 999;
	private static final int SEA_LEVEL = 63;
	private static final Identifier SOLID_ROCK_PROVIDER = Caverns.id("feature/solid_rock");
	private static final Identifier STONE_PROVIDER = Caverns.id("cave/stone");
	private static final Identifier DEEPSLATE_PROVIDER = Caverns.id("cave/deepslate");

	private CaveTiling() {
	}

	public static @Nullable LayerSummary.Raw resolveRaw(WorldSummary summary, ChunkPos pos, CaveLayer layer) {
		WorldTerrain terrain = summary.terrain();
		if (terrain == null) return null;
		ChunkSummary chunk = terrain.get(pos);
		if (chunk == null) return null;

		if (layer.selector() instanceof CaveLayer.BelowSurface) {
			LayerSummary.Raw top = chunk.toSingleLayer(null, null, TOP_Y);
			if (top == null) return null;
			return chunk.toSingleLayerBelow(null, top.depths(), TOP_Y);
		}
		if (layer.selector() instanceof CaveLayer.Band band) {
			return chunk.toSingleLayer(band.minY(), band.maxY(), TOP_Y);
		}
		return null;
	}

	public static @Nullable CaveTileResult build(WorldSummary summary, ChunkPos pos, CaveLayer layer) {
		WorldTerrain terrain = summary.terrain();
		if (terrain == null) return null;
		ChunkSummary chunk = terrain.get(pos);
		if (chunk == null) return null;

		LayerSummary.Raw raw = resolveRaw(summary, pos, layer);
		if (raw == null) return CaveTileResult.noCave();

		RegistryPalette<Biome>.ValueView biomePalette = terrain.getBiomePalette(pos);
		RegistryPalette<Block>.ValueView blockPalette = terrain.getBlockPalette(pos);
		Registry<Biome> biomeRegistry = biomePalette.registry();

		int caveColumns = raw.exists().cardinality();
		if (!CaveCoverage.qualifies(caveColumns)) {
			return CaveTileResult.noCave();
		}

		Map<VoteKey, Integer> votes = new LinkedHashMap<>();
		for (int i = 0; i < CaveCoverage.COLUMN_COUNT; i++) {
			if (!raw.exists().get(i)) continue;

			int floorY = TOP_Y - raw.depths()[i];
			int height = floorY + raw.waterDepths()[i];
			Block block = blockPalette.get(raw.blocks()[i]);
			Biome biome = biomePalette.get(raw.biomes()[i]);

			if (raw.waterDepths()[i] > 0) {
				Identifier providerId = TerrainTiling.isSwamp(biomeRegistry, biome) ? FeatureTiles.SWAMP_WATER : FeatureTiles.WATER;
				votes.merge(new VoteKey(providerId, null), TerrainTiling.WATER_PRIORITY, Integer::sum);
			} else if (block == Blocks.ICE) {
				votes.merge(new VoteKey(FeatureTiles.ICE, null), TerrainTiling.ICE_PRIORITY, Integer::sum);
			} else if (block == Blocks.LAVA) {
				votes.merge(new VoteKey(FeatureTiles.TILE_LAVA, null), TerrainTiling.LAVA_PRIORITY, Integer::sum);
			} else {
				TileElevation elevation = TileElevation.fromBlocksAboveSea(height - SEA_LEVEL);
				Identifier biomeId = biomeRegistry.getId(biome);
				boolean explicitCaveBiome = isExplicitCaveBiome(biomeRegistry, biome, biomeId);
				Identifier providerId = switch (CaveTilePolicy.providerFor(explicitCaveBiome, floorY)) {
					case EXPLICIT_CAVE_BIOME -> biomeId;
					case GENERIC_STONE -> STONE_PROVIDER;
					case GENERIC_DEEPSLATE -> DEEPSLATE_PROVIDER;
				};
				int weight = explicitCaveBiome ? TerrainTiling.priorityForBiome(biomeRegistry, biome) : 1;
				votes.merge(new VoteKey(providerId, elevation), weight, Integer::sum);
			}
		}

		VoteKey winner = null;
		int bestWeight = 0;
		for (Map.Entry<VoteKey, Integer> entry : votes.entrySet()) {
			if (entry.getValue() > bestWeight) {
				bestWeight = entry.getValue();
				winner = entry.getKey();
			}
		}
		if (winner == null) {
			return CaveTileResult.noCave();
		}

		BiomeTileProviders providers = BiomeTileProviders.getInstance();
		TerrainTileProvider provider = providers.getTileProvider(winner.providerId());
		return CaveTileResult.tile(provider.getTexture(pos, winner.elevation()));
	}

	public static TileTexture solidRockTile(ChunkPos pos) {
		return BiomeTileProviders.getInstance().getTileProvider(SOLID_ROCK_PROVIDER).getTexture(pos, null);
	}

	private static boolean isExplicitCaveBiome(Registry<Biome> registry, Biome biome, @Nullable Identifier biomeId) {
		if (biomeId == null || biomeId.equals(BiomeKeys.DEEP_DARK.getValue())) return false;
		if (biomeId.equals(BiomeKeys.DRIPSTONE_CAVES.getValue()) || biomeId.equals(BiomeKeys.LUSH_CAVES.getValue())) {
			return true;
		}
		RegistryEntry<Biome> entry = registry.getEntry(biome);
		boolean tagged = entry.isIn(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags.IS_CAVE)
			|| entry.isIn(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags.IS_UNDERGROUND)
			|| entry.isIn(ConventionalBiomeTags.CAVES)
			|| entry.isIn(ConventionalBiomeTags.UNDERGROUND)
			|| entry.isIn(ForgeTags.Biomes.IS_CAVE)
			|| entry.isIn(ForgeTags.Biomes.IS_UNDERGROUND);
		if (!tagged) return false;
		Identifier resolved = BiomeTileProviders.getInstance().getTileProvider(biomeId).id();
		return resolved.equals(BiomeKeys.DRIPSTONE_CAVES.getValue()) || resolved.equals(BiomeKeys.LUSH_CAVES.getValue());
	}

	private record VoteKey(Identifier providerId, @Nullable TileElevation elevation) {
	}
}
