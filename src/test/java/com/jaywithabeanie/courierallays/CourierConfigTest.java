package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CourierConfigTest {
	@Test
	void defaultsAreUnchangedBySanitize() {
		CourierConfig config = new CourierConfig();
		config.sanitize();
		assertEquals(64, config.maxDistance);
		assertEquals(16, config.refillThreshold);
		assertEquals(32, config.topUpThreshold);
		assertEquals(8, config.storageRadius);
		assertEquals(32, config.collectRadius);
		assertEquals(40, config.batchDelayTicks);
		assertEquals(180, config.usedUpMemorySeconds);
	}

	@Test
	void outOfRangeValuesAreClamped() {
		CourierConfig config = new CourierConfig();
		config.maxDistance = -5;
		config.refillThreshold = 500;
		config.topUpThreshold = 0;
		config.storageRadius = 100;
		config.collectRadius = 0;
		config.batchDelayTicks = -1;
		config.usedUpMemorySeconds = 999999;
		config.sanitize();
		assertEquals(3600, config.usedUpMemorySeconds);
		assertEquals(8, config.maxDistance);
		assertEquals(64, config.refillThreshold);
		assertEquals(64, config.topUpThreshold, "top-up is never below the refill threshold");
		assertEquals(16, config.storageRadius);
		assertEquals(1, config.collectRadius);
		assertEquals(0, config.batchDelayTicks);
	}
}
