package com.jaywithabeanie.courierallays;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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
 * plus the optional drop-off container on top of the note block.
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
	 * container on top of the note block ({@link #dropBox}) is never part of the storage.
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
	 * The storage container directly on top of the note block, if any: the courier's drop-off. It never takes items
	 * out of it, but stores everything it doesn't hand to its player there.
	 */
	public static @Nullable Spot dropBox(ServerLevel level, BlockPos noteBlock) {
		BlockPos above = noteBlock.above();
		return level.isLoaded(above) ? spotAt(level, above) : null;
	}

	/** Both halves of the drop-off (one position for a single container, none without a drop-off). */
	private static List<BlockPos> dropBoxHalves(ServerLevel level, BlockPos noteBlock) {
		BlockPos above = noteBlock.above();
		if (!level.isLoaded(above) || !isStorage(level.getBlockEntity(above))) {
			return List.of();
		}
		BlockState state = level.getBlockState(above);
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
	 * Which container a stack should be brought to, the way a player would: a container that can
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

	public static boolean indexContains(List<ItemStack> index, ItemStack stack) {
		for (ItemStack stocked : index) {
			if (ItemStack.isSameItemSameComponents(stocked, stack)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Takes from one slot, like a player clicking it: the first slot (in slot order) holding an item that's still
	 * wanted, up to the amount still wanted of it. The request's amount is lowered by what was taken.
	 *
	 * @return what was taken, or an empty stack when no slot holds anything wanted that fits in the bundle
	 */
	public static ItemStack takeOneSlot(Container container, List<TripPlanner.Request> wanted, BundleContents.Mutable cargo) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack inSlot = container.getItem(slot);
			if (inSlot.isEmpty()) {
				continue;
			}
			for (int i = 0; i < wanted.size(); i++) {
				TripPlanner.Request request = wanted.get(i);
				if (request.amount() <= 0 || !ItemStack.isSameItemSameComponents(inSlot, request.prototype())) {
					continue;
				}
				ItemStack taken = inSlot.copyWithCount(Math.min(inSlot.getCount(), request.amount()));
				int inserted = cargo.tryInsert(taken.copy());
				if (inserted <= 0) {
					break; // doesn't fit in the bundle: try another slot
				}
				inSlot.shrink(inserted);
				if (inSlot.isEmpty()) {
					container.setItem(slot, ItemStack.EMPTY);
				}
				container.setChanged();
				wanted.set(i, request.withAmount(request.amount() - inserted));
				return taken.copyWithCount(inserted);
			}
		}
		return ItemStack.EMPTY;
	}

	/**
	 * Puts as much of the stack as one slot takes into the container, like a player placing it: onto a stack of the
	 * same item that has room, otherwise into the first free slot. The stack is shrunk by the amount stored.
	 *
	 * @return how many items were stored
	 */
	public static int insertOneSlot(Container container, ItemStack stack) {
		if (stack.isEmpty() || !accepts(container, stack)) {
			return 0;
		}
		int max = Math.min(container.getMaxStackSize(stack), stack.getMaxStackSize());
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack inSlot = container.getItem(slot);
			if (ItemStack.isSameItemSameComponents(inSlot, stack) && inSlot.getCount() < max) {
				int amount = Math.min(max - inSlot.getCount(), stack.getCount());
				inSlot.grow(amount);
				stack.shrink(amount);
				container.setChanged();
				return amount;
			}
		}
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			if (container.getItem(slot).isEmpty() && container.canPlaceItem(slot, stack)) {
				int amount = Math.min(max, stack.getCount());
				container.setItem(slot, stack.split(amount));
				container.setChanged();
				return amount;
			}
		}
		return 0;
	}

	private static boolean accepts(Container container, ItemStack stack) {
		// Shulker boxes can't hold items that can't go inside container items (like other shulker boxes).
		return !(container instanceof ShulkerBoxBlockEntity) || stack.getItem().canFitInsideContainerItems();
	}
}
