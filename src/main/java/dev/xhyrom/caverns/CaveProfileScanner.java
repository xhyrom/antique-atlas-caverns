package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveDemandViewport;
import dev.xhyrom.caverns.core.CaveRegionStore;
import dev.xhyrom.caverns.core.CaveScanPolicy;
import dev.xhyrom.caverns.core.ChunkSliceProfile;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.FluidTags;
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
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public final class CaveProfileScanner {
	private static final long SCAN_BUDGET_NANOS = 1_500_000L;
	private static final int MAX_SCANS_PER_TICK = 16;
	private static final int DEMAND_REBUILD_INTERVAL_TICKS = 5;
	private static final int MAX_DEMAND_CHUNKS_PER_REBUILD = 16_384;
	private static final long DEMAND_TTL_NANOS = 1_000_000_000L;

	private static final Deque<Long> URGENT = new ArrayDeque<>();
	private static final Deque<Long> NORMAL = new ArrayDeque<>();
	private static final LongOpenHashSet PENDING = new LongOpenHashSet();
	private static final LongOpenHashSet FORCED = new LongOpenHashSet();
	private static final LongOpenHashSet KNOWN = new LongOpenHashSet();
	private static final LongOpenHashSet MISSING_CHUNKS = new LongOpenHashSet();
	private static final LongOpenHashSet WAITING_POS = new LongOpenHashSet();
	private static final LongOpenHashSet WAITING_FORCED = new LongOpenHashSet();
	private static final Map<Long, LongOpenHashSet> WAITING_BY_REGION = new HashMap<>();
	private static final Map<RegistryKey<World>, Demand> DEMANDS = new HashMap<>();
	private static final Map<Block, String> BLOCK_NAMES = new IdentityHashMap<>();
	private static final Map<Biome, String> BIOME_NAMES = new IdentityHashMap<>();

	private static RegistryKey<World> activeDimension;
	private static ClientWorld activeWorld;
	private static int tickCounter;
	private static boolean demandDirty = true;
	private static int lastExploredVersion = -1;

	private CaveProfileScanner() {
	}

	private static final class Demand {
		ClientWorld world;
		CaveDemandViewport viewport;
		long expiresAtNanos;

		Demand(ClientWorld world, CaveDemandViewport viewport) {
			this.world = world;
			this.viewport = viewport;
		}
	}

	public static void init() {
		ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
			if (!CaveScanPolicy.shouldScan(CavernsConfig.INSTANCE.isSupported(world.getRegistryKey()))) return;
			RegistryKey<World> dimension = world.getRegistryKey();
			if (activeDimension == null || activeWorld != world || !activeDimension.equals(dimension)) return;
			long packed = chunk.getPos().toLong();
			KNOWN.remove(packed);
			Demand demand = DEMANDS.get(dimension);
			if (demand != null && demand.world == world && System.nanoTime() < demand.expiresAtNanos && demand.viewport.contains(packed)) {
				enqueue(packed, false);
			}
		});
	}

	public static void reset() {
		clearWorkState();
		DEMANDS.clear();
		activeDimension = null;
		activeWorld = null;
		tickCounter = 0;
		demandDirty = true;
		lastExploredVersion = -1;
	}

	public static void requestArea(RegistryKey<World> dimension, ClientWorld world, ChunkPos center, int radius) {
		if (world == null || dimension == null || !dimension.equals(world.getRegistryKey())) return;
		long now = System.nanoTime();
		Demand demand = DEMANDS.get(dimension);
		CaveDemandViewport next = new CaveDemandViewport(center, radius);
		if (demand == null) {
			demand = new Demand(world, next);
			DEMANDS.put(dimension, demand);
			demandDirty = true;
		} else if (demand.world != world || !demand.viewport.sameAs(center, radius)) {
			demand.world = world;
			demand.viewport = next;
			demandDirty = true;
		}
		demand.expiresAtNanos = now + DEMAND_TTL_NANOS;
	}

	public static void queuePlayerArea(ClientWorld world, ChunkPos center, int radius, boolean force) {
		if (world == null) return;
		ensureDimension(world);
		RegistryKey<World> dimension = world.getRegistryKey();
		if (!CavernsConfig.INSTANCE.isSupported(dimension)) return;
		int r = Math.max(0, radius);
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				long packed = ChunkPos.toLong(center.x + dx, center.z + dz);
				if (!CavernsAtlas.isExplored(dimension, packed)) continue;
				enqueue(packed, force);
			}
		}
	}

	private static void ensureDimension(ClientWorld world) {
		RegistryKey<World> dimension = world.getRegistryKey();
		if (activeWorld == world && dimension.equals(activeDimension)) return;
		boolean changed = activeWorld != null && (activeWorld != world || !dimension.equals(activeDimension));
		activeWorld = world;
		activeDimension = dimension;
		if (changed) {
			clearWorkState();
			DEMANDS.clear();
		}
		demandDirty = true;
		lastExploredVersion = -1;
	}

	private static void clearWorkState() {
		URGENT.clear();
		NORMAL.clear();
		PENDING.clear();
		FORCED.clear();
		KNOWN.clear();
		MISSING_CHUNKS.clear();
		WAITING_POS.clear();
		WAITING_FORCED.clear();
		WAITING_BY_REGION.clear();
	}

	private static void enqueue(long packed, boolean force) {
		if (KNOWN.contains(packed)) return;
		if (PENDING.add(packed)) {
			if (force) {
				FORCED.add(packed);
				URGENT.add(packed);
			} else {
				NORMAL.add(packed);
			}
		} else if (force && FORCED.add(packed)) {
			URGENT.add(packed);
		}
	}

	private static long poll() {
		while (!URGENT.isEmpty()) {
			long packed = URGENT.poll();
			if (!PENDING.remove(packed)) continue;
			return packed;
		}
		while (!NORMAL.isEmpty()) {
			long packed = NORMAL.poll();
			if (!PENDING.remove(packed)) continue;
			if (FORCED.contains(packed)) continue;
			return packed;
		}
		return Long.MIN_VALUE;
	}

	public static void tick(MinecraftClient client) {
		ClientWorld world = client.world;
		if (world == null || client.player == null) return;

		ensureDimension(world);
		RegistryKey<World> dimension = world.getRegistryKey();
		boolean supported = CaveScanPolicy.shouldScan(CavernsConfig.INSTANCE.isSupported(dimension));
		if (!supported) {
			CaveSliceStore.tickFlush();
			return;
		}

		long now = System.nanoTime();
		tickCounter++;
		Demand demand = DEMANDS.get(dimension);
		if (demand != null && (demand.world != world || now >= demand.expiresAtNanos)) {
			DEMANDS.remove(dimension);
			demand = null;
			demandDirty = true;
		}
		if (demand != null) {
			int exploredVersion = CavernsAtlas.exploredVersion(dimension);
			if (exploredVersion != lastExploredVersion) {
				demandDirty = true;
				lastExploredVersion = exploredVersion;
			}
			if (demandDirty || tickCounter % DEMAND_REBUILD_INTERVAL_TICKS == 0) {
				rebuildDemand(dimension, demand);
				demandDirty = false;
			}
			advanceWaitingRegions(dimension);
		}

		long budgetStart = System.nanoTime();
		int attempts = 0;
		while (attempts < MAX_SCANS_PER_TICK) {
			long packed = poll();
			if (packed == Long.MIN_VALUE) break;
			processChunk(dimension, world, packed);
			attempts++;
			if (attempts > 0 && System.nanoTime() - budgetStart >= SCAN_BUDGET_NANOS) break;
		}

		CaveSliceStore.tickFlush();
	}

	private static void rebuildDemand(RegistryKey<World> dimension, Demand demand) {
		CaveDemandViewport viewport = demand.viewport;
		int minX = viewport.centerX() - viewport.radius();
		int maxX = viewport.centerX() + viewport.radius();
		int minZ = viewport.centerZ() - viewport.radius();
		int maxZ = viewport.centerZ() + viewport.radius();
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				long packed = ChunkPos.toLong(x, z);
				if (!CavernsAtlas.isExplored(dimension, packed)) continue;
				if (KNOWN.contains(packed) || MISSING_CHUNKS.contains(packed) || PENDING.contains(packed) || WAITING_POS.contains(packed)) continue;
				CaveRegionStore.ProfileState state = CaveSliceStore.profileState(dimension, new ChunkPos(packed));
				if (state == CaveRegionStore.ProfileState.READY_PROFILE) {
					KNOWN.add(packed);
				} else if (state == CaveRegionStore.ProfileState.READY_EMPTY) {
					enqueue(packed, false);
				} else {
					addWaiting(packed, false);
				}
			}
		}
	}

	private static boolean processChunk(RegistryKey<World> dimension, ClientWorld world, long packed) {
		if (KNOWN.contains(packed)) {
			FORCED.remove(packed);
			return false;
		}
		ChunkPos pos = new ChunkPos(packed);
		CaveRegionStore.ProfileState state = CaveSliceStore.profileState(dimension, pos);
		if (state == CaveRegionStore.ProfileState.READY_PROFILE) {
			KNOWN.add(packed);
			FORCED.remove(packed);
			return false;
		}
		if (state == CaveRegionStore.ProfileState.REGION_LOADING && !CaveSliceStore.isRegionLoadFailed(dimension, pos)) {
			addWaiting(packed, FORCED.remove(packed));
			return false;
		}
		WorldChunk chunk = world.getChunkManager().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
		FORCED.remove(packed);
		if (chunk == null) {
			MISSING_CHUNKS.add(packed);
			return false;
		}
		ChunkSliceProfile profile = scanChunk(world, chunk);
		CaveSliceStore.putProfile(dimension, pos, profile);
		KNOWN.add(packed);
		CavernsAtlas.onProfileScanned(dimension, pos);
		return true;
	}

	private static void addWaiting(long packed, boolean forced) {
		WAITING_POS.add(packed);
		if (forced) WAITING_FORCED.add(packed);
		int chunkX = ChunkPos.getPackedX(packed);
		int chunkZ = ChunkPos.getPackedZ(packed);
		long regionKey = ChunkPos.toLong(Math.floorDiv(chunkX, 32), Math.floorDiv(chunkZ, 32));
		WAITING_BY_REGION.computeIfAbsent(regionKey, ignored -> new LongOpenHashSet()).add(packed);
	}

	private static void advanceWaitingRegions(RegistryKey<World> dimension) {
		if (WAITING_BY_REGION.isEmpty()) return;
		Iterator<Map.Entry<Long, LongOpenHashSet>> iterator = WAITING_BY_REGION.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<Long, LongOpenHashSet> entry = iterator.next();
			LongOpenHashSet positions = entry.getValue();
			if (positions.isEmpty()) {
				iterator.remove();
				continue;
			}
			long sample = positions.iterator().nextLong();
			ChunkPos samplePos = new ChunkPos(sample);
			if (!CaveSliceStore.isRegionReady(dimension, samplePos) && !CaveSliceStore.isRegionLoadFailed(dimension, samplePos)) continue;
			iterator.remove();
			for (long packed : positions.toLongArray()) {
				WAITING_POS.remove(packed);
				boolean forced = WAITING_FORCED.remove(packed);
				enqueue(packed, forced);
			}
		}
	}

	private static ChunkSection sectionAt(ChunkSection[] sections, int index) {
		if (index < 0 || index >= sections.length) return null;
		return sections[index];
	}

	private static ChunkSliceProfile scanChunk(ClientWorld world, WorldChunk chunk) {
		int bottomY = world.getBottomY();
		int topY = world.getTopY();
		ChunkSection[] sections = chunk.getSectionArray();
		int startX = chunk.getPos().getStartX();
		int startZ = chunk.getPos().getStartZ();
		boolean hasSurfaceHeightmap = chunk.hasHeightmap(Heightmap.Type.WORLD_SURFACE);

		Map<String, Short> blockIds = new HashMap<>();
		List<String> blocks = new ArrayList<>();
		Map<String, Short> biomeIds = new HashMap<>();
		List<String> biomes = new ArrayList<>();

		@SuppressWarnings("unchecked")
		List<ChunkSliceProfile.Span>[] columns = new List[256];
		ColumnReader reader = new ColumnReader(sections, bottomY);
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int surface = hasSurfaceHeightmap ? chunk.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x, z) : topY;
				int limitY = CaveScanPolicy.columnLimitY(hasSurfaceHeightmap, surface, topY);
				List<ChunkSliceProfile.Span> spans = null;
				reader.setColumn(x, z);
				int openBottom = -1;
				byte fluid = ChunkSliceProfile.FLUID_NONE;
				BlockState floorState = null;
				for (int y = bottomY; y < limitY; ) {
					int sectionIndex = (y - bottomY) >> 4;
					ChunkSection section = sectionAt(sections, sectionIndex);
					int sectionEnd = Math.min(limitY, bottomY + ((sectionIndex + 1) << 4));
					if (section == null || section.isEmpty()) {
						if (openBottom < 0) {
							openBottom = y;
							fluid = ChunkSliceProfile.FLUID_NONE;
							floorState = y > bottomY ? reader.stateAt(y - 1) : null;
						}
						y = sectionEnd;
						continue;
					}
					reader.useSection(sectionIndex, section);
					for (; y < sectionEnd; y++) {
						BlockState state = reader.stateAtCurrent(y);
						if (state.blocksMovement()) {
							if (openBottom >= 0) {
								int ceilingY = y;
								int floorY = openBottom - 1;
								int openHeight = ceilingY - floorY - 1;
								if (floorY >= bottomY && floorState != null && floorState.blocksMovement() && openHeight >= 2
									&& CaveScanPolicy.qualifiesCeiling(hasSurfaceHeightmap, ceilingY, surface)) {
									RegistryEntry<Biome> biomeEntry = biomeAt(sections, bottomY, floorY + 1, x, z);
									String biomeId = biomeEntry == null ? "minecraft:plains" : biomeName(biomeEntry);
									String blockId = blockName(floorState.getBlock());
									if (spans == null) spans = new ArrayList<>();
									spans.add(new ChunkSliceProfile.Span(
										(short) floorY,
										(short) ceilingY,
										blockIndex(blockIds, blocks, blockId),
										biomeIndex(biomeIds, biomes, biomeId),
										fluid
									));
								}
								openBottom = -1;
								fluid = ChunkSliceProfile.FLUID_NONE;
								floorState = null;
							}
							floorState = state;
						} else {
							if (openBottom < 0) {
								openBottom = y;
								fluid = ChunkSliceProfile.FLUID_NONE;
							}
							FluidState fluidState = state.getFluidState();
							if (!fluidState.isEmpty()) {
								if (fluidState.isIn(FluidTags.LAVA)) {
									fluid = ChunkSliceProfile.FLUID_LAVA;
								} else if (fluid == ChunkSliceProfile.FLUID_NONE && fluidState.isIn(FluidTags.WATER)) {
									fluid = ChunkSliceProfile.FLUID_WATER;
								}
							}
						}
					}
				}
				columns[x * 16 + z] = spans == null ? List.of() : Collections.unmodifiableList(spans);
			}
		}

		return new ChunkSliceProfile(blocks.toArray(String[]::new), biomes.toArray(String[]::new), columns);
	}

	private static RegistryEntry<Biome> biomeAt(ChunkSection[] sections, int bottomY, int y, int x, int z) {
		int sectionIndex = (y - bottomY) >> 4;
		ChunkSection section = sectionAt(sections, sectionIndex);
		if (section == null) return null;
		return section.getBiome(x, (y - bottomY) & 15, z);
	}

	private static String blockName(Block block) {
		String cached = BLOCK_NAMES.get(block);
		if (cached != null) return cached;
		String id = Registries.BLOCK.getId(block).toString();
		BLOCK_NAMES.put(block, id);
		return id;
	}

	private static String biomeName(RegistryEntry<Biome> entry) {
		Biome biome = entry.value();
		String cached = BIOME_NAMES.get(biome);
		if (cached != null) return cached;
		String id = entry.getKey().map(key -> key.getValue().toString()).orElse("minecraft:plains");
		BIOME_NAMES.put(biome, id);
		return id;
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

	private static final class ColumnReader {
		private final ChunkSection[] sections;
		private final int bottomY;
		private int x;
		private int z;
		private int sectionIndex = Integer.MIN_VALUE;
		private ChunkSection section;

		private ColumnReader(ChunkSection[] sections, int bottomY) {
			this.sections = sections;
			this.bottomY = bottomY;
		}

		private void setColumn(int x, int z) {
			this.x = x;
			this.z = z;
		}

		private void useSection(int index, ChunkSection section) {
			this.sectionIndex = index;
			this.section = section;
		}

		private BlockState stateAt(int y) {
			int index = (y - bottomY) >> 4;
			if (index != sectionIndex) {
				sectionIndex = index;
				section = sectionAt(sections, index);
			}
			if (section == null || section.isEmpty()) return Blocks.AIR.getDefaultState();
			return section.getBlockState(x, (y - bottomY) & 15, z);
		}

		private BlockState stateAtCurrent(int y) {
			if (section == null || section.isEmpty()) return Blocks.AIR.getDefaultState();
			return section.getBlockState(x, (y - bottomY) & 15, z);
		}
	}
}
