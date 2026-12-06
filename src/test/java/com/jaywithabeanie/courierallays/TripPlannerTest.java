package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import org.junit.jupiter.api.Test;

class TripPlannerTest extends MinecraftTest {
	@Test
	void unitsMatchBundleWeights() {
		assertEquals(1, TripPlanner.unitsPerItem(new ItemStack(Items.STONE)));
		assertEquals(4, TripPlanner.unitsPerItem(new ItemStack(Items.ENDER_PEARL)));
		assertEquals(-1, TripPlanner.unitsPerItem(new ItemStack(Items.DIAMOND_PICKAXE)), "tools are never carried");
		assertEquals(-1, TripPlanner.unitsPerItem(new ItemStack(Items.BUNDLE)), "bundles are never carried");
		assertEquals(-1, TripPlanner.unitsPerItem(new ItemStack(Items.SHULKER_BOX)), "shulker boxes don't fit in bundles");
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

	@Test
	void singleRequestGetsWhatItWants() {
		List<TripPlanner.Request> plan = TripPlanner.allocate(List.of(req(Items.STONE, 54)), 64);
		assertEquals(1, plan.size());
		assertEquals(54, plan.get(0).amount());
	}

	@Test
	void capacityIsSharedFairlyAndLeftoverGoesToTheFirst() {
		List<TripPlanner.Request> plan = TripPlanner.allocate(
			List.of(req(Items.STONE, 64), req(Items.DIRT, 64), req(Items.COBBLESTONE, 64)), 64
		);
		assertEquals(List.of(22, 21, 21), plan.stream().map(TripPlanner.Request::amount).toList());
	}

	@Test
	void unusedShareIsRedistributed() {
		// Dirt only wants 4; stone gets the rest.
		List<TripPlanner.Request> plan = TripPlanner.allocate(List.of(req(Items.STONE, 64), req(Items.DIRT, 4)), 64);
		assertEquals(60, plan.get(0).amount());
		assertEquals(4, plan.get(1).amount());
	}

	@Test
	void heavyItemsUseMoreUnits() {
		// Ender pearls cost 4 units each: a share of 32 units is 8 pearls.
		List<TripPlanner.Request> plan = TripPlanner.allocate(List.of(req(Items.ENDER_PEARL, 16), req(Items.STONE, 32)), 64);
		assertEquals(8, plan.get(0).amount());
		assertEquals(32, plan.get(1).amount());
	}

	@Test
	void nothingIsAllocatedWithoutRoomOrWant() {
		assertTrue(TripPlanner.allocate(List.of(req(Items.STONE, 10)), 0).isEmpty());
		assertTrue(TripPlanner.allocate(List.of(), 64).isEmpty());
		assertTrue(TripPlanner.allocate(List.of(req(Items.STONE, 0)), 64).isEmpty());
	}

	@Test
	void neverMoreThanTheBundleHoldsOrTheRequestWants() {
		for (int items = 1; items <= 10; items++) {
			TripPlanner.Request[] list = new TripPlanner.Request[items];
			for (int i = 0; i < items; i++) {
				list[i] = req(i % 2 == 0 ? Items.STONE : Items.ENDER_PEARL, 3 + i * 5);
			}
			int used = 0;
			for (TripPlanner.Request request : TripPlanner.allocate(List.of(list), 64)) {
				used += request.amount() * TripPlanner.unitsPerItem(request.prototype());
				assertTrue(request.amount() <= request.max());
			}
			assertTrue(used <= 64, "used " + used + " units for " + items + " items");
		}
	}

	private static TripPlanner.Request req(Item item, int max) {
		return new TripPlanner.Request(new ItemStack(item), max, 0);
	}
}
