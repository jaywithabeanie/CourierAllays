package com.jaywithabeanie.courierallays;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;

/**
 * How much of each ordered item fits in one trip. It has no world access, so it can be unit-tested.
 *
 * <p>Bundle capacity is measured in "units": a bundle holds 64 units, and one item costs {@code 64 / maxStackSize}
 * units (1 for blocks that stack to 64, 4 for items that stack to 16). That matches vanilla bundle weights.
 */
public final class TripPlanner {
	public static final int BUNDLE_UNITS = 64;

	private TripPlanner() {
	}

	/** One item to fetch: a single-count prototype, the most that's still wanted, and how many to bring this trip. */
	public record Request(ItemStack prototype, int max, int amount) {
		public Request withAmount(int newAmount) {
			return new Request(prototype, max, newAmount);
		}
	}

	/** How many bundle units one of this item costs, or -1 if the courier doesn't carry it. */
	public static int unitsPerItem(ItemStack stack) {
		if (stack.isEmpty() || !BundleContents.canItemBeInBundle(stack) || !stack.isStackable()
			|| stack.has(DataComponents.BUNDLE_CONTENTS) || stack.has(DataComponents.BEES)) {
			return -1;
		}
		return BUNDLE_UNITS / stack.getMaxStackSize();
	}

	/** Free units left in a bundle with these contents. */
	public static int freeUnits(BundleContents cargo) {
		return cargo.weight()
			.map(weight -> BUNDLE_UNITS - (int) Math.ceil(weight.doubleValue() * BUNDLE_UNITS))
			.result()
			.orElse(0);
	}

	/**
	 * Shares the bundle's free units fairly across the requests: each gets an equal share first, and whatever is left
	 * goes to the earlier requests first. No request gets more than its {@code max}. Requests that get nothing are
	 * dropped.
	 */
	public static List<Request> allocate(List<Request> requests, int freeUnits) {
		int n = requests.size();
		if (n == 0 || freeUnits <= 0) {
			return List.of();
		}

		int[] amounts = new int[n];
		int used = 0;
		int share = freeUnits / n;
		for (int i = 0; i < n; i++) {
			Request request = requests.get(i);
			int unit = unitsPerItem(request.prototype());
			amounts[i] = Math.clamp(share / unit, 0, Math.max(0, request.max()));
			used += amounts[i] * unit;
		}

		int left = freeUnits - used;
		for (int i = 0; i < n && left > 0; i++) {
			Request request = requests.get(i);
			int unit = unitsPerItem(request.prototype());
			int extra = Math.min(request.max() - amounts[i], left / unit);
			if (extra > 0) {
				amounts[i] += extra;
				left -= extra * unit;
			}
		}

		List<Request> result = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			if (amounts[i] > 0) {
				result.add(requests.get(i).withAmount(amounts[i]));
			}
		}
		return result;
	}
}
