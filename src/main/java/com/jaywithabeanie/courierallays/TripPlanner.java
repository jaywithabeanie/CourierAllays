package com.jaywithabeanie.courierallays;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;

/**
 * The pure decision logic of a courier: which items count as low, what goes on a trip, and how the bundle's capacity is
 * shared. It has no world access, so it can be unit-tested.
 *
 * <p>Bundle capacity is measured in "units": a bundle holds 64 units, and one item costs {@code 64 / maxStackSize}
 * units (1 for blocks that stack to 64, 4 for items that stack to 16). That matches vanilla bundle weights.
 */
public final class TripPlanner {
	public static final int BUNDLE_UNITS = 64;

	private TripPlanner() {
	}

	/** One item to fetch: a single-count prototype, how many the player has, and how many to bring. */
	public record Request(ItemStack prototype, int have, int amount) {
		public Request withAmount(int newAmount) {
			return new Request(prototype, have, newAmount);
		}

		/** The most that's useful: enough to complete one full stack. */
		public int maxUseful() {
			return Math.max(0, prototype.getMaxStackSize() - have);
		}
	}

	/** A configured threshold, scaled to the item's stack size (16 of 64 becomes 4 for ender pearls). */
	public static int scaledThreshold(ItemStack stack, int configured) {
		return Math.max(1, configured * stack.getMaxStackSize() / 64);
	}

	/** How many bundle units one of this item costs, or -1 if the courier doesn't carry it. */
	public static int unitsPerItem(ItemStack stack) {
		if (!BundleContents.canItemBeInBundle(stack) || !stack.isStackable()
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
	 * Sums the given inventory slots into one stack per distinct item (same item and same components).
	 * Empty and non-stackable stacks (tools, armour) are skipped.
	 */
	public static List<ItemStack> totals(Iterable<ItemStack> slots) {
		List<ItemStack> totals = new ArrayList<>();
		for (ItemStack stack : slots) {
			if (stack.isEmpty() || !stack.isStackable()) {
				continue;
			}
			ItemStack existing = null;
			for (ItemStack total : totals) {
				if (ItemStack.isSameItemSameComponents(total, stack)) {
					existing = total;
					break;
				}
			}
			if (existing != null) {
				existing.grow(stack.getCount());
			} else {
				totals.add(stack.copy());
			}
		}
		return totals;
	}

	public static boolean anyLow(List<ItemStack> totals, Predicate<ItemStack> eligible, int lowThreshold) {
		return anyLow(totals, List.of(), eligible, lowThreshold);
	}

	/**
	 * Whether any eligible item is below the low threshold, which is what starts a trip. Items the player used up
	 * completely ({@link UsedUpTracker}) count as having 0.
	 */
	public static boolean anyLow(List<ItemStack> totals, List<ItemStack> usedUp, Predicate<ItemStack> eligible, int lowThreshold) {
		for (ItemStack total : totals) {
			if (total.getCount() < scaledThreshold(total, lowThreshold) && eligible.test(total)) {
				return true;
			}
		}
		for (ItemStack prototype : usedUp) {
			if (!Storage.indexContains(totals, prototype) && eligible.test(prototype)) {
				return true;
			}
		}
		return false;
	}

	public static List<Request> candidates(List<ItemStack> totals, Predicate<ItemStack> eligible, int topUpThreshold) {
		return candidates(totals, List.of(), eligible, topUpThreshold);
	}

	/**
	 * Everything worth bringing on a trip: eligible items below the top-up threshold, plus eligible used-up items
	 * (with 0), lowest first. Amounts are still unset (0); see {@link #allocate}.
	 */
	public static List<Request> candidates(List<ItemStack> totals, List<ItemStack> usedUp, Predicate<ItemStack> eligible, int topUpThreshold) {
		List<Request> result = new ArrayList<>();
		for (ItemStack total : totals) {
			if (unitsPerItem(total) <= 0 || total.getCount() >= scaledThreshold(total, topUpThreshold) || !eligible.test(total)) {
				continue;
			}
			result.add(new Request(total.copyWithCount(1), total.getCount(), 0));
		}
		for (ItemStack prototype : usedUp) {
			if (unitsPerItem(prototype) <= 0 || Storage.indexContains(totals, prototype) || !eligible.test(prototype)) {
				continue;
			}
			result.add(new Request(prototype.copyWithCount(1), 0, 0));
		}
		result.sort(Comparator.comparingInt(Request::have));
		return result;
	}

	/**
	 * Shares the bundle's free units fairly across the requests: each gets an equal share first, and whatever is left
	 * goes to the lowest items first. No request gets more than it needs to complete a stack.
	 * Requests that get nothing are dropped. The input must be sorted lowest first.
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
			amounts[i] = Math.min(request.maxUseful(), share / unit);
			used += amounts[i] * unit;
		}

		int left = freeUnits - used;
		for (int i = 0; i < n && left > 0; i++) {
			Request request = requests.get(i);
			int unit = unitsPerItem(request.prototype());
			int extra = Math.min(request.maxUseful() - amounts[i], left / unit);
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
