package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LongWorkQueueTest {
	@Test
	void offerDeduplicatesAndPreservesFifo() {
		LongWorkQueue queue = new LongWorkQueue();
		assertTrue(queue.offer(10L));
		assertFalse(queue.offer(10L));
		assertTrue(queue.offer(20L));
		assertEquals(2, queue.size());
		assertTrue(queue.isQueued(10L));
		assertFalse(queue.isEmpty());

		assertEquals(10L, queue.pollLong());
		assertFalse(queue.isQueued(10L));
		assertEquals(20L, queue.pollLong());
		assertEquals(Long.MIN_VALUE, queue.pollLong());
		assertTrue(queue.isEmpty());
	}

	@Test
	void pollRemovesMembershipAndAllowsRequeue() {
		LongWorkQueue queue = new LongWorkQueue();
		queue.offer(7L);
		assertEquals(7L, queue.pollLong());
		assertTrue(queue.offer(7L));
		assertEquals(1, queue.size());
	}

	@Test
	void growsWhileWrappingAround() {
		LongWorkQueue queue = new LongWorkQueue();
		for (long i = 0; i < 40; i++) {
			assertTrue(queue.offer(i));
		}
		for (long i = 0; i < 20; i++) {
			assertEquals(i, queue.pollLong());
		}
		for (long i = 40; i < 60; i++) {
			assertTrue(queue.offer(i));
		}
		for (long i = 20; i < 60; i++) {
			assertEquals(i, queue.pollLong());
		}
		assertTrue(queue.isEmpty());
	}

	@Test
	void clearResetsQueueAndMembership() {
		LongWorkQueue queue = new LongWorkQueue();
		queue.offer(1L);
		queue.offer(2L);
		queue.clear();
		assertTrue(queue.isEmpty());
		assertFalse(queue.isQueued(1L));
		assertEquals(0, queue.size());
		assertTrue(queue.offer(1L));
	}
}
