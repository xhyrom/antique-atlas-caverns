package dev.xhyrom.caverns.core;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

public final class LongWorkQueue {
	private final LongOpenHashSet queued = new LongOpenHashSet();
	private long[] queue = new long[16];
	private int head;
	private int tail;
	private int size;

	public boolean offer(long key) {
		if (!queued.add(key)) return false;
		if (size == queue.length) grow();
		queue[tail] = key;
		tail = (tail + 1) % queue.length;
		size++;
		return true;
	}

	public long pollLong() {
		if (size == 0) return Long.MIN_VALUE;
		long key = queue[head];
		head = (head + 1) % queue.length;
		size--;
		queued.remove(key);
		return key;
	}

	public boolean isQueued(long key) {
		return queued.contains(key);
	}

	public boolean isEmpty() {
		return size == 0;
	}

	public int size() {
		return size;
	}

	public void clear() {
		queued.clear();
		head = 0;
		tail = 0;
		size = 0;
	}

	private void grow() {
		long[] next = new long[queue.length * 2];
		for (int i = 0; i < size; i++) {
			next[i] = queue[(head + i) % queue.length];
		}
		queue = next;
		head = 0;
		tail = size;
	}
}
