package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirtyRectTest {
	@Test
	void markUnionsRectsAndReportsSize() {
		DirtyRect rect = new DirtyRect();
		assertTrue(rect.isEmpty());

		rect.mark(10, 20, 16, 16);
		assertFalse(rect.isEmpty());
		assertEquals(10, rect.minX());
		assertEquals(20, rect.minY());
		assertEquals(26, rect.maxX());
		assertEquals(36, rect.maxY());
		assertEquals(16, rect.width());
		assertEquals(16, rect.height());

		rect.mark(40, 4, 16, 16);
		assertEquals(10, rect.minX());
		assertEquals(4, rect.minY());
		assertEquals(56, rect.maxX());
		assertEquals(36, rect.maxY());
		assertEquals(46, rect.width());
		assertEquals(32, rect.height());
	}

	@Test
	void markClampsToRegionPixels() {
		DirtyRect rect = new DirtyRect();
		rect.mark(500, 500, 16, 16);

		assertEquals(500, rect.minX());
		assertEquals(500, rect.minY());
		assertEquals(512, rect.maxX());
		assertEquals(512, rect.maxY());
		assertEquals(12, rect.width());
		assertEquals(12, rect.height());
	}
}
