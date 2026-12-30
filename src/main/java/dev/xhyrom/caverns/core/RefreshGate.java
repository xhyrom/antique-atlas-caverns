package dev.xhyrom.caverns.core;

/**
 * Simple time-based gate for periodic client-side checks.
 */
public final class RefreshGate {
	private RefreshGate() {
	}

	public static boolean shouldRecheck(long nowNanos, long lastCheckNanos, long intervalNanos) {
		return lastCheckNanos == 0L || nowNanos - lastCheckNanos >= intervalNanos;
	}
}
