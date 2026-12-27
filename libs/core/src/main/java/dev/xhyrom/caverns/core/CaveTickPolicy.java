package dev.xhyrom.caverns.core;

/**
 * Decides what the client tick should do for one dimension's cave cache.
 */
public final class CaveTickPolicy {
	public enum Action {
		SKIP,
		INITIALIZE_AND_TICK,
		TICK
	}

	private CaveTickPolicy() {
	}

	public static Action plan(boolean active, boolean supported, boolean hasTerrain, boolean initialized) {
		if (!active || !supported || !hasTerrain) {
			return Action.SKIP;
		}
		return initialized ? Action.TICK : Action.INITIALIZE_AND_TICK;
	}
}
