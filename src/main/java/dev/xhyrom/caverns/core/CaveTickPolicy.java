package dev.xhyrom.caverns.core;

/**
 * Decides what the client tick should do for the open atlas screen's cave layer.
 */
public final class CaveTickPolicy {
	public enum Action {
		SKIP,
		INITIALIZE_AND_TICK,
		TICK
	}

	private CaveTickPolicy() {
	}

	public static Action plan(boolean atlasOpen, boolean active, boolean supported, boolean hasTerrain, boolean layerEnsured) {
		if (!atlasOpen || !active || !supported || !hasTerrain) {
			return Action.SKIP;
		}
		return layerEnsured ? Action.TICK : Action.INITIALIZE_AND_TICK;
	}
}
