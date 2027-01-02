package dev.xhyrom.caverns.core;

public final class CaveDetectionState {
	public static final long MIN_SAMPLE_INTERVAL_NANOS = 50_000_000L;
	public static final long PENDING_SAMPLE_INTERVAL_NANOS = 100_000_000L;
	public static final long STATIONARY_RECHECK_NANOS = 500_000_000L;

	private final long toggleDelayNanos;
	private CaveSample committed = CaveSample.UNKNOWN;
	private CaveSample pending = CaveSample.UNKNOWN;
	private long pendingSinceNanos;
	private boolean sampled;
	private int lastX;
	private int lastY;
	private int lastZ;
	private long lastSampleNanos;

	public CaveDetectionState(long toggleDelayNanos) {
		this.toggleDelayNanos = Math.max(0L, toggleDelayNanos);
	}

	public void reset() {
		committed = CaveSample.UNKNOWN;
		pending = CaveSample.UNKNOWN;
		pendingSinceNanos = 0L;
		sampled = false;
		lastSampleNanos = 0L;
	}

	public CaveSample committed() {
		return committed;
	}

	public CaveSample pending() {
		return pending;
	}

	public boolean isCommittedCave() {
		return committed == CaveSample.ACTIVE;
	}

	public boolean wantsCave() {
		return committed == CaveSample.ACTIVE || pending == CaveSample.ACTIVE;
	}

	public boolean shouldSample(long nowNanos, int x, int y, int z) {
		if (!sampled) return true;
		long elapsed = nowNanos - lastSampleNanos;
		boolean moved = x != lastX || y != lastY || z != lastZ;
		if (moved) return elapsed >= MIN_SAMPLE_INTERVAL_NANOS;
		if (pending != CaveSample.UNKNOWN && pending != committed) {
			return elapsed >= PENDING_SAMPLE_INTERVAL_NANOS;
		}
		return elapsed >= STATIONARY_RECHECK_NANOS;
	}

	public CaveSample update(long nowNanos, int x, int y, int z, CaveSample sample) {
		sampled = true;
		lastX = x;
		lastY = y;
		lastZ = z;
		lastSampleNanos = nowNanos;
		if (sample == null || sample == CaveSample.UNKNOWN) return committed;
		if (committed == CaveSample.UNKNOWN) {
			committed = sample;
			pending = CaveSample.UNKNOWN;
			pendingSinceNanos = 0L;
			return committed;
		}
		if (sample == committed) {
			pending = CaveSample.UNKNOWN;
			pendingSinceNanos = 0L;
			return committed;
		}
		if (toggleDelayNanos == 0L) {
			committed = sample;
			pending = CaveSample.UNKNOWN;
			pendingSinceNanos = 0L;
			return committed;
		}
		if (pending != sample) {
			pending = sample;
			pendingSinceNanos = nowNanos;
		}
		if (nowNanos - pendingSinceNanos >= toggleDelayNanos) {
			committed = sample;
			pending = CaveSample.UNKNOWN;
			pendingSinceNanos = 0L;
		}
		return committed;
	}
}
