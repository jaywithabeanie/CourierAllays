package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CourierConfigTest {
	@Test
	void defaultsAreUnchangedBySanitize() {
		CourierConfig config = new CourierConfig();
		config.sanitize();
		assertEquals(64, config.maxDistance);
		assertEquals(8, config.storageRadius);
		assertEquals(60, config.orderWaitTicks);
		assertEquals(300, config.containerMemorySeconds);
	}

	@Test
	void outOfRangeValuesAreClamped() {
		CourierConfig config = new CourierConfig();
		config.maxDistance = -5;
		config.storageRadius = 100;
		config.orderWaitTicks = 9999;
		config.containerMemorySeconds = -1;
		config.sanitize();
		assertEquals(8, config.maxDistance);
		assertEquals(16, config.storageRadius);
		assertEquals(200, config.orderWaitTicks);
		assertEquals(0, config.containerMemorySeconds);
	}
}
