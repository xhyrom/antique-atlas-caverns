package dev.xhyrom.caverns.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * FIFO cave bake queue with membership checks and no duplicate entries.
 */
public final class CaveWorkQueue<K> {
	private final Set<K> queued = new HashSet<>();
	private final Deque<K> queue = new ArrayDeque<>();

	public boolean offer(K key) {
		if (!queued.add(key)) {
			return false;
		}
		queue.add(key);
		return true;
	}

	public K poll() {
		K key = queue.poll();
		if (key != null) {
			queued.remove(key);
		}
		return key;
	}

	public boolean isQueued(K key) {
		return queued.contains(key);
	}

	public boolean isLoading() {
		return !queue.isEmpty();
	}

	public int size() {
		return queue.size();
	}

	public void clear() {
		queue.clear();
		queued.clear();
	}
}
