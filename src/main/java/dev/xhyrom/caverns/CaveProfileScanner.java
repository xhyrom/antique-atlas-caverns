package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveScanPolicy;
import dev.xhyrom.caverns.core.ChunkSliceProfile;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CaveProfileScanner {
	private static final int BUDGET_CLOSED = 2;
	private static final int BUDGET_OPEN = 4;
	private static final Deque<ScanKey> HIGH = new ArrayDeque<>();
	private static final Deque<ScanKey> NORMAL = new ArrayDeque<>();
	private static final Map<ScanKey, Boolean> PENDING = new HashMap<>();
	private static RegistryKey<World> lastDimension;
	private static boolean lastAtlasOpen;

	private CaveProfileScanner() {
	}

	private record ScanKey(RegistryKey<World> dimension, ChunkPos pos) {
	}

	private record Polled(ScanKey key, boolean force) {
	}

	public static void init() {
		ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
			if (CaveScanPolicy.shouldScan(CavernsConfig.INSTANCE.isSupported(world.getRegistryKey()))) {
				enqueue(world.getRegistryKey(), chunk.getPos(), false);
			}
		});
	}

	public static void reset() {
		HIGH.clear();
		NORMAL.clear();
		PENDING.clear();
		lastDimension = null;
		lastAtlasOpen = false;
	}

	public static void queuePlayerArea(ClientWorld world, ChunkPos center, int radius, boolean force) {
		RegistryKey<World> dimension = world.getRegistryKey();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				enqueue(dimension, new ChunkPos(center.x + dx, center.z + dz), force);
			}
		}
	}

	private static void enqueue(RegistryKey<World> dimension, ChunkPos pos, boolean force) {
		ScanKey key = new ScanKey(dimension, pos);
		Boolean previous = PENDING.get(key);
		if (previous == null) {
			PENDING.put(key, force);
			(force ? HIGH : NORMAL).add(key);
		} else if (force && !previous) {
			PENDING.put(key, true);
		}
	}

	private static Polled poll(RegistryKey<World> dimension) {
		while (true) {
			ScanKey key;
			if (!HIGH.isEmpty()) {
				key = HIGH.poll();
			} else if (!NORMAL.isEmpty()) {
				key = NORMAL.poll();
			} else {
				return null;
			}
			Boolean force = PENDING.remove(key);
			if (force == null || !key.dimension().equals(dimension)) continue;
			return new Polled(key, force);
		}
	}

	public static void tick(MinecraftClient client) {
		ClientWorld world = client.world;
		if (world == null || client.player == null) return;

		RegistryKey<World> dimension = world.getRegistryKey();
		boolean supported = CaveScanPolicy.shouldScan(CavernsConfig.INSTANCE.isSupported(dimension));
		if (!dimension.equals(lastDimension)) {
			// Keep already-queued CHUNK_LOAD work on first world join; only clear
			// stale entries when actually changing dimension.
			if (lastDimension != null) {
				HIGH.clear();
				NORMAL.clear();
				PENDING.clear();
			}
			lastDimension = dimension;
			lastAtlasOpen = false;
			if (supported) {
				queuePlayerArea(world, client.player.getChunkPos(), 2, false);
			}
		}
		if (!supported) {
			CaveSliceStore.tickFlush();
			return;
		}

		boolean atlasOpen = client.currentScreen instanceof AtlasScreen;
		if (atlasOpen && !lastAtlasOpen) {
			queuePlayerArea(world, client.player.getChunkPos(), 2, false);
		}
		lastAtlasOpen = atlasOpen;

		int budget = atlasOpen ? BUDGET_OPEN : BUDGET_CLOSED;
		for (int i = 0; i < budget; i++) {
			Polled polled = poll(dimension);
			if (polled == null) break;
			ChunkPos pos = polled.key().pos();
			boolean regionReady = CaveSliceStore.isRegionReady(dimension, pos);
			boolean profilePresent = regionReady && CaveSliceStore.getProfile(dimension, pos) != null;
			CaveScanPolicy.ScanDecision decision = CaveScanPolicy.decide(polled.force(), regionReady, profilePresent);
			if (decision == CaveScanPolicy.ScanDecision.RETRY_LATER) {
				requeue(polled.key(), polled.force());
				continue;
			}
			if (decision == CaveScanPolicy.ScanDecision.SKIP_CACHED) continue;
			WorldChunk chunk = world.getChunkManager().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
			if (chunk == null) continue;
			ChunkSliceProfile profile = scanChunk(world, chunk);
			CaveSliceStore.putProfile(dimension, pos, profile);
			CavernsAtlas.onProfileScanned(dimension, pos);
		}

		CaveSliceStore.tickFlush();
	}

	private static void requeue(ScanKey key, boolean force) {
		if (PENDING.putIfAbsent(key, force) == null) {
			(force ? HIGH : NORMAL).add(key);
		}
	}

	private static ChunkSliceProfile scanChunk(ClientWorld world, WorldChunk chunk) {
		int bottomY = world.getBottomY();
		int topY = world.getTopY();
		ChunkSection[] sections = chunk.getSectionArray();
		int startX = chunk.getPos().getStartX();
		int startZ = chunk.getPos().getStartZ();
		boolean hasSurfaceHeightmap = chunk.hasHeightmap(Heightmap.Type.WORLD_SURFACE);

		Map<String, Short> blockIds = new LinkedHashMap<>();
		List<String> blocks = new ArrayList<>();
		Map<String, Short> biomeIds = new LinkedHashMap<>();
		List<String> biomes = new ArrayList<>();

		@SuppressWarnings("unchecked")
		List<ChunkSliceProfile.Span>[] columns = new List[256];
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int surface = hasSurfaceHeightmap ? chunk.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x, z) : topY;
				int limitY = CaveScanPolicy.columnLimitY(hasSurfaceHeightmap, surface, topY);
				List<ChunkSliceProfile.Span> spans = new ArrayList<>();
				int y = bottomY;
				while (y < limitY) {
					while (y < limitY && stateAt(sections, bottomY, x, y, z).blocksMovement()) {
						y++;
					}
					if (y >= limitY) break;
					int openBottom = y;
					byte fluid = ChunkSliceProfile.FLUID_NONE;
					while (y < limitY) {
						BlockState state = stateAt(sections, bottomY, x, y, z);
						if (state.blocksMovement()) break;
						FluidState fluidState = state.getFluidState();
						if (!fluidState.isEmpty()) {
							if (fluidState.isIn(FluidTags.LAVA)) {
								fluid = ChunkSliceProfile.FLUID_LAVA;
							} else if (fluid == ChunkSliceProfile.FLUID_NONE && fluidState.isIn(FluidTags.WATER)) {
								fluid = ChunkSliceProfile.FLUID_WATER;
							}
						}
						y++;
					}
					if (y >= limitY) break;
					int ceilingY = y;
					int floorY = openBottom - 1;
					if (floorY >= bottomY) {
						BlockState floorState = stateAt(sections, bottomY, x, floorY, z);
						int openHeight = ceilingY - floorY - 1;
						if (floorState.blocksMovement() && openHeight >= 2 && CaveScanPolicy.qualifiesCeiling(hasSurfaceHeightmap, ceilingY, surface)) {
							RegistryEntry<Biome> biome = world.getBiome(new BlockPos(startX + x, floorY + 1, startZ + z));
							String biomeId = biome.getKey().map(key -> key.getValue().toString()).orElse("minecraft:plains");
							String blockId = Registries.BLOCK.getId(floorState.getBlock()).toString();
							spans.add(new ChunkSliceProfile.Span(
								(short) floorY,
								(short) ceilingY,
								blockIndex(blockIds, blocks, blockId),
								biomeIndex(biomeIds, biomes, biomeId),
								fluid
							));
						}
					}
				}
				columns[x * 16 + z] = spans.isEmpty() ? List.of() : Collections.unmodifiableList(spans);
			}
		}

		return new ChunkSliceProfile(blocks.toArray(String[]::new), biomes.toArray(String[]::new), columns);
	}

	private static BlockState stateAt(ChunkSection[] sections, int bottomY, int x, int y, int z) {
		int sectionIndex = (y - bottomY) >> 4;
		if (sectionIndex < 0 || sectionIndex >= sections.length) return net.minecraft.block.Blocks.AIR.getDefaultState();
		ChunkSection section = sections[sectionIndex];
		if (section == null || section.isEmpty()) return net.minecraft.block.Blocks.AIR.getDefaultState();
		return section.getBlockState(x & 15, (y - bottomY) & 15, z & 15);
	}

	private static short blockIndex(Map<String, Short> ids, List<String> palette, String id) {
		Short existing = ids.get(id);
		if (existing != null) return existing;
		short index = (short) palette.size();
		palette.add(id);
		ids.put(id, index);
		return index;
	}

	private static short biomeIndex(Map<String, Short> ids, List<String> palette, String id) {
		Short existing = ids.get(id);
		if (existing != null) return existing;
		short index = (short) palette.size();
		palette.add(id);
		ids.put(id, index);
		return index;
	}
}
