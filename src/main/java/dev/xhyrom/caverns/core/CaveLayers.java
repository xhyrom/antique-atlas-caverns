package dev.xhyrom.caverns.core;

import java.util.List;

public final class CaveLayers {
	public static final CaveLayer UNDER_SURFACE = new CaveLayer(
		"under_surface",
		"gui.antique_atlas_caverns.layer.under_surface",
		new CaveLayer.BelowSurface()
	);

	private static final List<CaveLayer> PHASE_ONE = List.of(UNDER_SURFACE);

	private CaveLayers() {
	}

	public static List<CaveLayer> phaseOne() {
		return PHASE_ONE;
	}
}
