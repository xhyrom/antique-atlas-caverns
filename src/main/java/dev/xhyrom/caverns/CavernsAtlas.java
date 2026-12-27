package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.AtlasMode;
import dev.xhyrom.caverns.core.AtlasModeCycle;
import dev.xhyrom.caverns.core.CaveLayers;
import dev.xhyrom.caverns.core.CaveTickPolicy;
import folk.sisby.antique_atlas.AntiqueAtlas;
import folk.sisby.antique_atlas.AntiqueAtlasConfig;
import folk.sisby.antique_atlas.TileTexture;
import folk.sisby.antique_atlas.WorldAtlasData;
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
	private static final AtlasModeCycle CYCLE = new AtlasModeCycle(CaveLayers.phaseOne());

	private CavernsAtlas() {
	}

	public static boolean isCaveViewActive() {
		return !CYCLE.current().isSurface();
	}

	public static AtlasMode currentMode() {
		return CYCLE.current();
	}

	public static boolean isSupported(@Nullable RegistryKey<World> dimension) {
		return CavernsConfig.INSTANCE.isSupported(dimension);
	}

	private static CaveAtlasData data(WorldAtlasData atlasData) {
		return DATA.computeIfAbsent(atlasData, ignored -> new CaveAtlasData());
	}

	public static void onTerrainUpdated(WorldAtlasData atlasData, WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		CaveAtlasData data = data(atlasData);
		data.onTerrainUpdated(summary, chunks);
		if (isCaveViewActive() && isSupported(summary.dimension()) && !data.isInitialized()) {
			data.ensureInitialized(summary);
		}
	}

	public static boolean shouldOverride(WorldAtlasData atlasData) {
		CaveAtlasData data = DATA.get(atlasData);
		return data != null && isCaveViewActive() && isSupported(data.dimension());
	}

	public static @Nullable TileTexture visibleTile(WorldAtlasData atlasData, ChunkPos pos) {
		CaveAtlasData data = DATA.get(atlasData);
		CaveTileResult result = data == null ? null : data.get(pos);
		if (result == null) {
			return emptyTile();
		}
		return result.noCaveTile() ? CaveTiling.solidRockTile(pos) : result.tile();
	}

	public static boolean isCaveLoading(WorldAtlasData atlasData) {
		if (!shouldOverride(atlasData)) return false;
		CaveAtlasData data = DATA.get(atlasData);
		return data != null && data.isLoading();
	}

	public static boolean toggle(@Nullable RegistryKey<World> dimension) {
		if (!isSupported(dimension)) return false;
		CYCLE.next();
		if (!CYCLE.current().isSurface()) {
			WorldAtlasData atlasData = WorldAtlasData.getOrCreate(dimension);
			CaveAtlasData data = data(atlasData);
			data.touchDimension(dimension);
			WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
			if (summary != null && summary.terrain() != null) {
				data.ensureInitialized(summary);
			}
		}
		return true;
	}

	public static void tick(MinecraftClient client) {
		if (client.player == null) return;
		ClientPlayNetworkHandler handler = client.getNetworkHandler();
		if (handler == null) return;
		for (WorldSummary summary : SurveyorClient.getSummaries(handler).values()) {
			if (summary == null) continue;
			CaveAtlasData data = data(WorldAtlasData.getOrCreate(summary.dimension()));
			data.touchDimension(summary.dimension());
			CaveTickPolicy.Action action = CaveTickPolicy.plan(
				isCaveViewActive(),
				isSupported(summary.dimension()),
				summary.terrain() != null,
				data.isInitialized()
			);
			if (action == CaveTickPolicy.Action.SKIP) continue;
			if (action == CaveTickPolicy.Action.INITIALIZE_AND_TICK) {
				data.ensureInitialized(summary);
			}
			data.tick(summary, CavernsConfig.INSTANCE.caveChunkTickLimit);
		}
	}

	public static void reset() {
		CYCLE.reset();
		DATA.clear();
	}

	private static @Nullable TileTexture emptyTile() {
		if (AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS) {
			return TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds"));
		}
		return null;
	}
}
