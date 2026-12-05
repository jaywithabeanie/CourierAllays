package com.jaywithabeanie.courierallays;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Util;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The courier behaviour of one allay. While the courier is "active" (holds a bundle, has a linked note block and its
 * player is in range), this replaces the vanilla allay brain. Otherwise the vanilla brain runs as usual.
 *
 * <p>The cargo is stored inside the bundle the allay holds, so the bundle's own capacity limits each trip. Decisions
 * about what to fetch live in {@link TripPlanner}; this class does the moving, picking up and throwing.
 *
 * <p>Speeds, distances and throwing copy the vanilla allay ({@code AllayAi}, {@code StayCloseToTarget},
 * {@code GoAndGiveItemsToTarget}), so a courier moves and delivers like any other allay.
 */
public final class CourierBrain {
	private enum Task { IDLE, COLLECT, FETCH, DELIVER, RETURN }

	// Vanilla allay values
	private static final float SPEED_IDLE = 1.0F;
	private static final float SPEED_RETRIEVE_ITEM = 1.75F;
	private static final float SPEED_DEPOSIT = 2.25F;
	private static final int FOLLOW_CLOSE_ENOUGH = 4;
	private static final int FOLLOW_TOO_FAR = 16;
	private static final double THROW_DISTANCE = 3.0;
	private static final Vec3 THROW_VELOCITY = new Vec3(0.2F, 0.3F, 0.2F);

	private static final int EVALUATE_INTERVAL = 10;
	private static final int TASK_TIMEOUT = 20 * 30;
	private static final double STORAGE_REACH = 3.0;
	/** Dropped items must be this old before a courier takes them, so the player gets the first chance. */
	private static final int MIN_ITEM_AGE = 60;

	private @Nullable GlobalPos home;
	private boolean active;

	private final Storage storage = new Storage();
	private Task task = Task.IDLE;
	private int taskTicks;
	private int evaluateCooldown;
	private int strollCooldown;
	private long tripPlannedAt = -1;
	private @Nullable Vec3 lastMoveTarget;
	private @Nullable UUID collectTarget;
	private List<TripPlanner.Request> trip = List.of();
	private @Nullable UUID reservedFor;
	/** Items fetched on the current trip: delivered even when the player isn't "low" on them any more. */
	private final List<ItemStack> fetchedForOwner = new ArrayList<>();
	/** Items the owner threw away themselves: always put back in storage, never handed back. */
	private final List<ItemStack> returnOnly = new ArrayList<>();
	/** Item entities this courier dropped itself because storage was full; never collect those again. */
	private final Set<UUID> ignoredItems = new HashSet<>();

	// ---------------------------------------------------------------- state

	public static boolean isCourier(Allay allay) {
		return allay.getMainHandItem().is(ItemTags.BUNDLES);
	}

	public @Nullable GlobalPos getHome() {
		return home;
	}

	public void setHome(@Nullable GlobalPos home) {
		this.home = home;
		storage.invalidate();
	}

	/** Whether the courier logic drives the allay this tick (the vanilla brain is skipped). */
	public boolean isActive() {
		return active;
	}

	/**
	 * Called when the allay hears a note block. Only a note block played by its own player links it, so redstone music
	 * or other players can't relink it by accident.
	 *
	 * @return whether the note block was accepted as the new home
	 */
	public boolean hearNoteBlock(Allay allay, BlockPos pos, @Nullable Entity source) {
		Optional<UUID> owner = allay.getBrain().getMemory(MemoryModuleType.LIKED_PLAYER);
		if (!(source instanceof Player player) || owner.isEmpty() || !owner.get().equals(player.getUUID())) {
			return false;
		}
		GlobalPos newHome = GlobalPos.of(allay.level().dimension(), pos.immutable());
		if (newHome.equals(home)) {
			return false;
		}
		setHome(newHome);
		return true;
	}

	// ---------------------------------------------------------------- tick

	public void tick(ServerLevel level, Allay allay) {
		ServerPlayer owner = findOwner(level, allay);
		boolean nowActive = owner != null && isCourier(allay) && hasValidHome(level) && ownerInRange(owner);
		if (!nowActive) {
			if (active) {
				reset(allay);
			}
			active = false;
			return;
		}

		if (!active) {
			// Taking over from the vanilla brain.
			allay.getBrain().eraseMemory(MemoryModuleType.LIKED_NOTEBLOCK_POSITION);
			allay.getBrain().eraseMemory(MemoryModuleType.LIKED_NOTEBLOCK_COOLDOWN_TICKS);
			allay.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			setTask(Task.IDLE);
		}
		active = true;

		if (++taskTicks > TASK_TIMEOUT) {
			reset(allay);
		}

		switch (task) {
			case IDLE -> idle(level, allay, owner);
			case COLLECT -> collect(level, allay, owner);
			case FETCH -> fetch(level, allay);
			case DELIVER -> deliver(level, allay, owner);
			case RETURN -> returnToStorage(level, allay);
		}
	}

	private @Nullable ServerPlayer findOwner(ServerLevel level, Allay allay) {
		Optional<UUID> liked = allay.getBrain().getMemory(MemoryModuleType.LIKED_PLAYER);
		if (liked.isPresent() && level.getEntity(liked.get()) instanceof ServerPlayer player && player.isAlive() && !player.isSpectator()) {
			return player;
		}
		return null;
	}

	private boolean hasValidHome(ServerLevel level) {
		if (home == null || !home.dimension().equals(level.dimension()) || !level.isLoaded(home.pos())) {
			return false;
		}
		if (!level.getBlockState(home.pos()).is(Blocks.NOTE_BLOCK)) {
			setHome(null); // the note block was removed: unlink
			return false;
		}
		return true;
	}

	private boolean ownerInRange(ServerPlayer owner) {
		double max = CourierConfig.get().maxDistance;
		return owner.distanceToSqr(Vec3.atCenterOf(home.pos())) <= max * max;
	}

	private void setTask(Task task) {
		this.task = task;
		this.taskTicks = 0;
		this.lastMoveTarget = null;
	}

	private void reset(Allay allay) {
		releaseReservations();
		trip = List.of();
		tripPlannedAt = -1;
		collectTarget = null;
		allay.getNavigation().stop();
		setTask(Task.IDLE);
	}

	// ---------------------------------------------------------------- tasks

	private void idle(ServerLevel level, Allay allay, ServerPlayer owner) {
		followOwner(allay, owner);
		if (--evaluateCooldown > 0) {
			return;
		}
		evaluateCooldown = EVALUATE_INTERVAL;

		BundleContents cargo = cargo(allay);
		forgetItemsNotInCargo(cargo);

		if (cargo.itemCopies().anyMatch(stack -> isDeliverable(owner, stack))) {
			setTask(Task.DELIVER);
			return;
		}

		List<Container> containers = storage.containers(level, home.pos());
		List<ItemStack> stock = Storage.stockIndex(containers);

		ItemEntity collectible = findCollectible(level, allay, owner, cargo, stock);
		if (collectible != null) {
			collectTarget = collectible.getUUID();
			setTask(Task.COLLECT);
			return;
		}

		if (!cargo.isEmpty()) {
			setTask(Task.RETURN);
			return;
		}

		planTrip(level, owner, stock);
	}

	/** Waits {@code batchDelayTicks} after the first low stack, then leaves with everything worth topping up. */
	private void planTrip(ServerLevel level, ServerPlayer owner, List<ItemStack> stock) {
		CourierConfig config = CourierConfig.get();
		long now = level.getGameTime();
		List<ItemStack> totals = TripPlanner.totals(inventorySlots(owner));
		var eligible = eligibility(owner, stock, now);

		if (tripPlannedAt < 0) {
			if (TripPlanner.anyLow(totals, eligible, config.refillThreshold)) {
				tripPlannedAt = now;
			}
			return;
		}
		if (now - tripPlannedAt < config.batchDelayTicks) {
			return;
		}

		tripPlannedAt = -1;
		List<TripPlanner.Request> planned = TripPlanner.allocate(
			TripPlanner.candidates(totals, eligible, config.topUpThreshold), TripPlanner.BUNDLE_UNITS
		);
		if (planned.isEmpty()) {
			return;
		}
		trip = planned;
		reservedFor = owner.getUUID();
		for (TripPlanner.Request request : planned) {
			Reservations.reserve(owner.getUUID(), request.prototype().getItem(), now);
		}
		setTask(Task.FETCH);
	}

	private java.util.function.Predicate<ItemStack> eligibility(ServerPlayer owner, List<ItemStack> stock, long now) {
		return stack -> Storage.indexContains(stock, stack)
			&& !Reservations.isReserved(owner.getUUID(), stack.getItem(), now)
			&& hasRoomFor(owner, stack);
	}

	private void collect(ServerLevel level, Allay allay, ServerPlayer owner) {
		if (collectTarget == null || !(level.getEntity(collectTarget) instanceof ItemEntity item) || !item.isAlive()) {
			collectTarget = null;
			setTask(Task.IDLE);
			return;
		}

		moveTo(allay, item.position(), SPEED_RETRIEVE_ITEM);
		// Same reach as vanilla mob pickup: the allay's box grown by 1 block.
		if (!allay.getBoundingBox().inflate(1.0).intersects(item.getBoundingBox())) {
			return;
		}

		ItemStack remaining = item.getItem().copy();
		ItemStack prototype = remaining.copyWithCount(1);
		boolean thrownByOwner = item.getOwner() instanceof Player thrower && thrower.getUUID().equals(owner.getUUID());
		BundleContents.Mutable cargo = cargo(allay).asMutable();
		int inserted = cargo.tryInsert(remaining);
		if (inserted > 0) {
			setCargo(allay, cargo);
			allay.take(item, inserted);
			if (remaining.isEmpty()) {
				item.discard();
			} else {
				item.setItem(remaining);
			}
			if (thrownByOwner && !Storage.indexContains(returnOnly, prototype)) {
				returnOnly.add(prototype);
			}
		}

		collectTarget = null;
		evaluateCooldown = 0; // decide straight away: collect more, deliver or return
		setTask(Task.IDLE);
	}

	private void fetch(ServerLevel level, Allay allay) {
		Vec3 target = Vec3.atCenterOf(home.pos().above());
		moveTo(allay, target, SPEED_DEPOSIT);
		if (allay.position().distanceTo(target) > STORAGE_REACH) {
			return;
		}

		List<Container> containers = storage.containers(level, home.pos());
		BundleContents.Mutable cargo = cargo(allay).asMutable();
		int moved = 0;
		for (TripPlanner.Request request : trip) {
			int got = Storage.extractInto(containers, request.prototype(), request.amount(), cargo);
			if (got > 0 && !Storage.indexContains(fetchedForOwner, request.prototype())) {
				fetchedForOwner.add(request.prototype());
			}
			moved += got;
		}
		setCargo(allay, cargo);
		if (moved > 0) {
			level.playSound(null, allay, SoundEvents.BUNDLE_INSERT, SoundSource.NEUTRAL, 0.8F, 1.0F);
		}

		releaseReservations();
		trip = List.of();
		setTask(moved > 0 ? Task.DELIVER : Task.IDLE);
	}

	/** Like vanilla: fly to the player, and once within 3 blocks (eye to eye) throw one item per tick. */
	private void deliver(ServerLevel level, Allay allay, ServerPlayer owner) {
		Vec3 eye = owner.getEyePosition();
		allay.getLookControl().setLookAt(owner);
		if (eye.distanceTo(allay.getEyePosition()) >= THROW_DISTANCE) {
			moveTo(allay, eye, SPEED_DEPOSIT);
			return;
		}
		allay.getNavigation().stop();

		BundleContents.Mutable cargo = cargo(allay).asMutable();
		List<ItemStack> items = new ArrayList<>();
		ItemStack next;
		while ((next = cargo.removeOne()) != null) {
			items.add(next);
		}

		ItemStack thrown = null;
		for (ItemStack stack : items) {
			if (thrown == null && isDeliverable(owner, stack)) {
				thrown = stack.split(1);
			}
		}
		for (ItemStack stack : items) {
			if (!stack.isEmpty()) {
				cargo.tryInsert(stack);
			}
		}
		setCargo(allay, cargo);

		if (thrown == null) {
			evaluateCooldown = 0;
			setTask(Task.IDLE);
			return;
		}
		throwTo(level, allay, owner, thrown);
	}

	private void returnToStorage(ServerLevel level, Allay allay) {
		Vec3 target = Vec3.atCenterOf(home.pos().above());
		moveTo(allay, target, SPEED_DEPOSIT);
		if (allay.position().distanceTo(target) > STORAGE_REACH) {
			return;
		}

		List<Container> containers = storage.containers(level, home.pos());
		for (ItemStack stack : cargo(allay).itemCopies().toList()) {
			Storage.insert(containers, stack);
			if (!stack.isEmpty()) {
				// Storage is full: leave it at the note block, and never pick this one up again.
				ItemEntity dropped = new ItemEntity(level, target.x, target.y, target.z, stack);
				dropped.setDefaultPickUpDelay();
				level.addFreshEntity(dropped);
				ignoredItems.add(dropped.getUUID());
			}
		}
		setCargo(allay, new BundleContents.Mutable());
		returnOnly.clear();
		fetchedForOwner.clear();
		pruneIgnoredItems(level);
		level.playSound(null, allay, SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.NEUTRAL, 0.8F, 1.0F);
		setTask(Task.IDLE);
	}

	// ---------------------------------------------------------------- decisions

	private static List<ItemStack> inventorySlots(Player player) {
		Inventory inventory = player.getInventory();
		List<ItemStack> slots = new ArrayList<>(inventory.getNonEquipmentItems());
		slots.add(inventory.getItem(Inventory.SLOT_OFFHAND));
		return slots;
	}

	private static int countOf(Player player, ItemStack prototype) {
		int count = 0;
		for (ItemStack stack : inventorySlots(player)) {
			if (ItemStack.isSameItemSameComponents(stack, prototype)) {
				count += stack.getCount();
			}
		}
		return count;
	}

	private static boolean hasRoomFor(Player owner, ItemStack stack) {
		Inventory inventory = owner.getInventory();
		return inventory.getSlotWithRemainingSpace(stack) != -1 || inventory.getFreeSlot() != -1;
	}

	/**
	 * Whether a cargo item should go to the player: never items they threw away; always items fetched for them;
	 * otherwise only when they're below the top-up threshold. Never when their inventory has no room.
	 */
	private boolean isDeliverable(ServerPlayer owner, ItemStack stack) {
		if (Storage.indexContains(returnOnly, stack) || !hasRoomFor(owner, stack)) {
			return false;
		}
		if (Storage.indexContains(fetchedForOwner, stack)) {
			return true;
		}
		return countOf(owner, stack) < TripPlanner.scaledThreshold(stack, CourierConfig.get().topUpThreshold);
	}

	private void forgetItemsNotInCargo(BundleContents cargo) {
		List<ItemStack> inCargo = cargo.itemCopies().toList();
		fetchedForOwner.removeIf(prototype -> !Storage.indexContains(inCargo, prototype));
		returnOnly.removeIf(prototype -> !Storage.indexContains(inCargo, prototype));
	}

	private @Nullable ItemEntity findCollectible(ServerLevel level, Allay allay, ServerPlayer owner, BundleContents cargo, List<ItemStack> stock) {
		int freeUnits = TripPlanner.freeUnits(cargo);
		if (freeUnits <= 0) {
			return null;
		}
		int radius = CourierConfig.get().collectRadius;
		List<ItemEntity> items = level.getEntitiesOfClass(
			ItemEntity.class, owner.getBoundingBox().inflate(radius), item -> isCollectible(item, owner, freeUnits, stock)
		);
		return items.stream().min(Comparator.comparingDouble(allay::distanceToSqr)).orElse(null);
	}

	/**
	 * Only items the storage already stocks are collected; anything else is junk and is left to the player or to
	 * despawn. Items thrown by other players are left alone, so trading by tossing items still works.
	 */
	private boolean isCollectible(ItemEntity item, ServerPlayer owner, int freeUnits, List<ItemStack> stock) {
		if (!item.isAlive() || item.getAge() < MIN_ITEM_AGE || ignoredItems.contains(item.getUUID())) {
			return false;
		}
		ItemStack stack = item.getItem();
		int units = TripPlanner.unitsPerItem(stack);
		if (units <= 0 || units > freeUnits || !Storage.indexContains(stock, stack)) {
			return false;
		}
		Entity thrower = item.getOwner();
		return !(thrower instanceof Player player) || player.getUUID().equals(owner.getUUID());
	}

	// ---------------------------------------------------------------- movement and throwing

	/**
	 * Like vanilla: stay put while within 16 blocks of the player, drifting around slowly; only when further away fly
	 * back to within 4 blocks at deposit speed.
	 */
	private void followOwner(Allay allay, ServerPlayer owner) {
		Vec3 ownerPos = owner.position();
		if (allay.position().distanceTo(ownerPos) > FOLLOW_TOO_FAR) {
			allay.getLookControl().setLookAt(owner);
			moveTo(allay, ownerPos.add(0.0, 1.0, 0.0), SPEED_DEPOSIT);
			strollCooldown = 0;
			return;
		}
		if (task == Task.IDLE && allay.getNavigation().isDone() && --strollCooldown <= 0) {
			strollCooldown = 60 + allay.getRandom().nextInt(60);
			var random = allay.getRandom();
			Vec3 spot = ownerPos.add(
				random.nextInt(2 * FOLLOW_CLOSE_ENOUGH + 1) - FOLLOW_CLOSE_ENOUGH,
				1 + random.nextInt(3),
				random.nextInt(2 * FOLLOW_CLOSE_ENOUGH + 1) - FOLLOW_CLOSE_ENOUGH
			);
			allay.getNavigation().moveTo(spot.x, spot.y, spot.z, SPEED_IDLE);
		}
	}

	/** Paths to the target, but only re-paths when the target moved or the previous path ended. */
	private void moveTo(Allay allay, Vec3 target, float speed) {
		boolean targetMoved = lastMoveTarget == null || lastMoveTarget.distanceToSqr(target) > 1.0;
		if (targetMoved || allay.getNavigation().isDone()) {
			allay.getNavigation().moveTo(target.x, target.y, target.z, speed);
			lastMoveTarget = target;
		}
	}

	/** Same as vanilla allay throwing (aimed just above the eyes), but only the owner can pick the item up. */
	private static void throwTo(ServerLevel level, Allay allay, ServerPlayer owner, ItemStack stack) {
		Vec3 target = owner.getEyePosition().add(0.0, 1.0, 0.0);
		ItemEntity item = new ItemEntity(level, allay.getX(), allay.getEyeY() - 0.2F, allay.getZ(), stack);
		item.setThrower(allay);
		item.setDeltaMovement(target.subtract(allay.position()).normalize().multiply(THROW_VELOCITY));
		item.setDefaultPickUpDelay();
		item.setTarget(owner.getUUID());
		level.addFreshEntity(item);
		if (level.getGameTime() % 7L == 0L && level.getRandom().nextDouble() < 0.9) {
			float pitch = Util.getRandom(Allay.THROW_SOUND_PITCHES, level.getRandom());
			level.playSound(null, allay, SoundEvents.ALLAY_THROW, SoundSource.NEUTRAL, 1.0F, pitch);
		}
	}

	private static BundleContents cargo(Allay allay) {
		return allay.getMainHandItem().getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
	}

	private static void setCargo(Allay allay, BundleContents.Mutable cargo) {
		allay.getMainHandItem().set(DataComponents.BUNDLE_CONTENTS, cargo.toImmutable());
	}

	private void pruneIgnoredItems(ServerLevel level) {
		Iterator<UUID> it = ignoredItems.iterator();
		while (it.hasNext()) {
			if (level.getEntity(it.next()) == null) {
				it.remove();
			}
		}
	}

	private void releaseReservations() {
		if (reservedFor != null) {
			for (TripPlanner.Request request : trip) {
				Reservations.release(reservedFor, request.prototype().getItem());
			}
			reservedFor = null;
		}
	}
}
