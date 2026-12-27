package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtlasModeCycleTest {
	@Test
	void caveCycleIsSurfacePlayerYAllShallowDeepSurface() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.caveLayers());

		assertTrue(cycle.current().isSurface());
		assertEquals("surface", cycle.current().id());
		assertNull(cycle.current().layer());

		AtlasMode player = cycle.next();
		assertFalse(player.isSurface());
		assertEquals("player_y", player.id());
		assertEquals(CaveLayers.PLAYER_Y, player.layer());
		assertTrue(player.layer().selector() instanceof CaveLayer.PlayerY);

		AtlasMode all = cycle.next();
		assertEquals("all", all.id());
		assertEquals(CaveLayers.ALL, all.layer());
		assertTrue(all.layer().selector() instanceof CaveLayer.AllDepths);

		assertEquals("shallow", cycle.next().id());
		assertEquals(CaveLayers.SHALLOW, cycle.current().layer());
		assertEquals("deep", cycle.next().id());
		assertEquals(CaveLayers.DEEP, cycle.current().layer());
		assertTrue(cycle.next().isSurface());
		assertEquals(0, cycle.index());
	}

	@Test
	void previousWrapsFromSurfaceToDeep() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.caveLayers());

		assertEquals("deep", cycle.previous().id());
		assertEquals(4, cycle.index());
		assertEquals("shallow", cycle.previous().id());
		assertEquals("all", cycle.previous().id());
		assertEquals("player_y", cycle.previous().id());
		assertTrue(cycle.previous().isSurface());
	}

	@Test
	void resetReturnsToSurface() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.caveLayers());
		cycle.next();
		cycle.next();
		cycle.next();
		cycle.next();

		cycle.reset();

		assertTrue(cycle.current().isSurface());
		assertEquals(0, cycle.index());
	}

	@Test
	void modesAndTranslationKeysMatchLayers() {
		AtlasModeCycle cycle = new AtlasModeCycle(CaveLayers.caveLayers());

		assertEquals(List.of("surface", "player_y", "all", "shallow", "deep"), cycle.modes().stream().map(AtlasMode::id).toList());
		assertEquals("gui.antique_atlas_caverns.layer.player_y", cycle.modes().get(1).translationKey());
		assertEquals("gui.antique_atlas_caverns.layer.all", cycle.modes().get(2).translationKey());
		assertEquals("gui.antique_atlas_caverns.layer.shallow", cycle.modes().get(3).translationKey());
		assertEquals("gui.antique_atlas_caverns.layer.deep", cycle.modes().get(4).translationKey());
	}

	@Test
	void shallowAndDeepUseInclusiveSurveyorBandBounds() {
		assertEquals(new CaveLayer.Band(1, 61), CaveLayers.SHALLOW.selector());
		assertEquals(new CaveLayer.Band(-63, 0), CaveLayers.DEEP.selector());
	}
}
