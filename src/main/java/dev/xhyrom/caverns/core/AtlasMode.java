package dev.xhyrom.caverns.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record AtlasMode(String id, String translationKey, CaveLayer layer) {
	public static final String SURFACE_ID = "surface";
	public static final String SURFACE_TRANSLATION_KEY = "gui.antique_atlas_caverns.layer.surface";

	public AtlasMode {
		if (SURFACE_ID.equals(id) != (layer == null)) {
			throw new IllegalArgumentException("Only the surface mode may have a null cave layer");
		}
	}

	public static AtlasMode surface() {
		return new AtlasMode(SURFACE_ID, SURFACE_TRANSLATION_KEY, null);
	}

	public boolean isSurface() {
		return layer == null;
	}

	static List<AtlasMode> forLayers(List<CaveLayer> layers) {
		List<AtlasMode> modes = new ArrayList<>(layers.size() + 1);
		modes.add(surface());
		for (CaveLayer layer : layers) {
			modes.add(new AtlasMode(layer.id(), layer.translationKey(), layer));
		}
		return Collections.unmodifiableList(modes);
	}
}
