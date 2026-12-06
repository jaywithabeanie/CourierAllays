package com.jaywithabeanie.courierallays;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.jspecify.annotations.Nullable;

/**
 * The containers around a courier's note block: chests (incl. trapped and copper), barrels and placed shulker boxes,
 * plus the optional drop-off copper chest on top of the note block.
 */
public final class Storage {
	private static final int RESCAN_INTERVAL = 100;

	private final List<BlockPos> positions = new ArrayList<>();
	private BlockPos scannedAround;
	private long lastScan = Long.MIN_VALUE;

	/** One container the courier can fly to and open. A double chest is one spot (at one of its halves). */
	public record Spot(BlockPos pos, Container container) {
	}

	public static boolean isStorage(@Nullable BlockEntity blockEntity) {
		return blockEntity instanceof ChestBlockEntity
			|| blockEntity instanceof BarrelBlockEntity
			|| blockEntity instanceof ShulkerBoxBlockEntity;
	}

	/**
	 * The containers near the note block, rescanning every few seconds. Double chests are combined into one container,
	 * and chests that can't be opened (a block or cat on top) are skipped, like the copper golem does. The drop-off
	 * copper chest on top of the note block ({@link #dropBox}) is never part of the storage.
	 */
	public List<Spot> spots(ServerLevel level, BlockPos noteBlock) {
		long now = level.getGameTime();
		if (!noteBlock.equals(scannedAround) || now - lastScan >= RESCAN_INTERVAL) {
			rescan(level, noteBlock);
			lastScan = now;
			scannedAround = noteBlock.immutable();
		}

		List<Spot> result = new ArrayList<>(positions.size());
		Set<BlockPos> covered = new HashSet<>(dropBoxHalves(level, noteBlock));
		for (BlockPos pos : positions) {
			if (covered.contains(pos) || !level.isLoaded(pos)) {
				continue;
			}
			Spot spot = spotAt(level, pos);
			if (spot == null) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
				covered.add(ChestBlock.getConnectedBlockPos(pos, state));
			}
			result.add(spot);
		}
		return result;
	}

	/**
	 * The copper chest directly on top of the note block, if any: the courier's drop-off chest. It never takes items
	 * out of it, but stores everything it doesn't hand to its player there.
	 */
	public static @Nullable Spot dropBox(ServerLevel level, BlockPos noteBlock) {
		BlockPos above = noteBlock.above();
		if (!level.isLoaded(above) || !level.getBlockState(above).is(BlockTags.COPPER_CHESTS)) {
			return null;
		}
		return spotAt(level, above);
	}

	/** Both halves of the drop-off chest (one position for a single chest, none without a drop-off chest). */
	private static List<BlockPos> dropBoxHalves(ServerLevel level, BlockPos noteBlock) {
		BlockPos above = noteBlock.above();
		if (!level.isLoaded(above)) {
			return List.of();
		}
		BlockState state = level.getBlockState(above);
		if (!state.is(BlockTags.COPPER_CHESTS)) {
			return List.of();
		}
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			return List.of(above, ChestBlock.getConnectedBlockPos(above, state));
		}
		return List.of(above);
	}

	/** The container at this position (a whole double chest for either half), or null if there's none to open. */
	private static @Nullable Spot spotAt(ServerLevel level, BlockPos pos) {
		BlockEntity blockEntity = level.getBlockEntity(pos);
		if (!isStorage(blockEntity)) {
			return null;
		}
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock chestBlock) {
			Container combined = ChestBlock.getContainer(chestBlock, state, level, pos, false);
			return combined == null ? null : new Spot(pos.immutable(), combined);
		}
		return new Spot(pos.immutable(), (Container) blockEntity);
	}

	public static List<Container> containersOf(List<Spot> spots) {
		List<Container> containers = new ArrayList<>(spots.size());
		for (Spot spot : spots) {
			containers.add(spot.container());
		}
		return containers;
	}

	/**
	 * Which container a stack should be brought to, using the same order as {@link #insert}: a container that can
	 * merge it into a stack of the same item, then a free slot in a container that holds the item, then any free slot.
	 *
	 * @return the container's index, or -1 when no container can take any of it
	 */
	public static int insertTarget(List<Container> containers, ItemStack stack) {
		int holdingWithFreeSlot = -1;
		int anyFreeSlot = -1;
		for (int i = 0; i < containers.size(); i++) {
			Container container = containers.get(i);
			if (!accepts(container, stack)) {
				continue;
			}
			int max = container.getMaxStackSize(stack);
			boolean holds = false;
			boolean canMerge = false;
			boolean freeSlot = false;
			for (int slot = 0; slot < container.getContainerSize(); slot++) {
				ItemStack inSlot = container.getItem(slot);
				if (inSlot.isEmpty()) {
					freeSlot |= container.canPlaceItem(slot, stack);
				} else if (ItemStack.isSameItemSameComponents(inSlot, stack)) {
					holds = true;
					canMerge |= inSlot.getCount() < Math.min(max, inSlot.getMaxStackSize());
				}
			}
			if (canMerge) {
				return i;
			}
			if (holds && freeSlot && holdingWithFreeSlot < 0) {
				holdingWithFreeSlot = i;
			}
			if (freeSlot && anyFreeSlot < 0) {
				anyFreeSlot = i;
			}
		}
		return holdingWithFreeSlot >= 0 ? holdingWithFreeSlot : anyFreeSlot;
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
