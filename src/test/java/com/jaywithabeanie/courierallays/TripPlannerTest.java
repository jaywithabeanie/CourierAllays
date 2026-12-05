package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import org.junit.jupiter.api.Test;

class TripPlannerTest extends MinecraftTest {
	private static final Predicate<ItemStack> ALL = stack -> true;

	@Test
	void thresholdScalesWithStackSize() {
		assertEquals(16, TripPlanner.scaledThreshold(new ItemStack(Items.STONE), 16));
		assertEquals(4, TripPlanner.scaledThreshold(new ItemStack(Items.ENDER_PEARL), 16));
		assertEquals(8, TripPlanner.scaledThreshold(new ItemStack(Items.ENDER_PEARL), 32));
		assertEquals(1, TripPlanner.scaledThreshold(new ItemStack(Items.ENDER_PEARL), 1));
	}

	@Test
	void unitsMatchBundleWeights() {
		assertEquals(1, TripPlanner.unitsPerItem(new ItemStack(Items.STONE)));
		assertEquals(4, TripPlanner.unitsPerItem(new ItemStack(Items.ENDER_PEARL)));
		assertEquals(-1, TripPlanner.unitsPerItem(new ItemStack(Items.DIAMOND_PICKAXE)), "tools are never carried");
		assertEquals(-1, TripPlanner.unitsPerItem(new ItemStack(Items.BUNDLE)), "bundles are never carried");
		assertEquals(-1, TripPlanner.unitsPerItem(ItemStack.EMPTY));
	}

	@Test
	void freeUnitsFollowsBundleContents() {
		assertEquals(64, TripPlanner.freeUnits(BundleContents.EMPTY));
		BundleContents.Mutable cargo = new BundleContents.Mutable();
		cargo.tryInsert(new ItemStack(Items.STONE, 16));
		assertEquals(48, TripPlanner.freeUnits(cargo.toImmutable()));
		cargo.tryInsert(new ItemStack(Items.ENDER_PEARL, 4));
		assertEquals(32, TripPlanner.freeUnits(cargo.toImmutable()));
	}

	// ------------------------------------------------------------------ used-up items

	@Test
	void usedUpItemsStartATrip() {
		List<ItemStack> totals = List.of(new ItemStack(Items.DIRT, 64));
		assertFalse(TripPlanner.anyLow(totals, List.of(), ALL, 16));
		assertTrue(TripPlanner.anyLow(totals, List.of(new ItemStack(Items.STONE)), ALL, 16));
		assertFalse(TripPlanner.anyLow(totals, List.of(new ItemStack(Items.STONE)), stack -> !stack.is(Items.STONE), 16),
			"only when the used-up item is eligible (stocked, not reserved, room)");
	}

	@Test
	void usedUpItemsComeFirstWithNothing() {
		List<ItemStack> totals = List.of(new ItemStack(Items.DIRT, 10));
		List<TripPlanner.Request> candidates = TripPlanner.candidates(totals, List.of(new ItemStack(Items.STONE)), ALL, 32);
		assertEquals(2, candidates.size());
		assertTrue(candidates.get(0).prototype().is(Items.STONE));
		assertEquals(0, candidates.get(0).have());
		assertEquals(64, candidates.get(0).maxUseful(), "a full stack is useful");
	}

	@Test
	void usedUpItemsShareTheBundleFairly() {
		List<TripPlanner.Request> trip = TripPlanner.allocate(
			TripPlanner.candidates(List.of(new ItemStack(Items.DIRT, 10)), List.of(new ItemStack(Items.STONE)), ALL, 32), 64);
		assertEquals(32, trip.get(0).amount(), "stone (used up)");
		assertEquals(32, trip.get(1).amount(), "dirt (10)");
	}

	@Test
	void usedUpItemsStillInTheInventoryAreNotDoubled() {
		List<ItemStack> totals = List.of(new ItemStack(Items.STONE, 40));
		assertTrue(TripPlanner.candidates(totals, List.of(new ItemStack(Items.STONE)), ALL, 32).isEmpty());
	}

	@Test
	void totalsMergeSameItemsAndSkipToolsAndEmpty() {
		List<ItemStack> totals = TripPlanner.totals(List.of(
			new ItemStack(Items.STONE, 10),
			ItemStack.EMPTY,
			new ItemStack(Items.DIAMOND_PICKAXE),
			new ItemStack(Items.STONE, 5),
			new ItemStack(Items.DIRT, 3)
		));
		assertEquals(2, totals.size());
		assertEquals(15, count(totals, Items.STONE.getDefaultInstance()));
		assertEquals(3, count(totals, Items.DIRT.getDefaultInstance()));
	}

	@Test
	void totalsDoNotChangeTheInventory() {
		ItemStack slot = new ItemStack(Items.STONE, 10);
		TripPlanner.totals(List.of(slot, new ItemStack(Items.STONE, 5)));
		assertEquals(10, slot.getCount());
	}

	@Test
	void anyLowRespectsThresholdAndEligibility() {
		List<ItemStack> totals = List.of(new ItemStack(Items.STONE, 15), new ItemStack(Items.DIRT, 40));
		assertTrue(TripPlanner.anyLow(totals, ALL, 16));
		assertFalse(TripPlanner.anyLow(totals, ALL, 15));
		assertFalse(TripPlanner.anyLow(totals, stack -> !stack.is(Items.STONE), 16), "ineligible items never start a trip");
	}

	@Test
	void candidatesAreBelowTopUpLowestFirst() {
		List<ItemStack> totals = List.of(
			new ItemStack(Items.DIRT, 20),
			new ItemStack(Items.STONE, 5),
			new ItemStack(Items.OAK_PLANKS, 40),
			new ItemStack(Items.COBBLESTONE, 31)
		);
		List<TripPlanner.Request> candidates = TripPlanner.candidates(totals, ALL, 32);
		assertEquals(3, candidates.size());
		assertTrue(candidates.get(0).prototype().is(Items.STONE));
		assertTrue(candidates.get(1).prototype().is(Items.DIRT));
		assertTrue(candidates.get(2).prototype().is(Items.COBBLESTONE));
		assertEquals(1, candidates.get(0).prototype().getCount(), "prototypes are single items");
	}

	@Test
	void candidatesSkipIneligibleItems() {
		List<ItemStack> totals = List.of(new ItemStack(Items.STONE, 5), new ItemStack(Items.DIRT, 5));
		List<TripPlanner.Request> candidates = TripPlanner.candidates(totals, stack -> stack.is(Items.DIRT), 32);
		assertEquals(1, candidates.size());
		assertTrue(candidates.get(0).prototype().is(Items.DIRT));
	}

	@Test
	void singleItemIsToppedUpToAFullStack() {
		List<TripPlanner.Request> plan = TripPlanner.allocate(requests(req(Items.STONE, 10)), 64);
		assertEquals(1, plan.size());
		assertEquals(54, plan.get(0).amount());
	}

	@Test
	void capacityIsSharedFairlyAndLeftoverGoesToTheLowest() {
		List<TripPlanner.Request> plan = TripPlanner.allocate(
			requests(req(Items.STONE, 5), req(Items.DIRT, 10), req(Items.COBBLESTONE, 20)), 64
		);
		assertEquals(List.of(22, 21, 21), plan.stream().map(TripPlanner.Request::amount).toList());
	}

	@Test
	void unusedShareIsRedistributed() {
		// Dirt only needs 4 to complete its stack; stone gets the rest.
		List<TripPlanner.Request> plan = TripPlanner.allocate(requests(req(Items.STONE, 0), req(Items.DIRT, 60)), 64);
		assertEquals(60, plan.get(0).amount());
		assertEquals(4, plan.get(1).amount());
	}

	@Test
	void heavyItemsUseMoreUnits() {
		// Ender pearls cost 4 units each: a share of 32 units is 8 pearls.
		List<TripPlanner.Request> plan = TripPlanner.allocate(requests(req(Items.ENDER_PEARL, 0), req(Items.STONE, 32)), 64);
		assertEquals(8, plan.get(0).amount());
		assertEquals(32, plan.get(1).amount());
		int used = plan.get(0).amount() * 4 + plan.get(1).amount();
		assertTrue(used <= 64);
	}

	@Test
	void nothingIsAllocatedWithoutRoom() {
		assertTrue(TripPlanner.allocate(requests(req(Items.STONE, 10)), 0).isEmpty());
		assertTrue(TripPlanner.allocate(List.of(), 64).isEmpty());
	}

	@Test
	void neverMoreThanTheBundleHolds() {
		for (int items = 1; items <= 10; items++) {
			TripPlanner.Request[] list = new TripPlanner.Request[items];
			for (int i = 0; i < items; i++) {
				list[i] = req(i % 2 == 0 ? Items.STONE : Items.ENDER_PEARL, i);
			}
			int used = 0;
			for (TripPlanner.Request request : TripPlanner.allocate(requests(list), 64)) {
				used += request.amount() * TripPlanner.unitsPerItem(request.prototype());
				assertTrue(request.amount() <= request.maxUseful());
			}
			assertTrue(used <= 64, "used " + used + " units for " + items + " items");
		}
	}

	/** A request for an item of which the player has {@code have}. */
	private static TripPlanner.Request req(net.minecraft.world.item.Item item, int have) {
		return new TripPlanner.Request(new ItemStack(item), have, 0);
	}

	private static List<TripPlanner.Request> requests(TripPlanner.Request... requests) {
		return List.of(requests);
	}

	private static int count(List<ItemStack> totals, ItemStack prototype) {
		return totals.stream().filter(s -> ItemStack.isSameItemSameComponents(s, prototype)).mapToInt(ItemStack::getCount).sum();
	}
}
