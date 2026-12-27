package dev.xhyrom.caverns.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrentBindingTest {
	@Test
	void bindingNewKeyReleasesPreviousKey() {
		CurrentBinding<String, String> binding = new CurrentBinding<>();

		binding.bind("screen-1", "button-1");
		assertEquals("button-1", binding.get("screen-1"));

		binding.bind("screen-2", "button-2");

		assertNull(binding.get("screen-1"));
		assertFalse(binding.isBoundTo("screen-1"));
		assertEquals("button-2", binding.get("screen-2"));
		assertTrue(binding.isBoundTo("screen-2"));
	}

	@Test
	void clearDropsBinding() {
		CurrentBinding<String, String> binding = new CurrentBinding<>();
		binding.bind("screen-1", "button-1");

		binding.clear();

		assertNull(binding.get("screen-1"));
		assertFalse(binding.isBoundTo("screen-1"));
	}
}
