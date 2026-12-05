package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
	void insertPrefersContainersThatAlreadyHoldTheItem() {
		SimpleContainer empty = new SimpleContainer(9);
		SimpleContainer holding = new SimpleContainer(9);
		holding.setItem(4, new ItemStack(Items.STONE, 10));

		ItemStack stack = new ItemStack(Items.STONE, 20);
		Storage.insert(List.of(empty, holding), stack);

		assertTrue(stack.isEmpty());
		assertTrue(empty.isEmpty(), "the first, empty container must stay untouched");
		assertEquals(30, count(holding, Items.STONE));
	}

	@Test
	void insertFillsFreeSlotsOfHoldingContainerBeforeOthers() {
		SimpleContainer other = new SimpleContainer(9);
		SimpleContainer holding = new SimpleContainer(2);
		holding.setItem(0, new ItemStack(Items.STONE, 60));

		ItemStack stack = new ItemStack(Items.STONE, 64);
		ItemStack more = new ItemStack(Items.STONE, 6);
		Storage.insert(List.of(other, holding), stack);
		Storage.insert(List.of(other, holding), more);

		assertEquals(128, count(holding, Items.STONE), "the holding container is filled completely first");
		assertEquals(2, count(other, Items.STONE), "only the overflow goes elsewhere");
	}

	@Test
	void insertFallsBackToAnyFreeSlot() {
		SimpleContainer container = new SimpleContainer(9);
		container.setItem(0, new ItemStack(Items.DIRT, 64));
		ItemStack stack = new ItemStack(Items.STONE, 5);
		Storage.insert(List.of(container), stack);
		assertTrue(stack.isEmpty());
		assertEquals(5, count(container, Items.STONE));
	}

	@Test
	void insertLeavesWhatDoesNotFit() {
		SimpleContainer container = new SimpleContainer(1);
		container.setItem(0, new ItemStack(Items.STONE, 60));
		ItemStack stack = new ItemStack(Items.STONE, 10);
		Storage.insert(List.of(container), stack);
		assertEquals(6, stack.getCount());
		assertEquals(64, count(container, Items.STONE));
	}

	@Test
	void shulkerBoxesNeverReceiveShulkerBoxes() {
		ShulkerBoxBlockEntity shulker = new ShulkerBoxBlockEntity(BlockPos.ZERO, Blocks.SHULKER_BOX.defaultBlockState());
		ItemStack box = new ItemStack(Items.SHULKER_BOX);
		Storage.insert(List.of(shulker), box);
		assertEquals(1, box.getCount());
		assertTrue(shulker.isEmpty());

		ItemStack stone = new ItemStack(Items.STONE, 3);
		Storage.insert(List.of(shulker), stone);
		assertTrue(stone.isEmpty(), "normal items still go into shulker boxes");
	}

	@Test
	void extractMovesTheWantedAmountIntoTheBundle() {
		SimpleContainer a = new SimpleContainer(3);
		SimpleContainer b = new SimpleContainer(3);
		a.setItem(0, new ItemStack(Items.STONE, 10));
		b.setItem(1, new ItemStack(Items.STONE, 64));
		b.setItem(2, new ItemStack(Items.DIRT, 64));

		BundleContents.Mutable cargo = new BundleContents.Mutable();
		int moved = Storage.extractInto(List.of(a, b), new ItemStack(Items.STONE), 30, cargo);

		assertEquals(30, moved);
		assertEquals(0, count(a, Items.STONE));
		assertEquals(44, count(b, Items.STONE));
		assertEquals(64, count(b, Items.DIRT), "other items are untouched");
		assertEquals(30, cargo.toImmutable().itemCopies().mapToInt(ItemStack::getCount).sum());
	}

	@Test
	void extractStopsWhenTheBundleIsFull() {
		SimpleContainer container = new SimpleContainer(3);
		container.setItem(0, new ItemStack(Items.ENDER_PEARL, 16));
		BundleContents.Mutable cargo = new BundleContents.Mutable();
		cargo.tryInsert(new ItemStack(Items.STONE, 60)); // 4 units left: one pearl

		int moved = Storage.extractInto(List.of(container), new ItemStack(Items.ENDER_PEARL), 16, cargo);

		assertEquals(1, moved);
		assertEquals(15, count(container, Items.ENDER_PEARL));
	}

	@Test
	void extractFindsNothingForMissingItems() {
		SimpleContainer container = new SimpleContainer(3);
		container.setItem(0, new ItemStack(Items.DIRT, 5));
		assertEquals(0, Storage.extractInto(List.of(container), new ItemStack(Items.STONE), 10, new BundleContents.Mutable()));
	}

	@Test
	void stockIndexListsEachItemOnce() {
		SimpleContainer a = new SimpleContainer(3);
		SimpleContainer b = new SimpleContainer(3);
		a.setItem(0, new ItemStack(Items.STONE, 5));
		a.setItem(1, new ItemStack(Items.STONE, 5));
		b.setItem(0, new ItemStack(Items.DIRT, 1));

		List<ItemStack> index = Storage.stockIndex(List.<Container>of(a, b));

		assertEquals(2, index.size());
		assertTrue(Storage.indexContains(index, new ItemStack(Items.STONE, 32)));
		assertTrue(Storage.indexContains(index, new ItemStack(Items.DIRT)));
		assertFalse(Storage.indexContains(index, new ItemStack(Items.COBBLESTONE)));
	}

	private static int count(Container container, Item item) {
		return container.countItem(item);
	}
}
