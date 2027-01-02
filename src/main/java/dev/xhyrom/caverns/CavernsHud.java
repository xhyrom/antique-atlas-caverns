package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.CaveBadgeLabel;
import dev.xhyrom.caverns.core.CaveDetectionState;
import dev.xhyrom.caverns.core.CaveRoofRules;
import dev.xhyrom.caverns.core.CaveSample;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.TranslucentBlock;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Public bridge for minimap HUD mods (Antique Atlas: Glimpse). The HUD draws in
 * world base pixels (1 px per block) after applying its own map transform, and
 * always shows the player-Y snapshot regardless of the book's selected cave mode.
 */
public final class CavernsHud {
	private static final int DEFAULT_RADIUS_CHUNKS = 8;
	private static final long DEMAND_TTL_NANOS = 250_000_000L;
	private static final long DEMAND_REFRESH_NANOS = 100_000_000L;
	private static final long URGENT_SCAN_REFRESH_NANOS = 100_000_000L;
	private static final int MAX_ROOF_RADIUS = 2;

	private static final BlockPos.Mutable MUTABLE_POS = new BlockPos.Mutable();
	private static final int[] SECTION_SCRATCH = new int[64];

	private static CaveDetectionState detection = new CaveDetectionState(1_000_000_000L);
	private static @Nullable ClientWorld cachedWorld;
	private static @Nullable RegistryKey<World> cachedDimension;
	private static long lastDemandRefreshNanos;
	private static long lastUrgentScanNanos;

	private static volatile @Nullable RegistryKey<World> demandDimension;
	private static volatile long demandUntilNanos;
	private static volatile int demandRadiusChunks = DEFAULT_RADIUS_CHUNKS;

	private static int cachedBadgeY = Integer.MIN_VALUE;
	private static @Nullable Text cachedBadge;

	private CavernsHud() {
	}

	private static long toggleDelayNanos() {
		return Math.max(0, Math.min(5000, CavernsConfig.INSTANCE.hudCaveToggleDelayMs)) * 1_000_000L;
	}

	private static int roofRadius() {
		return Math.max(0, Math.min(MAX_ROOF_RADIUS, CavernsConfig.INSTANCE.hudRoofRadius));
	}

	public static void reset() {
		detection = new CaveDetectionState(toggleDelayNanos());
		cachedWorld = null;
		cachedDimension = null;
		lastDemandRefreshNanos = 0L;
		lastUrgentScanNanos = 0L;
		cachedBadgeY = Integer.MIN_VALUE;
		cachedBadge = null;
		demandDimension = null;
		demandUntilNanos = 0L;
		demandRadiusChunks = DEFAULT_RADIUS_CHUNKS;
	}

	/**
	 * Called by the HUD bridge each frame while the cave HUD is visible. Updates
	 * are throttled so repeated per-frame calls only write volatile state at
	 * most every 100 ms.
	 */
	public static void requestHudSnapshot(RegistryKey<World> dimension, int radiusChunks) {
		long now = System.nanoTime();
		int radius = Math.max(1, Math.min(64, radiusChunks));
		if (dimension.equals(demandDimension) && now < demandUntilNanos) {
			if (now - lastDemandRefreshNanos < DEMAND_REFRESH_NANOS) return;
			demandUntilNanos = now + DEMAND_TTL_NANOS;
			lastDemandRefreshNanos = now;
			if (radius > demandRadiusChunks) demandRadiusChunks = radius;
			return;
		}
		demandDimension = dimension;
		demandRadiusChunks = radius;
		demandUntilNanos = now + DEMAND_TTL_NANOS;
		lastDemandRefreshNanos = now;
	}

	private static void clearHudDemand(@Nullable RegistryKey<World> dimension) {
		if (dimension != null && dimension.equals(demandDimension)) {
			demandUntilNanos = 0L;
			demandDimension = null;
		}
	}

	public static boolean hasHudDemand(@Nullable RegistryKey<World> dimension) {
		return dimension != null && dimension.equals(demandDimension) && System.nanoTime() < demandUntilNanos;
	}

	public static int hudRadiusChunks(@Nullable RegistryKey<World> dimension) {
		return hasHudDemand(dimension) ? demandRadiusChunks : 0;
	}

	/** True when the HUD should show the cave layer instead of the surface layer. */
	public static boolean isActive(@Nullable MinecraftClient client) {
		if (client == null || client.player == null || client.world == null) return false;
		ClientWorld world = client.world;
		RegistryKey<World> dimension = world.getRegistryKey();
		if (!CavernsAtlas.isSupported(dimension)) {
			clearHudDemand(dimension);
			return false;
		}
		if (world != cachedWorld || !dimension.equals(cachedDimension)) {
			reset();
			cachedWorld = world;
			cachedDimension = dimension;
		}
		ClientPlayerEntity player = client.player;
		BlockPos feet = player.getBlockPos();
		long now = System.nanoTime();
		if (detection.shouldSample(now, feet.getX(), feet.getY(), feet.getZ())) {
			detection.update(now, feet.getX(), feet.getY(), feet.getZ(), sample(world, player));
		}
		if (!detection.wantsCave()) {
			clearHudDemand(dimension);
			return false;
		}
		requestHudSnapshot(dimension, DEFAULT_RADIUS_CHUNKS);
		if (now - lastUrgentScanNanos >= URGENT_SCAN_REFRESH_NANOS) {
			lastUrgentScanNanos = now;
			CaveProfileScanner.queuePlayerArea(world, player.getChunkPos(), 1, true);
		}
		if (!detection.isCommittedCave()) return false;
		return CavernsAtlas.isHudSnapshotUsable(dimension, player.getChunkPos(), player.getBlockY());
	}

	/** Short badge to show on a small HUD, e.g. {@code Caves at Y -31}. */
	public static @Nullable Text badge(@Nullable MinecraftClient client) {
		if (client == null || client.player == null || client.world == null) return null;
		RegistryKey<World> dimension = client.world.getRegistryKey();
		int displayedY = CavernsAtlas.displayedPlayerY(dimension);
		if (displayedY == Integer.MIN_VALUE) return null;
		int playerY = client.player.getBlockY();
		int labelY = CaveBadgeLabel.labelY(playerY, displayedY, CavernsAtlas.bucketCenter(playerY));
		if (cachedBadge == null || cachedBadgeY != labelY) {
			cachedBadgeY = labelY;
			cachedBadge = Text.translatable("gui.antique_atlas_caverns.hud.cave_y", labelY);
		}
		return cachedBadge;
	}

	/** Draws the active player-Y snapshot, or the crossfade between two Y buckets. */
	public static void render(DrawContext context, @Nullable MinecraftClient client) {
		if (client == null || client.world == null) return;
		CaveMapRenderer.drawPlayerYWorld(context, client.world.getRegistryKey());
	}

	/**
	 * Same as {@link #render} but culls region textures outside the visible
	 * world rectangle. Glimpse calls this overload when available.
	 */
	public static void renderInBounds(DrawContext context, @Nullable MinecraftClient client,
									  double minX, double minZ, double maxX, double maxZ) {
		if (client == null || client.player == null || client.world == null) return;
		RegistryKey<World> dimension = client.world.getRegistryKey();
		if (!CavernsAtlas.isSupported(dimension)) return;
		double playerX = client.player.getX();
		double playerZ = client.player.getZ();
		double halfX = Math.max(maxX - playerX, playerX - minX);
		double halfZ = Math.max(maxZ - playerZ, playerZ - minZ);
		int radiusChunks = (int) Math.ceil(Math.max(halfX, halfZ) / 16.0) + 1;
		requestHudSnapshot(dimension, radiusChunks);
		CaveMapRenderer.drawPlayerYWorld(context, dimension, minX, minZ, maxX, maxZ);
	}

	/** Instantaneous Xaero-style roof sample, without dwell debouncing. */
	public static boolean isUnderground(ClientWorld world, ClientPlayerEntity player) {
		return sample(world, player) == CaveSample.ACTIVE;
	}

	private static CaveSample sample(ClientWorld world, ClientPlayerEntity player) {
		BlockPos feet = player.getBlockPos();
		int startY = CaveRoofRules.scanStartY(feet.getY());
		int radius = roofRadius();
		int topY = world.getTopY();
		int bottomY = world.getBottomY();
		boolean hasSkyLight = world.getDimension().hasSkyLight() && !world.getDimension().hasCeiling();
		int side = radius * 2 + 1;
		WorldChunk[] chunks = new WorldChunk[side * side];
		int[] xs = new int[side * side];
		int[] zs = new int[side * side];
		int index = 0;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				int x = feet.getX() + dx;
				int z = feet.getZ() + dz;
				WorldChunk chunk = world.getChunkManager().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
				if (chunk == null) return CaveSample.UNKNOWN;
				if (hasSkyLight && !chunk.hasHeightmap(Heightmap.Type.WORLD_SURFACE)) return CaveSample.UNKNOWN;
				chunks[index] = chunk;
				xs[index] = x;
				zs[index] = z;
				index++;
			}
		}

		if (hasSkyLight) {
			for (int i = 0; i < index; i++) {
				MUTABLE_POS.set(xs[i], startY, zs[i]);
				if (world.getLightLevel(LightType.SKY, MUTABLE_POS) >= 15) return CaveSample.NOT_ACTIVE;
			}
		}

		for (int i = 0; i < index; i++) {
			WorldChunk chunk = chunks[i];
			int x = xs[i];
			int z = zs[i];
			int lx = x & 15;
			int lz = z & 15;
			if (hasSkyLight) {
				int topBlockY = CaveRoofRules.heightmapTopBlock(chunk.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, lx, lz));
				if (topBlockY < startY) return CaveSample.NOT_ACTIVE;
				int top = Math.min(topBlockY, topY - 1);
				if (!columnRoofed(chunk, x, z, startY, top, bottomY)) return CaveSample.NOT_ACTIVE;
			} else {
				ChunkSection[] sections = chunk.getSectionArray();
				int playerSection = Math.floorDiv(startY - bottomY, 16);
				int count = 0;
				int[] indices = SECTION_SCRATCH;
				for (int s = Math.max(0, playerSection); s < sections.length; s++) {
					ChunkSection section = sections[s];
					if (section == null || section.isEmpty()) continue;
					if (count == indices.length) indices = Arrays.copyOf(indices, indices.length * 2);
					indices[count++] = s;
				}
				if (count == 0) return CaveSample.NOT_ACTIVE;
				CaveRoofRules.Bounds bounds = CaveRoofRules.ceilingScanBounds(startY, bottomY, Arrays.copyOf(indices, count));
				if (bounds == null) return CaveSample.NOT_ACTIVE;
				int top = Math.min(bounds.topY(), topY - 1);
				if (!columnRoofed(chunk, x, z, bounds.bottomY(), top, bottomY)) return CaveSample.NOT_ACTIVE;
			}
		}
		return CaveSample.ACTIVE;
	}

	private static boolean columnRoofed(WorldChunk chunk, int x, int z, int startY, int topY, int bottomY) {
		if (topY < startY) return false;
		ChunkSection[] sections = chunk.getSectionArray();
		int lx = x & 15;
		int lz = z & 15;
		int y = startY;
		while (y <= topY) {
			int sectionIndex = Math.floorDiv(y - bottomY, 16);
			if (sectionIndex < 0 || sectionIndex >= sections.length) return false;
			ChunkSection section = sections[sectionIndex];
			int sectionTop = Math.min(topY, bottomY + ((sectionIndex + 1) << 4) - 1);
			if (section == null || section.isEmpty()) {
				y = sectionTop + 1;
				continue;
			}
			for (; y <= sectionTop; y++) {
				BlockState state = section.getBlockState(lx, (y - bottomY) & 15, lz);
				if (isRoofBlock(state)) return true;
			}
		}
		return false;
	}

	static boolean isRoofBlock(BlockState state) {
		if (state.isAir()) return false;
		Block block = state.getBlock();
		return CaveRoofRules.isRoof(
			false,
			state.isIn(BlockTags.LEAVES),
			block instanceof FluidBlock || state.isLiquid(),
			state.isReplaceable(),
			state.getPistonBehavior() == PistonBehavior.DESTROY,
			block instanceof TranslucentBlock,
			block == Blocks.BARRIER || block == Blocks.LIGHT || block == Blocks.STRUCTURE_VOID
		);
	}
}
