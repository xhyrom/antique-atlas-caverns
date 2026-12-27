package dev.xhyrom.caverns.core;

import java.util.Objects;

/**
 * Holds at most one key/value pair. Rebinding releases the previous key, which
 * keeps a single-screen UI binding from retaining every screen ever opened.
 */
public final class CurrentBinding<K, V> {
	private K key;
	private V value;

	public void bind(K key, V value) {
		this.key = Objects.requireNonNull(key, "key");
		this.value = Objects.requireNonNull(value, "value");
	}

	public V get(K key) {
		return Objects.equals(this.key, key) ? value : null;
	}

	public boolean isBoundTo(K key) {
		return this.key != null && Objects.equals(this.key, key);
	}

	public void clear() {
		this.key = null;
		this.value = null;
	}
}
