package com.jaywithabeanie.courierallays;

import net.minecraft.world.phys.Vec3;

/**
 * Works out a throw that comes to rest at a chosen spot. The arc is vanilla's allay throw (same upward speed); only
 * the sideways speed is scaled, so the item doesn't fly a fixed distance past the player.
 */
public final class Throwing {
	/** Vanilla's allay throw: the direction to the target, scaled by these per axis. */
	public static final Vec3 VANILLA_SCALE = new Vec3(0.2F, 0.3F, 0.2F);
	/** Item entity physics, per tick: gravity, air drag, and drag while sliding on an ordinary block. */
	static final double GRAVITY = 0.04;
	static final double AIR_DRAG = 0.98;
	static final double GROUND_DRAG = 0.6 * 0.98;
	/** The fastest sideways throw, so a far target never turns into a fast shot. */
	static final double MAX_SIDEWAYS_SPEED = 0.4;
	private static final int MAX_FLIGHT_TICKS = 100;

	private Throwing() {
	}

	/** Vanilla's velocity for an item thrown by a mob standing at {@code thrower} towards {@code aim}. */
	public static Vec3 vanillaVelocity(Vec3 thrower, Vec3 aim) {
		return aim.subtract(thrower).normalize().multiply(VANILLA_SCALE);
	}

	/**
	 * The velocity for an item spawned at {@code spawn} so it comes to rest at {@code landing} (on a block at that
	 * height). The upward speed is vanilla's throw from {@code thrower} towards {@code aim}. Falls back to vanilla's
	 * velocity when the item would never come down to the landing height.
	 */
	public static Vec3 velocityToLand(Vec3 thrower, Vec3 spawn, Vec3 aim, Vec3 landing) {
		Vec3 vanilla = vanillaVelocity(thrower, aim);
		double y = spawn.y;
		double vy = vanilla.y;
		// The sideways distance covered per unit of starting sideways speed: in the air, then sliding on the block.
		double reach = 0.0;
		double drag = 1.0;
		for (int tick = 0; tick < MAX_FLIGHT_TICKS; tick++) {
			vy -= GRAVITY;
			double before = y;
			y += vy;
			reach += drag;
			if (vy < 0.0 && before > landing.y && y <= landing.y) {
				reach += drag * GROUND_DRAG / (1.0 - GROUND_DRAG);
				Vec3 sideways = new Vec3(landing.x - spawn.x, 0.0, landing.z - spawn.z);
				double speed = sideways.length() / reach;
				Vec3 horizontal = speed < 1.0E-7 ? Vec3.ZERO
					: sideways.normalize().scale(Math.min(speed, MAX_SIDEWAYS_SPEED));
				return new Vec3(horizontal.x, vanilla.y, horizontal.z);
			}
			vy *= AIR_DRAG;
			drag *= AIR_DRAG;
		}
		return vanilla;
	}
}
