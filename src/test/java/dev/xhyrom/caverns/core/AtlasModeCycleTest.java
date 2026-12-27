package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtlasModeCycleTest {
	@Test
	void phaseTwoCycleIsSurfaceShallowDeepSurface() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.phaseTwo());

		assertTrue(cycle.current().isSurface());
		assertEquals("surface", cycle.current().id());
		assertNull(cycle.current().layer());

		AtlasMode shallow = cycle.next();
		assertFalse(shallow.isSurface());
		assertEquals("shallow", shallow.id());
		assertEquals(CaveLayers.SHALLOW, shallow.layer());

		AtlasMode deep = cycle.next();
		assertEquals("deep", deep.id());
		assertEquals(CaveLayers.DEEP, deep.layer());

		assertTrue(cycle.next().isSurface());
		assertEquals(0, cycle.index());
	}

	@Test
	void previousWrapsFromSurfaceToDeep() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.phaseTwo());

		AtlasMode deep = cycle.previous();

		assertEquals("deep", deep.id());
		assertEquals(2, cycle.index());
		assertEquals("shallow", cycle.previous().id());
		assertTrue(cycle.previous().isSurface());
	}

	@Test
	void resetReturnsToSurface() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.phaseTwo());
		cycle.next();
		cycle.next();

		cycle.reset();

		assertTrue(cycle.current().isSurface());
		assertEquals(0, cycle.index());
	}

	@Test
	void modesAndTranslationKeysMatchLayers() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.phaseTwo());

		assertEquals(List.of("surface", "shallow", "deep"), cycle.modes().stream().map(AtlasMode::id).toList());
		assertEquals("gui.antique_atlas_caverns.layer.shallow", cycle.modes().get(1).translationKey());
		assertEquals("gui.antique_atlas_caverns.layer.deep", cycle.modes().get(2).translationKey());
	}

	@Test
	void shallowAndDeepUseInclusiveSurveyorBandBounds() {
		assertEquals(new CaveLayer.Band(1, 61), CaveLayers.SHALLOW.selector());
		assertEquals(new CaveLayer.Band(-63, 0), CaveLayers.DEEP.selector());
	}
}
