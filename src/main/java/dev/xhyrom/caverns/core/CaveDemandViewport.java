package dev.xhyrom.caverns.core;

import net.minecraft.util.math.ChunkPos;

public final class CaveDemandViewport {
	private final int centerX;
	private final int centerZ;
	private final int radius;

	public CaveDemandViewport(ChunkPos center, int radius) {
		this.centerX = center.x;
		this.centerZ = center.z;
		this.radius = Math.max(0, radius);
	}

	public boolean contains(int chunkX, int chunkZ) {
		return Math.abs(chunkX - centerX) <= radius && Math.abs(chunkZ - centerZ) <= radius;
	}

	public boolean contains(long packedPos) {
		return contains(ChunkPos.getPackedX(packedPos), ChunkPos.getPackedZ(packedPos));
	}

	public boolean sameAs(ChunkPos center, int radius) {
		return centerX == center.x && centerZ == center.z && this.radius == Math.max(0, radius);
	}

	public int centerX() {
		return centerX;
	}

	public int centerZ() {
		return centerZ;
	}

	public int radius() {
		return radius;
	}
}
