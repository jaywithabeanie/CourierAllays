package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DetourTest {
	/** An adult happy ghast's 4×4×4 body, hovering with its bottom at y = 10. */
	private static final AABB GHAST = new AABB(0.0, 10.0, 0.0, 4.0, 14.0, 4.0);
	private static final double MARGIN = 0.475;
	private static final Predicate<Vec3> OPEN = spot -> true;

	@Test
	void aClearLineNeedsNoDetour() {
		assertNull(Detour.waypoint(new Vec3(-5, 5, -5), new Vec3(10, 5, 10), List.of(GHAST), MARGIN, OPEN));
		assertNull(Detour.waypoint(new Vec3(2, 16, 2), new Vec3(10, 16, 10), List.of(GHAST), MARGIN, OPEN));
	}

	@Test
	void walledOffSidesAreNotUsed() {
		// Under the ghast near its x = 0 side, with a wall at x < 0: it comes out on another side.
		Predicate<Vec3> wallAtXZero = spot -> spot.x > 0.0;
		Vec3 waypoint = Detour.waypoint(new Vec3(0.5, 8, 2), new Vec3(2, 14.5, 2), List.of(GHAST), MARGIN, wallAtXZero);
		assertTrue(waypoint != null && waypoint.x > 0.0, "came out at " + waypoint);
		assertNull(Detour.waypoint(new Vec3(0.5, 8, 2), new Vec3(2, 14.5, 2), List.of(GHAST), MARGIN, spot -> false),
			"no way around: plain path-finding");
	}

	@ParameterizedTest
	@CsvSource({
		// from (x, y, z) -> target (x, y, z)
		"2, 8, 2,      2, 14.5, 2",    // under it, to a player standing on it
		"1, 8, 3.5,    2.5, 15.5, 1",  // under it near a side, to a player standing on it
		"2, 16, 2,     2, 5, 2",       // on top, to a chest straight under it
		"-3, 12, 2,    8, 12, 2",      // beside it, to the other side at the same height
		"-3, 12, 2,    2, 15, 2",      // beside it, to a player on top
		"-3, 12, 2,    7, 9.4, 2",     // beside it, to a spot past it and a bit lower
		"2, 12, 2,     -6, 12, 2",     // stuck inside it, to somewhere else
		"6, 8, 2,      2, 14.5, 2",    // below and beside it, to a player standing on it
	})
	void getsAroundWithoutTouchingIt(double fx, double fy, double fz, double tx, double ty, double tz) {
		AABB grown = GHAST.inflate(MARGIN);
		Vec3 target = new Vec3(tx, ty, tz);
		Vec3 at = new Vec3(fx, fy, fz);
		boolean startedInside = grown.contains(at);
		for (int step = 0; step < 400; step++) {
			if (at.distanceTo(target) < 0.3) {
				return;
			}
			Vec3 waypoint = Detour.waypoint(at, target, List.of(GHAST), MARGIN, OPEN);
			Vec3 goal = waypoint != null ? waypoint : target;
			Vec3 toGoal = goal.subtract(at);
			at = toGoal.length() <= 0.2 ? goal : at.add(toGoal.normalize().scale(0.2));
			if (!startedInside) {
				assertFalse(GHAST.contains(at), "flew into the ghast at " + at);
			} else if (!grown.contains(at)) {
				startedInside = false;
			}
		}
		fail("never got to " + target + ", ended at " + at);
	}
}
