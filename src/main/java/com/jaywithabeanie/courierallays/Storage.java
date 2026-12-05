package com.jaywithabeanie.courierallays;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;

/**
 * The containers around a courier's note block: chests (incl. trapped and copper), barrels and placed shulker boxes.
 */
public final class Storage {
	private static final int RESCAN_INTERVAL = 100;

	private final List<BlockPos> positions = new ArrayList<>();
	private BlockPos scannedAround;
	private long lastScan = Long.MIN_VALUE;

	public static boolean isStorage(BlockEntity blockEntity) {
		return blockEntity instanceof ChestBlockEntity
			|| blockEntity instanceof BarrelBlockEntity
			|| blockEntity instanceof ShulkerBoxBlockEntity;
	}

	/** Returns the containers near the note block, rescanning every few seconds. */
	public List<Container> containers(ServerLevel level, BlockPos noteBlock) {
		long now = level.getGameTime();
		if (!noteBlock.equals(scannedAround) || now - lastScan >= RESCAN_INTERVAL) {
			rescan(level, noteBlock);
			lastScan = now;
			scannedAround = noteBlock.immutable();
		}

		List<Container> result = new ArrayList<>(positions.size());
		for (BlockPos pos : positions) {
			if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof Container container && isStorage((BlockEntity) container)) {
				result.add(container);
			}
		}
		return result;
	}

	public void invalidate() {
		lastScan = Long.MIN_VALUE;
	}

	private void rescan(ServerLevel level, BlockPos center) {
		positions.clear();
		int r = CourierConfig.get().storageRadius;
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
			if (level.isLoaded(pos) && isStorage(level.getBlockEntity(pos))) {
				positions.add(pos.immutable());
			}
		}
	}

	/** One single-count stack per distinct item (item + components) in the containers. */
	public static List<ItemStack> stockIndex(List<Container> containers) {
		List<ItemStack> index = new ArrayList<>();
		for (Container container : containers) {
			for (int slot = 0; slot < container.getContainerSize(); slot++) {
				ItemStack stack = container.getItem(slot);
				if (!stack.isEmpty() && !indexContains(index, stack)) {
					index.add(stack.copyWithCount(1));
				}
			}
		}
		return index;
	}

	public static boolean indexContains(List<ItemStack> index, ItemStack stack) {
		for (ItemStack stocked : index) {
			if (ItemStack.isSameItemSameComponents(stocked, stack)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Moves up to {@code wanted} items matching the prototype from the containers into the bundle.
	 * @return how many items were moved
	 */
	public static int extractInto(List<Container> containers, ItemStack prototype, int wanted, BundleContents.Mutable cargo) {
		int moved = 0;
		for (Container container : containers) {
			boolean changed = false;
			for (int slot = 0; slot < container.getContainerSize() && moved < wanted; slot++) {
				ItemStack inSlot = container.getItem(slot);
				if (!ItemStack.isSameItemSameComponents(inSlot, prototype)) {
					continue;
				}
				int take = Math.min(inSlot.getCount(), wanted - moved);
				int inserted = cargo.tryInsert(inSlot.copyWithCount(take));
				if (inserted <= 0) {
					if (changed) {
						container.setChanged();
					}
					return moved;
				}
				inSlot.shrink(inserted);
				if (inSlot.isEmpty()) {
					container.setItem(slot, ItemStack.EMPTY);
				}
				moved += inserted;
				changed = true;
			}
			if (changed) {
				container.setChanged();
			}
			if (moved >= wanted) {
				break;
			}
		}
		return moved;
	}

	/**
	 * Puts the stack into the containers: first into containers that already hold this item, then into any free slot.
	 * The stack is shrunk by the amount stored; whatever is left could not be stored.
	 */
	public static void insert(List<Container> containers, ItemStack stack) {
		List<Container> holding = new ArrayList<>();
		List<Container> others = new ArrayList<>();
		for (Container container : containers) {
			if (!accepts(container, stack)) {
				continue;
			}
			(holdsItem(container, stack) ? holding : others).add(container);
		}

		for (Container container : holding) {
			insertInto(container, stack, true);
			if (stack.isEmpty()) {
				return;
			}
		}
		for (Container container : holding) {
			insertInto(container, stack, false);
			if (stack.isEmpty()) {
				return;
			}
		}
		for (Container container : others) {
			insertInto(container, stack, false);
			if (stack.isEmpty()) {
				return;
			}
		}
	}

	private static boolean accepts(Container container, ItemStack stack) {
		// Shulker boxes can't hold items that can't go inside container items (like other shulker boxes).
		return !(container instanceof ShulkerBoxBlockEntity) || stack.getItem().canFitInsideContainerItems();
	}

	private static boolean holdsItem(Container container, ItemStack stack) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			if (ItemStack.isSameItemSameComponents(container.getItem(slot), stack)) {
				return true;
			}
		}
		return false;
	}

	private static void insertInto(Container container, ItemStack stack, boolean mergeOnly) {
		boolean changed = false;
		int max = container.getMaxStackSize(stack);
		for (int slot = 0; slot < container.getContainerSize() && !stack.isEmpty(); slot++) {
			ItemStack inSlot = container.getItem(slot);
			if (inSlot.isEmpty()) {
				if (mergeOnly || !container.canPlaceItem(slot, stack)) {
					continue;
				}
				int amount = Math.min(max, stack.getCount());
				container.setItem(slot, stack.split(amount));
				changed = true;
			} else if (ItemStack.isSameItemSameComponents(inSlot, stack) && inSlot.getCount() < max) {
				int amount = Math.min(max - inSlot.getCount(), stack.getCount());
				inSlot.grow(amount);
				stack.shrink(amount);
				changed = true;
			}
		}
		if (changed) {
			container.setChanged();
		}
	}
}
