package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveWorkQueueTest {
	@Test
	void offerDeduplicatesQueuedKeysAndPollsFifo() {
		CaveWorkQueue<String> queue = new CaveWorkQueue<>();

		assertTrue(queue.offer("a"));
		assertFalse(queue.offer("a"));
		assertTrue(queue.offer("b"));
		assertEquals(2, queue.size());
		assertTrue(queue.isQueued("a"));
		assertTrue(queue.isLoading());

		assertEquals("a", queue.poll());
		assertFalse(queue.isQueued("a"));
		assertEquals("b", queue.poll());
		assertNull(queue.poll());
		assertFalse(queue.isLoading());
		assertEquals(0, queue.size());
	}

	@Test
	void polledKeyCanBeQueuedAgain() {
		CaveWorkQueue<String> queue = new CaveWorkQueue<>();
		queue.offer("a");
		queue.poll();

		assertTrue(queue.offer("a"));
		assertTrue(queue.isQueued("a"));
		assertEquals(1, queue.size());
	}

	@Test
	void clearDropsQueueAndMembership() {
		CaveWorkQueue<String> queue = new CaveWorkQueue<>();
		queue.offer("a");
		queue.offer("b");

		queue.clear();

		assertFalse(queue.isLoading());
		assertFalse(queue.isQueued("a"));
		assertNull(queue.poll());
		assertTrue(queue.offer("a"));
	}
}
