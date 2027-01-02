package dev.xhyrom.caverns.core;

import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveAreaOrderTest {
	@Test
	void centerIsFirstThenIncreasingChebyshevRings() {
		List<Long> seen = new ArrayList<>();
		CaveAreaOrder.forEachChunk(new ChunkPos(5, -3), 2, seen::add);

		assertEquals(ChunkPos.toLong(5, -3), seen.get(0));
		int previousRing = 0;
		for (long packed : seen) {
			int dx = Math.abs(ChunkPos.getPackedX(packed) - 5);
			int dz = Math.abs(ChunkPos.getPackedZ(packed) + 3);
			int ring = Math.max(dx, dz);
			assertTrue(ring >= previousRing, "ring decreased at " + packed);
			previousRing = ring;
		}
		assertEquals(2, previousRing);
	}

	@Test
	void coversEveryChunkOnce() {
		List<Long> seen = new ArrayList<>();
		CaveAreaOrder.forEachChunk(new ChunkPos(-4, 7), 3, seen::add);

		Set<Long> unique = new HashSet<>(seen);
		assertEquals(7 * 7, seen.size());
		assertEquals(seen.size(), unique.size());
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				assertTrue(unique.contains(ChunkPos.toLong(-4 + dx, 7 + dz)));
			}
		}
	}
}
