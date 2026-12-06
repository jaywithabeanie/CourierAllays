package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class ThrowingTest {
	/** A player standing on the ground at y = 0; vanilla aims an allay's throw 1 block above their eyes. */
	private static final Vec3 FEET = new Vec3(0.5, 0.0, 0.5);
	private static final Vec3 AIM = FEET.add(0.0, 1.62 + 1.0, 0.0);

	/** Steps an item entity like vanilla does on flat ground at y = 0 until it stops, and returns where it rests. */
	private static Vec3 restingPlace(Vec3 start, Vec3 velocity) {
		double x = start.x, y = start.y, z = start.z;
		double vx = velocity.x, vy = velocity.y, vz = velocity.z;
		for (int tick = 0; tick < 400; tick++) {
			vy -= 0.04;
			boolean onGround = false;
			x += vx;
			z += vz;
			if (y + vy <= 0.0) {
				y = 0.0;
				vy = 0.0;
				onGround = true;
			} else {
				y += vy;
			}
			double friction = onGround ? 0.98 * 0.6 : 0.98;
			vx *= friction;
			vz *= friction;
			vy *= 0.98;
		}
		return new Vec3(x, y, z);
	}

	@ParameterizedTest
	@CsvSource({
		// sideways distance from the player, allay height above the player's feet
		"0.5, 1.0", "1.0, 1.0", "2.0, 1.0", "3.0, 1.0",
		"0.5, 2.5", "1.5, 2.5", "3.0, 2.5",
		"0.5, 4.0", "2.0, 4.0", "3.0, 4.0",
	})
	void comesToRestAtTheFeet(double distance, double height) {
		Vec3 allay = FEET.add(distance * 0.6, height, distance * 0.8);
		Vec3 spawn = allay.add(0.0, 0.6 - 0.2, 0.0);
		Vec3 velocity = Throwing.velocityToLand(allay, spawn, AIM, FEET);
		Vec3 rest = restingPlace(spawn, velocity);
		assertTrue(rest.distanceTo(FEET) < 0.25, () -> "rests at " + rest + " for a throw from " + allay);
	}

	@Test
	void keepsVanillasUpwardSpeed() {
		Vec3 allay = FEET.add(2.0, 1.5, 0.0);
		Vec3 spawn = allay.add(0.0, 0.4, 0.0);
		Vec3 velocity = Throwing.velocityToLand(allay, spawn, AIM, FEET);
		assertEquals(Throwing.vanillaVelocity(allay, AIM).y, velocity.y, 1.0E-9);
		assertTrue(velocity.horizontalDistance() < Throwing.vanillaVelocity(allay, AIM).horizontalDistance(),
			"a close throw is gentler than vanilla's");
	}

	@Test
	void farThrowsAreCapped() {
		Vec3 allay = FEET.add(40.0, 1.0, 0.0);
		Vec3 velocity = Throwing.velocityToLand(allay, allay.add(0.0, 0.4, 0.0), AIM, FEET);
		assertEquals(Throwing.MAX_SIDEWAYS_SPEED, velocity.horizontalDistance(), 1.0E-9);
	}

	@Test
	void fallsBackToVanillaWhenItNeverComesDownThere() {
		Vec3 allay = FEET.add(1.0, -10.0, 0.0);
		Vec3 velocity = Throwing.velocityToLand(allay, allay.add(0.0, 0.4, 0.0), AIM, FEET);
		assertEquals(Throwing.vanillaVelocity(allay, AIM), velocity);
	}
}
