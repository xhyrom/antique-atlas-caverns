package dev.xhyrom.caverns.core;

import net.minecraft.util.math.ChunkPos;

import java.util.function.LongConsumer;

public final class CaveAreaOrder {
	private CaveAreaOrder() {
	}

	public static void forEachChunk(ChunkPos center, int radius, LongConsumer consumer) {
		int r = Math.max(0, radius);
		consumer.accept(ChunkPos.toLong(center.x, center.z));
		for (int ring = 1; ring <= r; ring++) {
			for (int dx = -ring; dx <= ring; dx++) {
				consumer.accept(ChunkPos.toLong(center.x + dx, center.z - ring));
				consumer.accept(ChunkPos.toLong(center.x + dx, center.z + ring));
			}
			for (int dz = -ring + 1; dz <= ring - 1; dz++) {
				consumer.accept(ChunkPos.toLong(center.x - ring, center.z + dz));
				consumer.accept(ChunkPos.toLong(center.x + ring, center.z + dz));
			}
		}
	}
}
