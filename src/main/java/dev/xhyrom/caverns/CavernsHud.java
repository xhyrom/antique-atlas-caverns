package dev.xhyrom.caverns;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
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

	private CavernsHud() {
	}

	private static long lastCheckNanos;
	private static boolean cachedUnderground;
	private static RegistryKey<World> cachedDimension;
	private static int cachedX;
	private static int cachedY;
	private static int cachedZ;

	/** True when the HUD should show the cave layer instead of the surface layer. */
	public static boolean isActive(@Nullable MinecraftClient client) {
		if (client == null || client.player == null || client.world == null) return false;
		RegistryKey<World> dimension = client.world.getRegistryKey();
		if (!CavernsAtlas.isSupported(dimension)) return false;
		if (CavernsAtlas.displayedPlayerY(dimension) == Integer.MIN_VALUE) return false;
		BlockPos feet = client.player.getBlockPos();
		long now = System.nanoTime();
		if (cachedDimension != dimension || cachedX != feet.getX() || cachedY != feet.getY() || cachedZ != feet.getZ() || now - lastCheckNanos >= 100_000_000L) {
			cachedUnderground = isUnderground(client.world, client.player);
			cachedDimension = dimension;
			cachedX = feet.getX();
			cachedY = feet.getY();
			cachedZ = feet.getZ();
			lastCheckNanos = now;
		}
		return cachedUnderground;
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
	 * Solid-roof check over a 3x3 column footprint. Each column must have a
	 * solid, non-leaf block above the player's eye and at least
	 * {@link #MIN_ROOF_HEIGHT} blocks above their feet. Scanning the sky up
	 * ignores open sky, tree canopies and water, so this stays on the surface
	 * map outside, in open ravines and underwater, and switches only below a
	 * roof.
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
				boolean roofed = false;
				for (int y = startY; y < topY; y++) {
					pos.set(x, y, z);
					BlockState state = world.getBlockState(pos);
					if (state.blocksMovement() && !state.isIn(BlockTags.LEAVES)) {
						roofed = true;
						break;
					}
				}
				if (!roofed) return false;
			}
		}
		return true;
	}
}
