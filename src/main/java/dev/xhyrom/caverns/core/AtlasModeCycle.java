package dev.xhyrom.caverns.core;

import java.util.List;

public final class AtlasModeCycle {
	private final List<AtlasMode> modes;
	private int index;

	public AtlasModeCycle(List<CaveLayer> layers) {
		this.modes = AtlasMode.forLayers(layers);
	}

	public AtlasMode current() {
		return modes.get(index);
	}

	public AtlasMode next() {
		index = (index + 1) % modes.size();
		return current();
	}

	public AtlasMode previous() {
		index = (index - 1 + modes.size()) % modes.size();
		return current();
	}

	public void reset() {
		index = 0;
	}

	public int index() {
		return index;
	}

	public List<AtlasMode> modes() {
		return modes;
	}
}
