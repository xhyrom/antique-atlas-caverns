package dev.xhyrom.caverns.core;

import java.util.List;

public final class CaveLayers {
	public static final CaveLayer UNDER_SURFACE = new CaveLayer(
		"under_surface",
		"gui.antique_atlas_caverns.layer.under_surface",
		new CaveLayer.BelowSurface()
	);
	public static final CaveLayer PLAYER_Y = new CaveLayer(
		"player_y",
		"gui.antique_atlas_caverns.layer.player_y",
		new CaveLayer.PlayerY()
	);
	public static final CaveLayer ALL = new CaveLayer(
		"all",
		"gui.antique_atlas_caverns.layer.all",
		new CaveLayer.AllDepths()
	);
	public static final CaveLayer SHALLOW = new CaveLayer(
		"shallow",
		"gui.antique_atlas_caverns.layer.shallow",
		new CaveLayer.Band(1, 61)
	);
	public static final CaveLayer DEEP = new CaveLayer(
		"deep",
		"gui.antique_atlas_caverns.layer.deep",
		new CaveLayer.Band(-63, 0)
	);

	private static final List<CaveLayer> PHASE_ONE = List.of(UNDER_SURFACE);
	private static final List<CaveLayer> PHASE_TWO = List.of(SHALLOW, DEEP);
	private static final List<CaveLayer> CAVE_LAYERS = List.of(PLAYER_Y, ALL, SHALLOW, DEEP);

	private CaveLayers() {
	}

	public static List<CaveLayer> phaseOne() {
		return PHASE_ONE;
	}

	public static List<CaveLayer> phaseTwo() {
		return PHASE_TWO;
	}

	public static List<CaveLayer> caveLayers() {
		return CAVE_LAYERS;
	}
}
