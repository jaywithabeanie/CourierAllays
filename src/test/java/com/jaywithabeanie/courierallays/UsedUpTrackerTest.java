package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class UsedUpTrackerTest extends MinecraftTest {
	private static final long MEMORY = 3600;

	private final UsedUpTracker tracker = new UsedUpTracker();
	private final Map<Item, Integer> timesUsed = new HashMap<>();

	private void check(long now, ItemStack... inventory) {
		tracker.update(List.of(inventory), item -> timesUsed.getOrDefault(item, 0), now, MEMORY);
	}

	@Test
	void anItemGoneAfterBeingUsedIsUsedUp() {
		check(0, new ItemStack(Items.STONE, 3), new ItemStack(Items.DIRT, 5));
		timesUsed.put(Items.STONE, 3); // placed all three
		check(10, new ItemStack(Items.DIRT, 5));
		List<ItemStack> usedUp = tracker.usedUp(10);
		assertEquals(1, usedUp.size());
		assertTrue(usedUp.get(0).is(Items.STONE));
	}

	@Test
	void anItemGoneWithoutBeingUsedIsNot() {
		check(0, new ItemStack(Items.STONE, 3));
		check(10); // thrown away or put in a chest: the statistic didn't move
		assertTrue(tracker.usedUp(10).isEmpty());
	}

	@Test
	void anItemThatComesBackIsForgotten() {
		check(0, new ItemStack(Items.STONE, 3));
		timesUsed.put(Items.STONE, 3);
		check(10);
		check(20, new ItemStack(Items.STONE, 64)); // refilled
		assertTrue(tracker.usedUp(20).isEmpty());
	}

	@Test
	void usedUpItemsExpire() {
		check(0, new ItemStack(Items.STONE, 3));
		timesUsed.put(Items.STONE, 3);
		check(10);
		assertEquals(1, tracker.usedUp(10 + MEMORY - 1).size());
		assertTrue(tracker.usedUp(10 + MEMORY).isEmpty());
		check(10 + MEMORY);
		assertTrue(tracker.usedUp(10 + MEMORY).isEmpty());
	}

	@Test
	void zeroMemoryTurnsItOff() {
		tracker.update(List.of(new ItemStack(Items.STONE, 3)), item -> 0, 0, 0);
		tracker.update(List.of(), item -> 3, 10, 0);
		assertTrue(tracker.usedUp(10).isEmpty());
	}

	@Test
	void stillUsingAStackIsNotUsedUp() {
		check(0, new ItemStack(Items.STONE, 30));
		timesUsed.put(Items.STONE, 10);
		check(10, new ItemStack(Items.STONE, 20));
		assertTrue(tracker.usedUp(10).isEmpty());
	}
}
