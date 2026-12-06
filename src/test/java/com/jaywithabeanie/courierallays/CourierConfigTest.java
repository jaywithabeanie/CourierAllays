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
	}

	@Test
	void outOfRangeValuesAreClamped() {
		CourierConfig config = new CourierConfig();
		config.maxDistance = -5;
		config.storageRadius = 100;
		config.sanitize();
		assertEquals(8, config.maxDistance);
		assertEquals(16, config.storageRadius);
	}
}
