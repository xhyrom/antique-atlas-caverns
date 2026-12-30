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

	/**
	 * Player-Y snapshots are only maintained while something actually shows
	 * them: the atlas screen on the player_y layer, or the HUD bridge while the
	 * player is underground. Unsupported dimensions are never pre-baked.
	 */
	public static boolean shouldMaintainPlayerY(boolean hudDemand, boolean atlasOnPlayerY, boolean supported) {
		return supported && (hudDemand || atlasOnPlayerY);
	}
}
