package com.jaywithabeanie.courierallays;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Path-finding ignores entities, but some entities are solid (a happy ghast standing still, boats, shulkers). When one
 * is in the straight line to the target, this picks a spot to fly to first: out from under it, then up (or down) along
 * its side, then over it.
 */
public final class Detour {
	/** How far past an obstacle's side, top or bottom a waypoint lies. */
	static final double CLEARANCE = 1.0;
	/** Extra room around an obstacle, on top of half the allay's width. */
	static final double MARGIN = 0.3;

	private Detour() {
	}

	/**
	 * Where to fly first to get from {@code from} to {@code target} around the {@code obstacles} (each grown by
	 * {@code margin}), or null when the straight line is clear or there's no way around. {@code reachable} says whether the
	 * allay can fly in a straight line from {@code from} to a spot (no walls or other solid things in the way).
	 */
	public static @Nullable Vec3 waypoint(Vec3 from, Vec3 target, List<AABB> obstacles, double margin, Predicate<Vec3> reachable) {
		AABB blocking = null;
		Vec3 aim = target;
		double nearest = Double.MAX_VALUE;
		for (AABB obstacle : obstacles) {
			AABB box = obstacle.inflate(margin);
			Vec3 end = outOf(box, target);
			double distance;
			if (box.contains(from)) {
				distance = 0.0;
			} else {
				Optional<Vec3> hit = box.clip(from, end);
				if (hit.isEmpty()) {
					continue;
				}
				distance = hit.get().distanceToSqr(from);
			}
			if (distance < nearest) {
				nearest = distance;
				blocking = box;
				aim = end;
			}
		}
		return blocking == null ? null : around(from, aim, blocking, reachable);
	}

	/** A target inside the box (like a player standing on a ghast) counts as just above or below it. */
	private static Vec3 outOf(AABB box, Vec3 target) {
		if (!box.contains(target)) {
			return target;
		}
		double y = target.y >= box.getCenter().y ? box.maxY + 0.01 : box.minY - 0.01;
		return new Vec3(target.x, y, target.z);
	}

	private static @Nullable Vec3 around(Vec3 from, Vec3 target, AABB box, Predicate<Vec3> reachable) {
		if (insideFootprint(box, from)) {
			// Under, over or inside it: out past the best side it can get to, at this height.
			return pastSide(from, target, box, reachable);
		}
		boolean besideIt = from.y > box.minY && from.y < box.maxY;
		if (insideFootprint(box, target) || besideIt) {
			// Up along its side to above it (or down to below it, when that's where the target is).
			double y = target.y < box.minY ? box.minY - CLEARANCE : box.maxY + CLEARANCE;
			Vec3 spot = new Vec3(from.x, y, from.z);
			return reachable.test(spot) ? spot : null;
		}
		// Above or below it, with the target past it: head across at this height.
		return new Vec3(target.x, from.y, target.z);
	}

	private static boolean insideFootprint(AABB box, Vec3 point) {
		return point.x > box.minX && point.x < box.maxX && point.z > box.minZ && point.z < box.maxZ;
	}

	/**
	 * The spot just past one of the four sides, at the current height, that it can get to and that makes the shortest
	 * way to the target; null when all four are walled off.
	 */
	private static @Nullable Vec3 pastSide(Vec3 from, Vec3 target, AABB box, Predicate<Vec3> reachable) {
		Vec3[] sides = {
			new Vec3(box.minX - CLEARANCE, from.y, clamp(from.z, box.minZ, box.maxZ)),
			new Vec3(box.maxX + CLEARANCE, from.y, clamp(from.z, box.minZ, box.maxZ)),
			new Vec3(clamp(from.x, box.minX, box.maxX), from.y, box.minZ - CLEARANCE),
			new Vec3(clamp(from.x, box.minX, box.maxX), from.y, box.maxZ + CLEARANCE),
		};
		Vec3 best = null;
		double shortest = Double.MAX_VALUE;
		for (Vec3 side : sides) {
			if (!reachable.test(side)) {
				continue;
			}
			double length = flatDistance(side, from) + flatDistance(side, target);
			if (length < shortest) {
				shortest = length;
				best = side;
			}
		}
		return best;
	}

	private static double clamp(double value, double min, double max) {
		return Math.clamp(value, min, max);
	}

	private static double flatDistance(Vec3 a, Vec3 b) {
		return Math.hypot(a.x - b.x, a.z - b.z);
	}
}
