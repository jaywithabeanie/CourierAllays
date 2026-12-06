package com.jaywithabeanie.courierallays;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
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
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The courier behaviour of one allay. While the courier is "active" (holds a bundle, has a linked note block and its
 * player is in range), this replaces the vanilla allay brain. Otherwise the vanilla brain runs as usual.
 *
 * <p>The player hands the courier one item ({@link #offer}), which becomes its {@link Order}; one at a time. After
 * holding the item up for a moment the courier searches the storage for more of it, opening containers in random order
 * without any memory of earlier trips, and takes them slot by slot like a player. It brings the player up to one stack. The cargo is
 * stored inside the bundle the allay holds, so the bundle's own capacity limits each trip.
 *
 * <p>With a storage container on top of the note block (the drop-off), the courier also tidies up: when it has no
 * order, it picks up dropped items it can see and brings them there. Leftovers from orders go there too, since it
 * doesn't remember where they came from.
 *
 * <p>Speeds, distances, throwing and item pickup copy the vanilla allay ({@code AllayAi}, {@code StayCloseToTarget},
 * {@code GoAndGiveItemsToTarget}, {@code NearestItemSensor}, {@code GoToWantedItem}), so a courier moves like any
 * other allay.
 */
public final class CourierBrain {
	private enum Task { IDLE, WAIT, FETCH, DELIVER, COLLECT, STORE }

	/**
	 * What happened to a hand-in. {@code REFUSED}: the courier won't take this item (it plays the bundle's "doesn't fit"
	 * sound); {@code IGNORED}: it isn't taking orders from this player right now (silent, vanilla behaviour).
	 */
	public enum Offer { TAKEN, REFUSED, IGNORED }

	/**
	 * An item the player asked for. {@code budget} is how many the player may still get in total (the sample in the
	 * bundle included), so they never end up with more than one stack. {@code exhausted}: a search found no more.
	 * {@code retries}: how often the courier picked up items the player didn't take, to bring them again.
	 */
	public record Order(ItemStack prototype, int budget, boolean exhausted, int retries) {
		public static final Codec<Order> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			ItemStack.CODEC.fieldOf("item").forGetter(Order::prototype),
			Codec.INT.fieldOf("budget").forGetter(Order::budget),
			Codec.BOOL.optionalFieldOf("exhausted", false).forGetter(Order::exhausted),
			Codec.INT.optionalFieldOf("retries", 0).forGetter(Order::retries)
		).apply(instance, Order::new));

		public Order(ItemStack prototype, int budget) {
			this(prototype, budget, false, 0);
		}

		Order withBudget(int newBudget) {
			return new Order(prototype, newBudget, exhausted, retries);
		}

		Order asExhausted() {
			return new Order(prototype, budget, true, retries);
		}

		Order retried() {
			return new Order(prototype, budget, exhausted, retries + 1);
		}
	}

	// Vanilla allay values
	private static final float SPEED_IDLE = 1.0F;
	private static final float SPEED_RETRIEVE_ITEM = 1.75F;
	private static final float SPEED_DEPOSIT = 2.25F;
	private static final int FOLLOW_CLOSE_ENOUGH = 4;
	private static final int FOLLOW_TOO_FAR = 16;
	private static final double THROW_DISTANCE = 3.0;
	private static final double SEE_ITEMS_XZ = 32.0;
	private static final double SEE_ITEMS_Y = 16.0;
	private static final int ITEM_PICKUP_COOLDOWN = 60;
	/** How often the courier picks up items the player didn't take and brings them again, before giving up. */
	public static final int MAX_RETRIES = 2;

	private static final int EVALUATE_INTERVAL = 10;
	private static final int TASK_TIMEOUT = 20 * 30;
	/** How long a handed item is held up before it goes into the bundle (visually). */
	private static final int SHOW_ITEM_TICKS = 20;
	private static final double HOME_REACH = 3.0;

	// Container visits (the copper golem opens a container for 60 ticks; an allay is quicker)
	public static final double CONTAINER_INTERACTION_RANGE = 3.0;
	private static final double CONTAINER_REACH = 2.0;
	/** Ticks after opening before the first slot is moved, as if looking inside. */
	private static final int TRANSFER_TICK = 10;
	/** Ticks between slots, like a player clicking one slot after another. */
	private static final int SLOT_INTERVAL = 5;
	/** Ticks the container stays open after the last slot. */
	private static final int CLOSE_DELAY = 10;
	private static final int MAX_TRAVEL_TICKS = 20 * 10;

	private @Nullable GlobalPos home;
	private boolean active;

	private final Storage storage = new Storage();
	private @Nullable Order order;
	private Task task = Task.IDLE;
	private int taskTicks;
	private int evaluateCooldown;
	private int strollCooldown;
	private int pickupCooldown;
	private int shownTicks;
	private @Nullable Vec3 lastMoveTarget;
	private @Nullable UUID collectTarget;

	private @Nullable BlockPos visitPos;
	private Storage.@Nullable Spot currentSpot;
	private int visitTicks;
	/** The visit tick on which the open container is closed again; 0 while still moving items. */
	private int closeAt;
	/** What this fetch visit may still take from the open container, per order; null until the first slot. */
	private @Nullable List<TripPlanner.Request> visitPlan;
	private int travelTicks;
	private @Nullable BlockPos openPos;
	private @Nullable Container openContainer;
	private boolean dropAtHome;
	/**
	 * Containers already searched for the open order: the courier came away still wanting more, with room in the
	 * bundle, so none of the item is left in them. Each container is searched at most once per order.
	 */
	private final Set<BlockPos> searched = new HashSet<>();
	/** Containers this courier couldn't reach during the current task. */
	private final Set<BlockPos> unreachable = new HashSet<>();
	/** Item entities this courier dropped itself because storage was full; never collect those again. */
	private final Set<UUID> ignoredItems = new HashSet<>();
	/** Items thrown to the player for an open order; picked up again and brought back if the player leaves them. */
	private final Set<UUID> thrownItems = new HashSet<>();
	/** Whether the missed items are being picked up again right now (one retry round). */
	private boolean retrying;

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

	/** The open order as a list (empty or one), the way it is saved. */
	public List<Order> getOrders() {
		return order == null ? List.of() : List.of(order);
	}

	/** Loads the saved order; older saves could hold several, only the first is kept. */
	public void setOrders(List<Order> loaded) {
		order = loaded.isEmpty() ? null : loaded.get(0);
	}

	/** A short description of what the courier is doing, for debugging and test failure messages. */
	public String describe() {
		return "task=" + task + " active=" + active + " visit=" + visitPos + " visitTicks=" + visitTicks
			+ " order=" + order + " dropAtHome=" + dropAtHome;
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

	// ---------------------------------------------------------------- ordering

	/**
	 * The player hands the courier an item: one goes into the bundle as a sample, the courier holds it up for a moment
	 * and then fetches more of it. It takes one order at a time.
	 */
	public Offer offer(Allay allay, Player player, ItemStack held) {
		if (!(allay.level() instanceof ServerLevel level) || !(player instanceof ServerPlayer owner)
			|| findOwner(level, allay) != owner || !isCourier(allay) || !hasValidHome(level) || !ownerInRange(owner)
			|| (order == null && task == Task.STORE)) {
			return Offer.IGNORED; // not taking orders from this player now (or busy tidying up)
		}
		int units = TripPlanner.unitsPerItem(held);
		BundleContents.Mutable cargo = cargo(allay).asMutable();
		if (order != null || units <= 0 || TripPlanner.freeUnits(cargo.toImmutable()) < units
			|| countOf(owner, held) >= held.getMaxStackSize()) {
			level.playSound(null, allay, SoundEvents.BUNDLE_INSERT_FAIL, SoundSource.NEUTRAL, 1.0F, 1.0F);
			return Offer.REFUSED;
		}
		int have = countOf(owner, held);

		ItemStack sample = held.copyWithCount(1);
		cargo.tryInsert(sample.copy());
		setCargo(allay, cargo);
		held.consume(1, player);
		// Everything they'll get counts, the sample included: up to one stack after giving one away.
		order = new Order(sample, sample.getMaxStackSize() - (have - 1));

		level.playSound(null, allay, SoundEvents.ALLAY_ITEM_GIVEN, SoundSource.NEUTRAL, 2.0F, 1.0F);
		((CourierHolder) allay).courierAllays$setShownItem(sample.copy());
		shownTicks = SHOW_ITEM_TICKS;
		collectTarget = null;
		allay.getNavigation().stop();
		setTask(Task.WAIT);
		return Offer.TAKEN;
	}

	/** Stops holding up the handed item and shows the bundle again, as if it just put the item in. */
	private void putAwayShownItem(ServerLevel level, Allay allay) {
		shownTicks = 0;
		((CourierHolder) allay).courierAllays$setShownItem(ItemStack.EMPTY);
		if (isCourier(allay)) {
			level.playSound(null, allay, SoundEvents.BUNDLE_INSERT, SoundSource.NEUTRAL, 0.8F, 1.0F);
		}
	}

	private boolean isOrdered(ItemStack stack) {
		return order != null && ItemStack.isSameItemSameComponents(order.prototype(), stack);
	}

	/** How many more of an order to fetch: up to its budget and one stack, minus what's already in the bundle. */
	private int stillWanted(Order order, ServerPlayer owner, BundleContents cargo) {
		if (order.exhausted()) {
			return 0;
		}
		int room = order.prototype().getMaxStackSize() - countOf(owner, order.prototype());
		return Math.min(order.budget(), room) - countIn(cargo, order.prototype());
	}

	// ---------------------------------------------------------------- tick

	public void tick(ServerLevel level, Allay allay) {
		if (!isCourier(allay)) {
			clearOrder(); // the bundle was taken back, with the sample in it
		}
		if (pickupCooldown > 0) {
			pickupCooldown--;
		}
		if (shownTicks > 0 && (--shownTicks == 0 || !isCourier(allay))) {
			putAwayShownItem(level, allay);
		}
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
		}
		active = true;

		if (++taskTicks > TASK_TIMEOUT) {
			reset(allay);
		}

		switch (task) {
			case IDLE -> idle(level, allay, owner);
			case WAIT -> showItem(allay, owner);
			case FETCH -> fetch(level, allay, owner);
			case DELIVER -> deliver(level, allay, owner);
			case COLLECT -> collect(level, allay);
			case STORE -> store(level, allay);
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
		endVisit(allay);
		dropAtHome = false;
		clearTrip();
		searched.clear();
		collectTarget = null;
		allay.getNavigation().stop();
		setTask(Task.IDLE);
	}

	// ---------------------------------------------------------------- tasks

	/**
	 * Decides what to do next, in this order: empty the bundle of anything that isn't for the order, then fetch what's
	 * still wanted, hand over what's ready, store everything else,
	 * and only with nothing else to do, tidy up dropped items.
	 */
	private void idle(ServerLevel level, Allay allay, ServerPlayer owner) {
		followOwner(allay, owner);
		if (--evaluateCooldown > 0) {
			return;
		}
		evaluateCooldown = EVALUATE_INTERVAL;

		BundleContents cargo = cargo(allay);
		if (order != null && stillWanted(order, owner, cargo) > 0) {
			if (hasStorable(cargo)) {
				setTask(Task.STORE); // empty the bundle first, so the whole order fits in one trip
				return;
			}
			if (TripPlanner.unitsPerItem(order.prototype()) <= TripPlanner.freeUnits(cargo)) {
				clearTrip();
				setTask(Task.FETCH);
				return;
			}
		}
		// Picking up what the player missed: gather all of it before bringing it back.
		ItemEntity missed = findMissedDelivery(level, allay, cargo);
		if (missed != null && retrying) {
			goCollect(missed);
			return;
		}
		retrying = false;
		if (cargo.itemCopies().anyMatch(stack -> isDeliverable(owner, stack))) {
			setTask(Task.DELIVER);
			return;
		}
		if (missed != null) {
			if (pickupCooldown > 0) {
				return; // like vanilla, give the player a moment to pick the items up
			}
			order = order.retried();
			retrying = true;
			goCollect(missed);
			return;
		}
		// Nothing more can be fetched or handed over: the order is done, and whatever is left of it is stored.
		clearOrder();
		ItemEntity collectible = findCollectible(level, allay, cargo);
		if (collectible != null) {
			collectTarget = collectible.getUUID();
			setTask(Task.COLLECT);
			return;
		}
		if (!cargo.isEmpty()) {
			setTask(Task.STORE);
		}
	}

	/** Right after being handed an item: stay put and look at the player while holding the item up. */
	private void showItem(Allay allay, ServerPlayer owner) {
		allay.getNavigation().stop();
		allay.getLookControl().setLookAt(owner);
		if (taskTicks >= SHOW_ITEM_TICKS) {
			evaluateCooldown = 0;
			setTask(Task.IDLE);
		}
	}

	/** Opens containers one by one, in random order, until the order is filled or the storage is searched. */
	private void fetch(ServerLevel level, Allay allay, ServerPlayer owner) {
		List<Storage.Spot> spots = reachable(storage.spots(level, home.pos()));
		if (visitPos == null) {
			Storage.Spot next = nextFetchSpot(allay, owner, spots);
			if (next == null) {
				finishFetch(allay);
				return;
			}
			startVisit(next);
		}
		if (visit(allay, spots) == Visit.SLOT && !takeOneSlot(level, allay, owner, currentSpot)) {
			if (wantsMoreAndHasRoom(allay, owner)) {
				searched.add(currentSpot.pos()); // still wanted more, with room for it: none left in here
			}
			closeSoon();
		}
	}

	private boolean wantsMoreAndHasRoom(Allay allay, ServerPlayer owner) {
		BundleContents cargo = cargo(allay);
		return order != null && stillWanted(order, owner, cargo) > 0
			&& TripPlanner.unitsPerItem(order.prototype()) <= TripPlanner.freeUnits(cargo);
	}

	/**
	 * A random container not yet searched for this order, as long as the order still wants items that fit in the
	 * bundle. The courier remembers nothing between orders. Once every container it can reach has been searched, the
	 * order is exhausted: it brings back whatever it found and doesn't search again.
	 */
	private Storage.@Nullable Spot nextFetchSpot(Allay allay, ServerPlayer owner, List<Storage.Spot> spots) {
		if (!wantsMoreAndHasRoom(allay, owner)) {
			return null;
		}
		List<Storage.Spot> unopened = new ArrayList<>();
		for (Storage.Spot spot : spots) {
			if (!searched.contains(spot.pos())) {
				unopened.add(spot);
			}
		}
		if (unopened.isEmpty()) {
			order = order.asExhausted(); // searched everywhere: nothing more to find
			return null;
		}
		return unopened.get(allay.getRandom().nextInt(unopened.size())); // no idea where it is: just look somewhere
	}

	/**
	 * Takes from one slot of the open container. On the first slot it decides how much to take from this container.
	 *
	 * @return whether anything was taken; false once nothing more is wanted from this container
	 */
	private boolean takeOneSlot(ServerLevel level, Allay allay, ServerPlayer owner, Storage.Spot spot) {
		BundleContents.Mutable cargo = cargo(allay).asMutable();
		if (visitPlan == null) {
			List<TripPlanner.Request> requests = new ArrayList<>();
			int wanted = order == null ? 0 : stillWanted(order, owner, cargo.toImmutable());
			if (wanted > 0) {
				requests.add(new TripPlanner.Request(order.prototype(), wanted, 0));
			}
			visitPlan = new ArrayList<>(TripPlanner.allocate(requests, TripPlanner.freeUnits(cargo.toImmutable())));
		}
		ItemStack taken = Storage.takeOneSlot(spot.container(), visitPlan, cargo);
		if (taken.isEmpty()) {
			return false;
		}
		setCargo(allay, cargo);
		level.playSound(null, allay, SoundEvents.BUNDLE_INSERT, SoundSource.NEUTRAL, 0.8F, 1.0F);
		return true;
	}

	/** Forgets which containers this trip couldn't reach (the searched ones are remembered for the whole order). */
	private void clearTrip() {
		unreachable.clear();
	}

	private void finishFetch(Allay allay) {
		clearTrip();
		evaluateCooldown = 0;
		setTask(Task.IDLE);
	}

	/**
	 * Like vanilla: fly to the player, and once within 3 blocks (eye to eye) throw one item per tick. Items the player
	 * leaves lying are picked up again after a moment and brought back, up to {@link #MAX_RETRIES} times.
	 */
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
			pickupCooldown = ITEM_PICKUP_COOLDOWN;
			evaluateCooldown = 0;
			setTask(Task.IDLE);
			return;
		}
		order = order.withBudget(order.budget() - 1);
		thrownItems.add(throwTo(level, allay, owner, thrown).getUUID());
	}

	/** Like vanilla: fly to the nearest dropped item and take it. */
	private void collect(ServerLevel level, Allay allay) {
		if (collectTarget == null || !(level.getEntity(collectTarget) instanceof ItemEntity item) || !item.isAlive()) {
			collectTarget = null;
			setTask(Task.IDLE);
			return;
		}

		if (taskTicks > MAX_TRAVEL_TICKS) {
			// Can't get to it: leave it be, rather than trying forever.
			ignoredItems.add(item.getUUID());
			thrownItems.remove(item.getUUID());
			collectTarget = null;
			evaluateCooldown = 0;
			setTask(Task.IDLE);
			return;
		}
		moveTo(allay, item.position(), 0, SPEED_RETRIEVE_ITEM); // right onto the item, like vanilla GoToWantedItem
		// Same reach as vanilla mob pickup: the allay's box grown by 1 block.
		if (!allay.getBoundingBox().inflate(1.0).intersects(item.getBoundingBox())) {
			return;
		}

		ItemStack remaining = item.getItem().copy();
		boolean missedDelivery = thrownItems.contains(item.getUUID()) && isOrdered(remaining);
		BundleContents.Mutable cargo = cargo(allay).asMutable();
		int inserted = cargo.tryInsert(remaining);
		if (inserted > 0) {
			setCargo(allay, cargo);
			if (missedDelivery) {
				order = order.withBudget(order.budget() + inserted); // the player didn't take these: they may have them again
			}
			allay.take(item, inserted);
			if (remaining.isEmpty()) {
				item.discard();
			} else {
				item.setItem(remaining);
			}
		}

		collectTarget = null;
		evaluateCooldown = 0; // decide straight away: collect more or store
		setTask(Task.IDLE);
	}

	/**
	 * Brings everything that isn't for an open order to the drop-off container, or without one back into storage,
	 * opening each container and filling it slot by slot like a player would. When nothing has room, it's left at the
	 * note block.
	 */
	private void store(ServerLevel level, Allay allay) {
		if (!hasStorable(cargo(allay))) {
			finishStore(level, allay);
			return;
		}
		if (dropAtHome) {
			dropCargoAtHome(level, allay);
			return;
		}
		List<Storage.Spot> spots = storeSpots(level);
		if (visitPos == null) {
			Storage.Spot next = nextStoreSpot(allay, spots);
			if (next == null) {
				dropAtHome = true; // no room anywhere
				return;
			}
			startVisit(next);
		}
		if (visit(allay, spots) == Visit.SLOT && !putOneSlot(level, allay, spots)) {
			closeSoon();
		}
	}

	private List<Storage.Spot> storeSpots(ServerLevel level) {
		Storage.Spot dropBox = Storage.dropBox(level, home.pos());
		return reachable(dropBox != null ? List.of(dropBox) : storage.spots(level, home.pos()));
	}

	private Storage.@Nullable Spot nextStoreSpot(Allay allay, List<Storage.Spot> spots) {
		List<Container> containers = Storage.containersOf(spots);
		for (ItemStack stack : cargo(allay).itemCopies().toList()) {
			if (!isStorable(stack)) {
				continue;
			}
			int target = Storage.insertTarget(containers, stack);
			if (target >= 0) {
				return spots.get(target);
			}
		}
		return null;
	}

	/**
	 * Puts one slot's worth of a storable cargo stack that belongs in the open container into it.
	 *
	 * @return whether anything was stored; false once nothing more belongs in this container
	 */
	private boolean putOneSlot(ServerLevel level, Allay allay, List<Storage.Spot> spots) {
		List<Container> containers = Storage.containersOf(spots);
		int here = -1;
		for (int i = 0; i < spots.size(); i++) {
			if (spots.get(i).pos().equals(currentSpot.pos())) {
				here = i;
			}
		}
		BundleContents.Mutable left = new BundleContents.Mutable();
		boolean stored = false;
		for (ItemStack stack : cargo(allay).itemCopies().toList()) {
			if (!stored && here >= 0 && isStorable(stack) && Storage.insertTarget(containers, stack) == here) {
				stored = Storage.insertOneSlot(currentSpot.container(), stack) > 0;
			}
			if (!stack.isEmpty()) {
				left.tryInsert(stack);
			}
		}
		if (stored) {
			setCargo(allay, left);
			level.playSound(null, allay, SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.NEUTRAL, 0.8F, 1.0F);
		}
		return stored;
	}

	/**
	 * No container has room: leave the storable cargo on top of the note block (or of the drop-off on it), and never
	 * pick those items up again.
	 */
	private void dropCargoAtHome(ServerLevel level, Allay allay) {
		BlockPos above = home.pos().above();
		Vec3 target = Vec3.atCenterOf(level.getBlockState(above).isAir() ? above : above.above());
		moveTo(allay, target, SPEED_DEPOSIT);
		if (allay.position().distanceTo(target) > HOME_REACH) {
			return;
		}
		BundleContents.Mutable left = new BundleContents.Mutable();
		for (ItemStack stack : cargo(allay).itemCopies().toList()) {
			if (!isStorable(stack)) {
				left.tryInsert(stack);
				continue;
			}
			ItemEntity dropped = new ItemEntity(level, target.x, target.y, target.z, stack);
			dropped.setDefaultPickUpDelay();
			level.addFreshEntity(dropped);
			ignoredItems.add(dropped.getUUID());
		}
		setCargo(allay, left);
		level.playSound(null, allay, SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.NEUTRAL, 0.8F, 1.0F);
		finishStore(level, allay);
	}

	private void finishStore(ServerLevel level, Allay allay) {
		endVisit(allay);
		dropAtHome = false;
		unreachable.clear();
		pruneIgnoredItems(level);
		pickupCooldown = ITEM_PICKUP_COOLDOWN;
		evaluateCooldown = 0;
		setTask(Task.IDLE);
	}

	// ---------------------------------------------------------------- visiting a container (like the copper golem)

	private enum Visit { TRAVELLING, OPEN, SLOT, DONE, LOST }

	private void startVisit(Storage.Spot spot) {
		visitPos = spot.pos();
		currentSpot = spot;
		visitTicks = 0;
		closeAt = 0;
		visitPlan = null;
		travelTicks = 0;
		taskTicks = 0;
		lastMoveTarget = null;
	}

	/**
	 * Flies to the container, opens it on arrival, signals every {@link #SLOT_INTERVAL} ticks when to move one slot,
	 * and closes it again after {@link #closeSoon}. Gives up on containers it can't reach (they are skipped for the rest
	 * of this task) or that were removed.
	 */
	private Visit visit(Allay allay, List<Storage.Spot> spots) {
		Storage.Spot spot = null;
		for (Storage.Spot candidate : spots) {
			if (candidate.pos().equals(visitPos)) {
				spot = candidate;
			}
		}
		if (spot == null) {
			endVisit(allay);
			return Visit.LOST;
		}
		currentSpot = spot;

		Vec3 center = Vec3.atCenterOf(visitPos);
		if (visitTicks == 0) {
			if (allay.position().distanceTo(center) > CONTAINER_REACH) {
				moveTo(allay, center.add(0.0, 1.0, 0.0), SPEED_DEPOSIT);
				if (++travelTicks > MAX_TRAVEL_TICKS) {
					unreachable.add(visitPos);
					endVisit(allay);
					return Visit.LOST;
				}
				return Visit.TRAVELLING;
			}
			allay.getNavigation().stop();
		}

		allay.getLookControl().setLookAt(center);
		visitTicks++;
		if (visitTicks == 1) {
			spot.container().startOpen(asUser(allay));
			openPos = spot.pos();
			openContainer = spot.container();
		}
		if (closeAt > 0) {
			if (visitTicks >= closeAt) {
				endVisit(allay);
				return Visit.DONE;
			}
			return Visit.OPEN;
		}
		if (visitTicks >= TRANSFER_TICK && (visitTicks - TRANSFER_TICK) % SLOT_INTERVAL == 0) {
			return Visit.SLOT;
		}
		return Visit.OPEN;
	}

	/** Nothing more to move here: close the container after a short moment. */
	private void closeSoon() {
		closeAt = visitTicks + CLOSE_DELAY;
	}

	private void endVisit(Allay allay) {
		closeContainer(allay);
		visitPos = null;
		currentSpot = null;
		visitTicks = 0;
		closeAt = 0;
		visitPlan = null;
		travelTicks = 0;
		lastMoveTarget = null;
	}

	/**
	 * Closes the container this courier opened. Chests and barrels are closed through their opener count, like
	 * vanilla does for the copper golem (a double chest closes itself on its next re-check, since
	 * {@link #hasContainerOpen} stops matching). Shulker boxes don't re-check, so they're closed directly.
	 */
	private void closeContainer(Allay allay) {
		if (openContainer != null) {
			if (openContainer instanceof ShulkerBoxBlockEntity || openContainer.getEntitiesWithContainerOpen().contains(asUser(allay))) {
				openContainer.stopOpen(asUser(allay));
			}
		}
		openContainer = null;
		openPos = null;
	}

	/** Same rule as the copper golem: the open container, or the other half of an open double chest. */
	public boolean hasContainerOpen(Level level, BlockPos pos) {
		if (openPos == null) {
			return false;
		}
		if (openPos.equals(pos)) {
			return true;
		}
		BlockState state = level.getBlockState(openPos);
		return state.getBlock() instanceof ChestBlock
			&& state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
			&& ChestBlock.getConnectedBlockPos(openPos, state).equals(pos);
	}

	private List<Storage.Spot> reachable(List<Storage.Spot> spots) {
		if (unreachable.isEmpty()) {
			return spots;
		}
		List<Storage.Spot> result = new ArrayList<>(spots.size());
		for (Storage.Spot spot : spots) {
			if (!unreachable.contains(spot.pos())) {
				result.add(spot);
			}
		}
		return result;
	}

	private static ContainerUser asUser(Allay allay) {
		return (ContainerUser) (Object) allay; // AllayMixin makes every allay a ContainerUser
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

	private static int countIn(BundleContents cargo, ItemStack prototype) {
		return cargo.itemCopies().filter(stack -> ItemStack.isSameItemSameComponents(stack, prototype)).mapToInt(ItemStack::getCount).sum();
	}

	private static boolean hasRoomFor(Player owner, ItemStack stack) {
		Inventory inventory = owner.getInventory();
		return inventory.getSlotWithRemainingSpace(stack) != -1 || inventory.getFreeSlot() != -1;
	}

	/** Cargo for an open order goes to the player while they're below one stack and have room. */
	private boolean isDeliverable(ServerPlayer owner, ItemStack stack) {
		return isOrdered(stack)
			&& order.budget() > 0
			&& countOf(owner, stack) < stack.getMaxStackSize()
			&& hasRoomFor(owner, stack);
	}

	/** Everything that isn't for an open order is stored: pickups, and leftovers of finished orders. */
	private boolean isStorable(ItemStack stack) {
		return !isOrdered(stack);
	}

	private boolean hasStorable(BundleContents cargo) {
		return cargo.itemCopies().anyMatch(this::isStorable);
	}

	/**
	 * Like the vanilla allay's item sensor: the nearest item it can see within 32 blocks (16 up or down). Only with a
	 * drop-off container, no open order, mob griefing on and not right after a drop-off. Unlike vanilla it takes any item,
	 * but never one another player threw (so tossing items to a friend still works) or one it left at the note block.
	 */
	private @Nullable ItemEntity findCollectible(ServerLevel level, Allay allay, BundleContents cargo) {
		int freeUnits = TripPlanner.freeUnits(cargo);
		if (order != null || freeUnits <= 0 || pickupCooldown > 0
			|| !level.getGameRules().get(GameRules.MOB_GRIEFING) || Storage.dropBox(level, home.pos()) == null) {
			return null;
		}
		List<ItemEntity> items = level.getEntitiesOfClass(
			ItemEntity.class, allay.getBoundingBox().inflate(SEE_ITEMS_XZ, SEE_ITEMS_Y, SEE_ITEMS_XZ),
			item -> isCollectible(item, allay, freeUnits)
		);
		items.sort((a, b) -> Double.compare(allay.distanceToSqr(a), allay.distanceToSqr(b)));
		for (ItemEntity item : items) {
			if (allay.hasLineOfSight(item)) {
				return item;
			}
		}
		return null;
	}

	private boolean isCollectible(ItemEntity item, Allay allay, int freeUnits) {
		if (!item.isAlive() || item.hasPickUpDelay() || ignoredItems.contains(item.getUUID()) || !item.closerThan(allay, SEE_ITEMS_XZ)) {
			return false;
		}
		int units = TripPlanner.unitsPerItem(item.getItem());
		if (units <= 0 || units > freeUnits) {
			return false;
		}
		Entity thrower = item.getOwner();
		UUID owner = allay.getBrain().getMemory(MemoryModuleType.LIKED_PLAYER).orElse(null);
		return !(thrower instanceof Player player) || player.getUUID().equals(owner);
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
		if (allay.getNavigation().isDone() && --strollCooldown <= 0) {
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

	/** Paths to within a block of the target, but only re-paths when the target moved or the previous path ended. */
	private void moveTo(Allay allay, Vec3 target, float speed) {
		moveTo(allay, target, 1, speed);
	}

	private void moveTo(Allay allay, Vec3 target, int reachRange, float speed) {
		Vec3 waypoint = detour(allay, target);
		if (waypoint != null) {
			target = waypoint;
			reachRange = 0;
		}
		boolean targetMoved = lastMoveTarget == null || lastMoveTarget.distanceToSqr(target) > 1.0;
		if (targetMoved || allay.getNavigation().isDone()) {
			allay.getNavigation().moveTo(target.x, target.y, target.z, reachRange, speed);
			lastMoveTarget = target;
		}
	}

	/** Where to fly first when a solid entity, like a happy ghast standing still, is in the way; null when clear. */
	private static @Nullable Vec3 detour(Allay allay, Vec3 target) {
		Vec3 from = allay.position().add(0.0, allay.getBbHeight() / 2.0, 0.0);
		List<AABB> obstacles = allay.level()
			.getEntities(allay, new AABB(from, target).inflate(1.0), entity -> entity.canBeCollidedWith(allay))
			.stream()
			.map(Entity::getBoundingBox)
			.toList();
		if (obstacles.isEmpty()) {
			return null;
		}
		return Detour.waypoint(from, target, obstacles, allay.getBbWidth() / 2.0 + Detour.MARGIN, spot -> canFlyStraight(allay, from, spot));
	}

	/** Whether nothing solid is in the way of the allay flying in a straight line, checked every half block. */
	private static boolean canFlyStraight(Allay allay, Vec3 from, Vec3 to) {
		double width = allay.getBbWidth();
		double height = allay.getBbHeight();
		Vec3 path = to.subtract(from);
		int steps = Math.max(1, (int) Math.ceil(path.length() / 0.5));
		for (int i = 1; i <= steps; i++) {
			Vec3 at = from.add(path.scale((double) i / steps));
			if (!allay.level().noCollision(allay, AABB.ofSize(at, width, height, width))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Vanilla allay throwing (same arc, sound and pickup delay), but the item comes to rest at the owner's feet, and
	 * only the owner can pick it up.
	 */
	private static ItemEntity throwTo(ServerLevel level, Allay allay, ServerPlayer owner, ItemStack stack) {
		Vec3 aim = owner.getEyePosition().add(0.0, 1.0, 0.0);
		ItemEntity item = new ItemEntity(level, allay.getX(), allay.getEyeY() - 0.2F, allay.getZ(), stack);
		item.setThrower(allay);
		item.setDeltaMovement(Throwing.velocityToLand(allay.position(), item.position(), aim, owner.position()));
		item.setDefaultPickUpDelay();
		item.setTarget(owner.getUUID());
		level.addFreshEntity(item);
		if (level.getGameTime() % 7L == 0L && level.getRandom().nextDouble() < 0.9) {
			float pitch = Util.getRandom(Allay.THROW_SOUND_PITCHES, level.getRandom());
			level.playSound(null, allay, SoundEvents.ALLAY_THROW, SoundSource.NEUTRAL, 1.0F, pitch);
		}
		return item;
	}

	private static BundleContents cargo(Allay allay) {
		return allay.getMainHandItem().getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
	}

	private static void setCargo(Allay allay, BundleContents.Mutable cargo) {
		allay.getMainHandItem().set(DataComponents.BUNDLE_CONTENTS, cargo.toImmutable());
	}

	private void goCollect(ItemEntity item) {
		collectTarget = item.getUUID();
		setTask(Task.COLLECT);
	}

	/** The order is done (or the bundle is gone): items thrown for it are normal drops from now on. */
	private void clearOrder() {
		order = null;
		thrownItems.clear();
		searched.clear();
		retrying = false;
	}

	/**
	 * The nearest item the courier threw to the player for the open order that is still lying around, if the order may
	 * still be retried. Forgets thrown items that are gone (picked up or despawned).
	 */
	private @Nullable ItemEntity findMissedDelivery(ServerLevel level, Allay allay, BundleContents cargo) {
		int freeUnits = TripPlanner.freeUnits(cargo);
		ItemEntity nearest = null;
		Iterator<UUID> it = thrownItems.iterator();
		while (it.hasNext()) {
			if (!(level.getEntity(it.next()) instanceof ItemEntity item) || !item.isAlive()) {
				it.remove();
				continue;
			}
			if (!isOrdered(item.getItem()) || !(retrying || order.retries() < MAX_RETRIES)
				|| TripPlanner.unitsPerItem(item.getItem()) > freeUnits || !item.closerThan(allay, SEE_ITEMS_XZ)
				|| !allay.hasLineOfSight(item)) {
				continue;
			}
			if (nearest == null || allay.distanceToSqr(item) < allay.distanceToSqr(nearest)) {
				nearest = item;
			}
		}
		return nearest;
	}

	private void pruneIgnoredItems(ServerLevel level) {
		Iterator<UUID> it = ignoredItems.iterator();
		while (it.hasNext()) {
			if (level.getEntity(it.next()) == null) {
				it.remove();
			}
		}
	}
}
