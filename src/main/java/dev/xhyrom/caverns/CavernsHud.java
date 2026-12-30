package dev.xhyrom.caverns;

import dev.xhyrom.caverns.core.RefreshGate;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.jetbrains.annotations.Nullable;

/**
 * Small public bridge for minimap HUD mods (Antique Atlas: Glimpse). The HUD
 * draws in world base pixels (1 px per block) after applying its own map
 * transform, and always shows the player-Y snapshot regardless of the book's
 * selected cave mode.
 */
public final class CavernsHud {
	/** The roof must sit at least this many blocks above the player's feet. */
	private static final int MIN_ROOF_HEIGHT = 3;
	private static final int ROOF_RADIUS = 1;
	private static final int DEFAULT_RADIUS_CHUNKS = 8;
	private static final long DEMAND_TTL_NANOS = 250_000_000L;
	private static final long RECHECK_INTERVAL_NANOS = 150_000_000L;
	private static final Heightmap.Type ROOF_HEIGHTMAP = Heightmap.Type.MOTION_BLOCKING_NO_LEAVES;

	private CavernsHud() {
	}

	private static long lastCheckNanos;
	private static boolean cachedUnderground;
	private static RegistryKey<World> cachedDimension;

	private static volatile RegistryKey<World> demandDimension;
	private static volatile long demandUntilNanos;
	private static volatile int demandRadiusChunks = DEFAULT_RADIUS_CHUNKS;

	/**
	 * Called by the HUD bridge each frame while the cave HUD is visible. The
	 * demand expires quickly, so closing the HUD (or the player surfacing)
	 * stops all background baking on the next tick.
	 */
	public static void requestHudSnapshot(RegistryKey<World> dimension, int radiusChunks) {
		demandDimension = dimension;
		demandRadiusChunks = Math.max(1, Math.min(64, radiusChunks));
		demandUntilNanos = System.nanoTime() + DEMAND_TTL_NANOS;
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
		RegistryKey<World> dimension = client.world.getRegistryKey();
		if (!CavernsAtlas.isSupported(dimension)) return false;
		long now = System.nanoTime();
		if (!dimension.equals(cachedDimension) || RefreshGate.shouldRecheck(now, lastCheckNanos, RECHECK_INTERVAL_NANOS)) {
			cachedUnderground = isUnderground(client.world, client.player);
			cachedDimension = dimension;
			lastCheckNanos = now;
		}
		if (!cachedUnderground) return false;
		requestHudSnapshot(dimension, DEFAULT_RADIUS_CHUNKS);
		return CavernsAtlas.displayedPlayerY(dimension) != Integer.MIN_VALUE;
	}

	/** Short badge to show on a small HUD, e.g. {@code Caves at Y -31}. */
	public static @Nullable Text badge(@Nullable MinecraftClient client) {
		if (client == null || client.player == null) return null;
		return Text.translatable("gui.antique_atlas_caverns.hud.cave_y", client.player.getBlockY());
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

	/**
	 * Solid-roof check over a 3x3 column footprint. Each column must have a
	 * solid, non-leaf block above the player's eye and at least
	 * {@link #MIN_ROOF_HEIGHT} blocks above their feet. Uses the column's
	 * motion-blocking heightmap as a fast path and only falls back to a
	 * vertical scan when the heightmap is missing or its top block is not
	 * solid (for example an ocean surface).
	 */
	public static boolean isUnderground(ClientWorld world, ClientPlayerEntity player) {
		BlockPos feet = player.getBlockPos();
		int startY = Math.max(feet.getY() + MIN_ROOF_HEIGHT, (int) Math.ceil(player.getEyeY()));
		int topY = world.getTopY();
		BlockPos.Mutable pos = new BlockPos.Mutable();
		for (int dx = -ROOF_RADIUS; dx <= ROOF_RADIUS; dx++) {
			for (int dz = -ROOF_RADIUS; dz <= ROOF_RADIUS; dz++) {
				int x = feet.getX() + dx;
				int z = feet.getZ() + dz;
				if (!columnRoofed(world, x, z, startY, topY, pos)) return false;
			}
		}
		return true;
	}

	private static boolean columnRoofed(ClientWorld world, int x, int z, int startY, int topY, BlockPos.Mutable pos) {
		Chunk chunk = world.getChunk(x >> 4, z >> 4);
		if (chunk.hasHeightmap(ROOF_HEIGHTMAP)) {
			int topBlockY = chunk.getHeightmap(ROOF_HEIGHTMAP).get(x & 15, z & 15) - 1;
			if (topBlockY < startY) return false;
			if (topBlockY < topY) {
				pos.set(x, topBlockY, z);
				BlockState topState = world.getBlockState(pos);
				if (topState.blocksMovement()) {
					return !topState.isIn(BlockTags.LEAVES);
				}
			}
		}
		for (int y = startY; y < topY; y++) {
			pos.set(x, y, z);
			BlockState state = world.getBlockState(pos);
			if (state.blocksMovement() && !state.isIn(BlockTags.LEAVES)) {
				return true;
			}
		}
		return false;
	}
}
