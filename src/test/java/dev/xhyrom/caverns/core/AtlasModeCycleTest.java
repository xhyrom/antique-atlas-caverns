package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtlasModeCycleTest {
	@Test
	void phaseOneTogglesBetweenSurfaceAndUnderSurface() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.phaseOne());

		assertTrue(cycle.current().isSurface());
		assertEquals("surface", cycle.current().id());
		assertNull(cycle.current().layer());
		assertEquals(0, cycle.index());

		AtlasMode cave = cycle.next();
		assertFalse(cave.isSurface());
		assertEquals("under_surface", cave.id());
		assertEquals(CaveLayers.UNDER_SURFACE, cave.layer());
		assertEquals(1, cycle.index());

		AtlasMode surface = cycle.next();
		assertTrue(surface.isSurface());
		assertEquals(0, cycle.index());
	}

	@Test
	void previousWrapsFromSurfaceToLastCaveMode() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.phaseOne());

		AtlasMode cave = cycle.previous();

		assertEquals("under_surface", cave.id());
		assertEquals(1, cycle.index());
		assertTrue(cycle.next().isSurface());
	}

	@Test
	void resetReturnsToSurface() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.phaseOne());
		cycle.next();
		cycle.next();
		cycle.next();

		cycle.reset();

		assertTrue(cycle.current().isSurface());
		assertEquals(0, cycle.index());
	}

	@Test
	void modesContainSurfaceFollowedByCaveLayers() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.phaseOne());

		assertEquals(List.of("surface", "under_surface"), cycle.modes().stream().map(AtlasMode::id).toList());
		assertEquals("gui.antique_atlas_caverns.layer.under_surface", cycle.modes().get(1).translationKey());
	}

	@Test
	void bandCyclePreservesOrderAndDescriptors() {
		CaveLayer shallow = new CaveLayer("shallow", "key.shallow", new CaveLayer.Band(1, 61));
		CaveLayer deep = new CaveLayer("deep", "key.deep", new CaveLayer.Band(-63, 0));
		AtlasModeCycle cycle = new AtlasModeCycle(List.of(shallow, deep));

		assertEquals(List.of("surface", "shallow", "deep"), cycle.modes().stream().map(AtlasMode::id).toList());
		cycle.next();
		cycle.next();
		AtlasMode current = cycle.current();
		assertEquals("deep", current.id());
		assertEquals(new CaveLayer.Band(-63, 0), current.layer().selector());
		assertTrue(cycle.next().isSurface());
	}
}
