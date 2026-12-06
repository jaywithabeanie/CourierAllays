package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import org.junit.jupiter.api.Test;

class StorageTest extends MinecraftTest {
	@Test
	void takeOneSlotTakesOnlyTheFirstMatchingSlot() {
		SimpleContainer container = new SimpleContainer(5);
		container.setItem(1, new ItemStack(Items.DIRT, 64));
		container.setItem(2, new ItemStack(Items.STONE, 10));
		container.setItem(4, new ItemStack(Items.STONE, 20));
		List<TripPlanner.Request> wanted = wanted(new ItemStack(Items.STONE), 64);
		BundleContents.Mutable cargo = new BundleContents.Mutable();

		ItemStack taken = Storage.takeOneSlot(container, wanted, cargo);

		assertEquals(10, taken.getCount());
		assertTrue(taken.is(Items.STONE));
		assertTrue(container.getItem(2).isEmpty(), "the whole stack of that slot");
		assertEquals(20, container.getItem(4).getCount(), "the next slot waits for the next click");
		assertEquals(64, count(container, Items.DIRT), "other items are untouched");
		assertEquals(54, wanted.get(0).amount(), "the request remembers what is still wanted");
		assertEquals(10, cargo.toImmutable().itemCopies().mapToInt(ItemStack::getCount).sum());
	}

	@Test
	void takeOneSlotSplitsAStackWhenLessIsWanted() {
		SimpleContainer container = new SimpleContainer(3);
		container.setItem(0, new ItemStack(Items.STONE, 64));
		List<TripPlanner.Request> wanted = wanted(new ItemStack(Items.STONE), 5);

		assertEquals(5, Storage.takeOneSlot(container, wanted, new BundleContents.Mutable()).getCount());
		assertEquals(59, container.getItem(0).getCount());
		assertTrue(Storage.takeOneSlot(container, wanted, new BundleContents.Mutable()).isEmpty(), "nothing more is wanted");
	}

	@Test
	void takeOneSlotStopsWhenTheBundleIsFull() {
		SimpleContainer container = new SimpleContainer(3);
		container.setItem(0, new ItemStack(Items.ENDER_PEARL, 16));
		BundleContents.Mutable cargo = new BundleContents.Mutable();
		cargo.tryInsert(new ItemStack(Items.STONE, 60)); // 4 units left: one pearl
		List<TripPlanner.Request> wanted = wanted(new ItemStack(Items.ENDER_PEARL), 16);

		assertEquals(1, Storage.takeOneSlot(container, wanted, cargo).getCount());
		assertEquals(15, count(container, Items.ENDER_PEARL));
		assertTrue(Storage.takeOneSlot(container, wanted, cargo).isEmpty(), "the bundle is full");
	}

	@Test
	void takeOneSlotFindsNothingForMissingItems() {
		SimpleContainer container = new SimpleContainer(3);
		container.setItem(0, new ItemStack(Items.DIRT, 5));
		assertTrue(Storage.takeOneSlot(container, wanted(new ItemStack(Items.STONE), 10), new BundleContents.Mutable()).isEmpty());
	}

	@Test
	void insertOneSlotTopsUpAMatchingStackFirst() {
		SimpleContainer container = new SimpleContainer(3);
		container.setItem(2, new ItemStack(Items.STONE, 60));
		ItemStack stack = new ItemStack(Items.STONE, 10);

		assertEquals(4, Storage.insertOneSlot(container, stack));
		assertEquals(64, container.getItem(2).getCount());
		assertEquals(6, stack.getCount());
		assertTrue(container.getItem(0).isEmpty(), "one slot per click");

		assertEquals(6, Storage.insertOneSlot(container, stack), "the rest goes into the first free slot");
		assertEquals(6, container.getItem(0).getCount());
		assertTrue(stack.isEmpty());
	}

	@Test
	void insertOneSlotStoresNothingWhenFull() {
		SimpleContainer container = new SimpleContainer(1);
		container.setItem(0, new ItemStack(Items.STONE, 64));
		ItemStack stack = new ItemStack(Items.STONE, 5);
		assertEquals(0, Storage.insertOneSlot(container, stack));
		assertEquals(5, stack.getCount());
	}

	@Test
	void shulkerBoxesNeverReceiveShulkerBoxes() {
		ShulkerBoxBlockEntity shulker = new ShulkerBoxBlockEntity(BlockPos.ZERO, Blocks.SHULKER_BOX.defaultBlockState());
		ItemStack box = new ItemStack(Items.SHULKER_BOX);
		assertEquals(0, Storage.insertOneSlot(shulker, box));
		assertTrue(shulker.isEmpty());
		assertEquals(3, Storage.insertOneSlot(shulker, new ItemStack(Items.STONE, 3)), "normal items still go into shulker boxes");
	}

	@Test
	void indexContainsComparesItemAndComponents() {
		List<ItemStack> index = List.of(new ItemStack(Items.STONE), new ItemStack(Items.DIRT));
		assertTrue(Storage.indexContains(index, new ItemStack(Items.STONE, 32)));
		assertFalse(Storage.indexContains(index, new ItemStack(Items.COBBLESTONE)));
	}

	// ------------------------------------------------------------------ choosing which container to visit

	@Test
	void insertTargetPrefersAContainerThatCanMergeTheStack() {
		SimpleContainer empty = new SimpleContainer(9);
		SimpleContainer holding = new SimpleContainer(9);
		holding.setItem(3, new ItemStack(Items.STONE, 10));
		assertEquals(1, Storage.insertTarget(List.of(empty, holding), new ItemStack(Items.STONE, 5)));
	}

	@Test
	void insertTargetThenPrefersAFreeSlotNextToTheSameItem() {
		SimpleContainer empty = new SimpleContainer(9);
		SimpleContainer holdingFull = new SimpleContainer(2);
		holdingFull.setItem(0, new ItemStack(Items.STONE, 64));
		assertEquals(1, Storage.insertTarget(List.of(empty, holdingFull), new ItemStack(Items.STONE, 5)),
			"a full stack of stone plus a free slot beats an unrelated empty container");
	}

	@Test
	void insertTargetFallsBackToAnyFreeSlot() {
		SimpleContainer full = new SimpleContainer(1);
		full.setItem(0, new ItemStack(Items.DIRT, 64));
		SimpleContainer empty = new SimpleContainer(9);
		assertEquals(1, Storage.insertTarget(List.of(full, empty), new ItemStack(Items.STONE, 5)));
	}

	@Test
	void insertTargetFindsNothingWhenEverythingIsFull() {
		SimpleContainer full = new SimpleContainer(1);
		full.setItem(0, new ItemStack(Items.STONE, 64));
		assertEquals(-1, Storage.insertTarget(List.of(full), new ItemStack(Items.STONE, 5)));
	}

	@Test
	void insertTargetSkipsShulkerBoxesForShulkerBoxes() {
		ShulkerBoxBlockEntity shulker = new ShulkerBoxBlockEntity(BlockPos.ZERO, Blocks.SHULKER_BOX.defaultBlockState());
		SimpleContainer chest = new SimpleContainer(9);
		assertEquals(1, Storage.insertTarget(List.<Container>of(shulker, chest), new ItemStack(Items.SHULKER_BOX)));
		assertEquals(0, Storage.insertTarget(List.<Container>of(shulker, chest), new ItemStack(Items.STONE)));
	}

	private static List<TripPlanner.Request> wanted(ItemStack prototype, int amount) {
		return new ArrayList<>(List.of(new TripPlanner.Request(prototype, amount, amount)));
	}

	private static int count(Container container, Item item) {
		return container.countItem(item);
	}
}
