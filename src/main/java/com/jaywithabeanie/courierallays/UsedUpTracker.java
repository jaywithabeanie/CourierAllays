package com.jaywithabeanie.courierallays;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Remembers items the player <i>used up</i> completely, so the courier can still refill them although they're no longer
 * in the inventory (it only plans from what's in the inventory).
 *
 * <p>"Used up" is told apart from "thrown away" or "put in a chest" with the player's own "times used" statistic
 * ({@code Stats.ITEM_USED}): vanilla raises it when a block is placed, food is eaten, a pearl is thrown and so on, but
 * not when items are dropped or stored. An item that vanished while that statistic went up was used up.
 *
 * <p>Pure logic (the statistic lookup is passed in), so it can be unit-tested.
 */
public final class UsedUpTracker {
	private record Seen(ItemStack prototype, int timesUsed) {
	}

	private record UsedUp(ItemStack prototype, long expiresAt) {
	}

	private final List<Seen> lastSeen = new ArrayList<>();
	private final List<UsedUp> usedUp = new ArrayList<>();

	/**
	 * Compares the inventory with the previous check.
	 *
	 * @param totals      the player's inventory, one stack per distinct item ({@link TripPlanner#totals})
	 * @param timesUsed   the player's "times used" statistic for an item
	 * @param memoryTicks how long a used-up item is remembered; 0 turns this off
	 */
	public void update(List<ItemStack> totals, ToIntFunction<Item> timesUsed, long now, long memoryTicks) {
		usedUp.removeIf(entry -> entry.expiresAt() <= now || Storage.indexContains(totals, entry.prototype()));
		if (memoryTicks <= 0) {
			usedUp.clear();
		} else {
			for (Seen seen : lastSeen) {
				boolean gone = !Storage.indexContains(totals, seen.prototype());
				if (gone && timesUsed.applyAsInt(seen.prototype().getItem()) > seen.timesUsed() && !isRemembered(seen.prototype())) {
					usedUp.add(new UsedUp(seen.prototype(), now + memoryTicks));
				}
			}
		}

		lastSeen.clear();
		for (ItemStack total : totals) {
			lastSeen.add(new Seen(total.copyWithCount(1), timesUsed.applyAsInt(total.getItem())));
		}
	}

	/** The used-up items that are still remembered, as single-count prototypes. */
	public List<ItemStack> usedUp(long now) {
		List<ItemStack> result = new ArrayList<>(usedUp.size());
		for (UsedUp entry : usedUp) {
			if (entry.expiresAt() > now) {
				result.add(entry.prototype());
			}
		}
		return result;
	}

	private boolean isRemembered(ItemStack prototype) {
		for (UsedUp entry : usedUp) {
			if (ItemStack.isSameItemSameComponents(entry.prototype(), prototype)) {
				return true;
			}
		}
		return false;
	}
}
