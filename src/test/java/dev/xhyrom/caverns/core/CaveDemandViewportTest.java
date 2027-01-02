package dev.xhyrom.caverns.core;

import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveDemandViewportTest {
	@Test
	void containsInclusiveSquare() {
		CaveDemandViewport viewport = new CaveDemandViewport(new ChunkPos(10, -5), 2);

		assertTrue(viewport.contains(10, -5));
		assertTrue(viewport.contains(8, -7));
		assertTrue(viewport.contains(12, -3));
		assertFalse(viewport.contains(13, -5));
		assertFalse(viewport.contains(10, -8));
		assertTrue(viewport.contains(ChunkPos.toLong(12, -3)));
	}

	@Test
	void sameAsChangedCenterOrRadius() {
		CaveDemandViewport viewport = new CaveDemandViewport(new ChunkPos(1, 2), 3);

		assertTrue(viewport.sameAs(new ChunkPos(1, 2), 3));
		assertFalse(viewport.sameAs(new ChunkPos(2, 2), 3));
		assertFalse(viewport.sameAs(new ChunkPos(1, 2), 4));
	}
}
