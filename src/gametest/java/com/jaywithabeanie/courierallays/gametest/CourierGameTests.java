package com.jaywithabeanie.courierallays.gametest;

import com.jaywithabeanie.courierallays.CourierBrain;
import com.jaywithabeanie.courierallays.CourierHolder;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * In-world tests for the courier behaviour. Each test builds the same small setup: a stone floor, a chest (storage)
 * with a note block next to it, a mock player and an allay. Some tests put a copper chest or barrel (the drop-off) on top
 * of the note block. Run with {@code gradlew runGameTest}.
 */
public class CourierGameTests {
	private static final BlockPos CHEST = new BlockPos(1, 1, 1);
	private static final BlockPos NOTE_BLOCK = new BlockPos(1, 1, 3);
	private static final BlockPos COPPER_CHEST = NOTE_BLOCK.above();
	private static final BlockPos BARREL = new BlockPos(6, 1, 1);
	private static final Vec3 PLAYER_POS = new Vec3(5.5, 1, 5.5);
	private static final Vec3 ALLAY_POS = new Vec3(4.5, 2, 4.5);
	private static final Vec3 DROP_POS = new Vec3(4.5, 1.2, 2.5);

	// ------------------------------------------------------------------ bonding and linking

	@GameTest(maxTicks = 20)
	public void emptyBundleMakesACourier(GameTestHelper helper) {
		Setup s = setup(helper, false);
		assertTrue(helper, CourierBrain.isCourier(s.allay), "an allay given an empty bundle is a courier");
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void filledBundleIsRefused(GameTestHelper helper) {
		Setup s = setup(helper, null);
		ItemStack bundle = new ItemStack(Items.BUNDLE);
		BundleContents.Mutable contents = new BundleContents.Mutable();
		contents.tryInsert(new ItemStack(Items.STONE, 5));
		bundle.set(DataComponents.BUNDLE_CONTENTS, contents.toImmutable());
		s.player.setItemInHand(InteractionHand.MAIN_HAND, bundle);
		s.allay.interact(s.player, InteractionHand.MAIN_HAND, s.allay.position());
		assertTrue(helper, s.allay.getMainHandItem().isEmpty(), "a bundle with items in it is not accepted");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void ownerPlayedNoteBlockLinks(GameTestHelper helper) {
		Setup s = setup(helper, false);
		helper.useBlock(NOTE_BLOCK, s.player);
		helper.succeedWhen(() -> assertTrue(helper, homeIs(helper, s, NOTE_BLOCK), "the courier linked to the note block"));
	}

	@GameTest(maxTicks = 100)
	public void noteBlockUnderACopperChestStillLinks(GameTestHelper helper) {
		Setup s = setup(helper, false);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		helper.useBlock(NOTE_BLOCK, s.player);
		helper.succeedWhen(() -> assertTrue(helper, homeIs(helper, s, NOTE_BLOCK), "the courier linked to the note block"));
	}

	@GameTest(maxTicks = 100)
	public void noteBlockUnderABarrelStillLinks(GameTestHelper helper) {
		Setup s = setup(helper, false);
		helper.setBlock(NOTE_BLOCK.above(), Blocks.BARREL);
		helper.useBlock(NOTE_BLOCK, s.player);
		helper.succeedWhen(() -> assertTrue(helper, homeIs(helper, s, NOTE_BLOCK), "the courier linked to the note block"));
	}

	@GameTest(maxTicks = 100)
	public void noteBlockUnderOtherBlocksStaysSilent(GameTestHelper helper) {
		Setup s = setup(helper, false);
		helper.setBlock(NOTE_BLOCK.above(), Blocks.STONE);
		helper.useBlock(NOTE_BLOCK, s.player);
		helper.runAfterDelay(60, () -> {
			assertTrue(helper, courier(s.allay).getHome() == null, "like vanilla, a note block under stone doesn't play");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void redstoneNoteBlockDoesNotLink(GameTestHelper helper) {
		Setup s = setup(helper, false);
		helper.setBlock(NOTE_BLOCK.east(), Blocks.REDSTONE_BLOCK);
		helper.runAfterDelay(60, () -> {
			assertTrue(helper, courier(s.allay).getHome() == null, "redstone-played note blocks never link a courier");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 20)
	public void linkAndOrdersSurviveSaveAndLoad(GameTestHelper helper) {
		Setup s = setup(helper, true);
		handIn(s, Items.STONE, 9);
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		s.allay.saveWithoutId(output);
		Allay copy = EntityTypes.ALLAY.create(helper.getLevel(), EntitySpawnReason.LOAD);
		copy.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
		assertTrue(helper, courier(copy).getHome() != null
			&& courier(copy).getHome().pos().equals(helper.absolutePos(NOTE_BLOCK)), "the link is saved with the allay");
		List<CourierBrain.Order> orders = courier(copy).getOrders();
		assertEquals(helper, 1, orders.size(), "saved orders");
		assertTrue(helper, orders.get(0).prototype().is(Items.STONE), "the order is for stone");
		assertEquals(helper, 56, orders.get(0).budget(), "order budget");
		assertEquals(helper, 0, orders.get(0).retries(), "order retries");
		helper.succeed();
	}

	// ------------------------------------------------------------------ handing items over

	@GameTest(maxTicks = 20)
	public void handingAnItemPlacesAnOrder(GameTestHelper helper) {
		Setup s = setup(helper, true);
		InteractionResult result = handIn(s, Items.STONE, 9);
		assertTrue(helper, result.consumesAction(), "the courier takes the item");
		assertEquals(helper, 8, count(s.player, Items.STONE), "player stone");
		assertEquals(helper, 1, countIn(cargo(s.allay), Items.STONE), "sample in the bundle");
		assertEquals(helper, 1, courier(s.allay).getOrders().size(), "orders");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void handedItemIsHeldUpBrieflyThenPutAway(GameTestHelper helper) {
		Setup s = setup(helper, true);
		handIn(s, Items.STONE, 9);
		assertTrue(helper, shown(s).is(Items.STONE), "the courier holds up the stone");
		helper.runAfterDelay(25, () -> {
			assertTrue(helper, shown(s).isEmpty(), "after a second the bundle shows again");
			assertTrue(helper, CourierBrain.isCourier(s.allay), "the bundle never left its hand");
			assertEquals(helper, 1, countIn(cargo(s.allay), Items.STONE), "stone sample in the bundle");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void courierLeavesRightAfterShowingTheItem(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		handIn(s, Items.STONE, 9);
		helper.runAfterDelay(10, () ->
			assertTrue(helper, courier(s.allay).describe().contains("task=WAIT"), "still showing the item: " + courier(s.allay).describe()));
		helper.runAfterDelay(25, () -> {
			assertTrue(helper, !courier(s.allay).describe().contains("task=WAIT"), "off on the errand: " + courier(s.allay).describe());
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 20)
	public void handInsThatMakeNoSenseAreRefused(GameTestHelper helper) {
		Setup s = setup(helper, true);
		assertTrue(helper, offer(s, s.player, Items.DIAMOND_SWORD, 1) == CourierBrain.Offer.REFUSED, "swords don't go in a bundle");
		assertEquals(helper, 1, count(s.player, Items.DIAMOND_SWORD), "player swords");
		assertTrue(helper, offer(s, s.player, Items.DIRT, 64) == CourierBrain.Offer.REFUSED, "the player already has a full stack");
		assertEquals(helper, 64, count(s.player, Items.DIRT), "player dirt");

		Setup unlinked = setup(helper, false);
		assertTrue(helper, offer(unlinked, unlinked.player, Items.STONE, 5) == CourierBrain.Offer.IGNORED, "an unlinked courier ignores hand-ins");
		assertEquals(helper, 5, count(unlinked.player, Items.STONE), "an unlinked courier takes no orders");
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void fullBundleRefusesHandIns(GameTestHelper helper) {
		Setup s = setup(helper, true);
		BundleContents.Mutable contents = new BundleContents.Mutable();
		contents.tryInsert(new ItemStack(Items.STONE, 64));
		s.allay.getMainHandItem().set(DataComponents.BUNDLE_CONTENTS, contents.toImmutable());
		assertTrue(helper, offer(s, s.player, Items.DIRT, 3) == CourierBrain.Offer.REFUSED, "no room in the bundle");
		assertEquals(helper, 3, count(s.player, Items.DIRT), "player dirt");
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void secondHandInWhileBusyIsRefused(GameTestHelper helper) {
		Setup s = setup(helper, true);
		assertTrue(helper, offer(s, s.player, Items.STONE, 9) == CourierBrain.Offer.TAKEN, "the first item is taken");
		assertTrue(helper, offer(s, s.player, Items.DIRT, 4) == CourierBrain.Offer.REFUSED, "one item at a time");
		assertTrue(helper, offer(s, s.player, Items.STONE, 8) == CourierBrain.Offer.REFUSED, "the same item isn't ordered twice");
		assertEquals(helper, 4, count(s.player, Items.DIRT), "player dirt");
		assertEquals(helper, 8 + 8, count(s.player, Items.STONE), "player stone");
		assertEquals(helper, 1, courier(s.allay).getOrders().size(), "orders");
		assertTrue(helper, shown(s).is(Items.STONE), "still showing the first item");
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void otherPlayersCantPlaceOrders(GameTestHelper helper) {
		Setup s = setup(helper, true);
		ServerPlayer other = helper.makeMockServerPlayerInLevel();
		other.snapTo(helper.absoluteVec(new Vec3(4.5, 1, 5.5)));
		other.setGameMode(GameType.SURVIVAL);
		assertTrue(helper, offer(s, other, Items.STONE, 5) == CourierBrain.Offer.IGNORED, "someone else's courier ignores you");
		assertEquals(helper, 5, other.getInventory().countItem(Items.STONE), "other player's stone");
		assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "no orders");
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void courierOnAnErrandTakesNoOrders(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		handIn(s, Items.STONE, 9);
		// Make it leave now by ticking it past showing the item.
		helper.runAfterDelay(1, () -> {
			for (int i = 0; i < 30; i++) {
				courier(s.allay).tick(helper.getLevel(), s.allay);
			}
			handIn(s, Items.DIRT, 3);
			assertEquals(helper, 3, count(s.player, Items.DIRT), "the courier is busy fetching: " + courier(s.allay).describe());
			helper.succeed();
		});
	}

	// ------------------------------------------------------------------ fetching

	@GameTest(maxTicks = 400)
	public void orderIsToppedUpToExactlyOneStack(GameTestHelper helper) {
		Setup s = setup(helper, true);
		for (int slot = 0; slot < 3; slot++) {
			chest(helper).setItem(slot, new ItemStack(Items.STONE, 64));
		}
		handIn(s, Items.STONE, 9);
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 192 - 55, chest(helper).countItem(Items.STONE), "stone left in the chest");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
			assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "the order is done");
		});
	}

	/**
	 * The player stands on a happy ghast, which then holds still and blocks other entities. The ghast hovers right over
	 * the chest, so after taking the stone the courier is under it, and has to come out and fly up past its side to
	 * bring the stone to the player on top.
	 */
	@GameTest(maxTicks = 800)
	public void fetchesAroundAStillHappyGhast(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		HappyGhast ghast = helper.spawn(EntityTypes.HAPPY_GHAST, new Vec3(2.0, 3.0, 2.0));
		ghast.setNoAi(true);
		s.player.snapTo(helper.absoluteVec(new Vec3(2.0, 3.0 + ghast.getBbHeight(), 2.0)));
		handIn(s, Items.STONE, 9);
		pickUpDeliveries(helper, s);
		helper.runAfterDelay(2, () -> assertTrue(helper, ghast.isOnStillTimeout() && ghast.canBeCollidedWith(s.allay),
			"a happy ghast with a player on top holds still and is solid"));
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone on the ghast");
			assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "the order is done");
		});
	}

	@GameTest(maxTicks = 220)
	public void nothingIsFetchedWithoutAnOrder(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
		helper.runAfterDelay(200, () -> {
			assertEquals(helper, 5, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 64, chest(helper).countItem(Items.STONE), "stone in the chest");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 600)
	public void searchOpensContainersUntilItFindsTheItem(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.OAK_PLANKS, 64));
		BlockPos[] barrels = {BARREL, new BlockPos(6, 1, 3), new BlockPos(3, 1, 1)};
		for (BlockPos pos : barrels) {
			helper.setBlock(pos, Blocks.BARREL);
		}
		helper.getBlockEntity(barrels[0], BarrelBlockEntity.class).setItem(0, new ItemStack(Items.DIRT, 64));
		helper.getBlockEntity(barrels[2], BarrelBlockEntity.class).setItem(4, new ItemStack(Items.STONE, 64));
		handIn(s, Items.STONE, 9);
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone: " + courier(s.allay).describe());
			assertEquals(helper, 64 - 55, helper.getBlockEntity(barrels[2], BarrelBlockEntity.class).countItem(Items.STONE), "stone left");
			assertEquals(helper, 64, chest(helper).countItem(Items.OAK_PLANKS), "other items are untouched");
		});
	}

	@GameTest(maxTicks = 400)
	public void searchOpensAndClosesTheContainers(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.OAK_PLANKS, 64));
		helper.setBlock(BARREL, Blocks.BARREL);
		barrel(helper).setItem(0, new ItemStack(Items.STONE, 64));
		handIn(s, Items.STONE, 11);
		pickUpDeliveries(helper, s);
		boolean[] barrelOpened = {false};
		helper.onEachTick(() -> barrelOpened[0] |= helper.getBlockState(BARREL).getValue(BarrelBlock.OPEN));
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 64 - 53, barrel(helper).countItem(Items.STONE), "stone left in the barrel");
			assertTrue(helper, barrelOpened[0], "the courier opened the barrel");
			assertTrue(helper, !helper.getBlockState(BARREL).getValue(BarrelBlock.OPEN), "and closed it again");
		});
	}

	@GameTest(maxTicks = 400)
	public void itemsAreTakenSlotBySlot(GameTestHelper helper) {
		Setup s = setup(helper, true);
		for (int slot = 0; slot < 3; slot++) {
			chest(helper).setItem(slot * 4, new ItemStack(Items.STONE, 10));
		}
		handIn(s, Items.STONE, 1);
		boolean[] sawOneSlotTaken = {false};
		helper.onEachTick(() -> {
			if (countIn(cargo(s.allay), Items.STONE) == 1 + 10) {
				sawOneSlotTaken[0] |= chest(helper).countItem(Items.STONE) == 20 && helper.getBlockState(CHEST).getBlock() == Blocks.CHEST
					&& courier(s.allay).hasContainerOpen(helper.getLevel(), helper.absolutePos(CHEST));
			}
		});
		helper.succeedWhen(() -> {
			assertEquals(helper, 0, chest(helper).countItem(Items.STONE), "everything is taken in the end");
			assertTrue(helper, sawOneSlotTaken[0], "one slot at a time, with the chest open");
			assertTrue(helper, !courier(s.allay).hasContainerOpen(helper.getLevel(), helper.absolutePos(CHEST)), "and the chest is closed again");
		});
	}

	@GameTest(maxTicks = 400)
	public void unstockedOrderGivesTheSampleBack(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.DIRT, 64));
		handIn(s, Items.STONE, 9);
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 9, count(s.player, Items.STONE), "player stone");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
			assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "the order is closed");
		});
	}

	@GameTest(maxTicks = 400)
	public void doubleChestIsOneContainer(GameTestHelper helper) {
		Setup s = setup(helper, true);
		// Facing south: the right half at x=1 connects east to the left half at x=2.
		helper.setBlock(CHEST, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH).setValue(ChestBlock.TYPE, ChestType.RIGHT));
		helper.setBlock(CHEST.east(), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH).setValue(ChestBlock.TYPE, ChestType.LEFT));
		chest(helper).setItem(0, new ItemStack(Items.STONE, 30));
		helper.getBlockEntity(CHEST.east(), ChestBlockEntity.class).setItem(0, new ItemStack(Items.STONE, 30));
		handIn(s, Items.STONE, 10);
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone, taken from both halves");
			int left = chest(helper).countItem(Items.STONE) + helper.getBlockEntity(CHEST.east(), ChestBlockEntity.class).countItem(Items.STONE);
			assertEquals(helper, 6, left, "stone left in the double chest");
		});
	}

	@GameTest(maxTicks = 600)
	public void partialStockSearchesEachContainerOnce(GameTestHelper helper) {
		Setup s = setup(helper, true);
		BlockPos[] barrels = {BARREL, new BlockPos(6, 1, 3)};
		for (BlockPos pos : barrels) {
			helper.setBlock(pos, Blocks.BARREL);
		}
		helper.getBlockEntity(barrels[0], BarrelBlockEntity.class).setItem(0, new ItemStack(Items.STONE, 20));
		helper.getBlockEntity(barrels[1], BarrelBlockEntity.class).setItem(0, new ItemStack(Items.DIRT, 64));
		handIn(s, Items.STONE, 9);
		pickUpDeliveries(helper, s);
		int[] opens = new int[barrels.length];
		boolean[] wasOpen = new boolean[barrels.length];
		helper.onEachTick(() -> {
			for (int i = 0; i < barrels.length; i++) {
				boolean open = helper.getBlockState(barrels[i]).getValue(BarrelBlock.OPEN);
				if (open && !wasOpen[i]) {
					opens[i]++;
				}
				wasOpen[i] = open;
			}
		});
		helper.succeedWhen(() -> {
			assertEquals(helper, 8 + 1 + 20, count(s.player, Items.STONE), "player stone: " + courier(s.allay).describe());
			assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "the order is closed");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
			assertEquals(helper, 1, opens[0], "times the barrel with stone was opened");
			assertEquals(helper, 1, opens[1], "times the barrel with dirt was opened");
		});
	}

	@GameTest(maxTicks = 600)
	public void bundleIsEmptiedBeforeFetching(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		BundleContents.Mutable contents = new BundleContents.Mutable();
		contents.tryInsert(new ItemStack(Items.DIRT, 4));
		s.allay.getMainHandItem().set(DataComponents.BUNDLE_CONTENTS, contents.toImmutable());
		handIn(s, Items.STONE, 9); // taken: it's not storing yet
		pickUpDeliveries(helper, s);
		int[] dirtStoredWhenChestOpened = {-1};
		helper.onEachTick(() -> {
			if (dirtStoredWhenChestOpened[0] < 0 && courier(s.allay).hasContainerOpen(helper.getLevel(), helper.absolutePos(CHEST))) {
				dirtStoredWhenChestOpened[0] = copperChest(helper).countItem(Items.DIRT);
			}
		});
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone: " + courier(s.allay).describe());
			assertEquals(helper, 4, dirtStoredWhenChestOpened[0], "dirt in the drop-off when the chest was first opened");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
		});
	}

	@GameTest(maxTicks = 600)
	public void removedContainerIsSkipped(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		helper.setBlock(BARREL, Blocks.BARREL);
		barrel(helper).setItem(0, new ItemStack(Items.STONE, 64));
		handIn(s, Items.STONE, 9);
		pickUpDeliveries(helper, s);
		// Right after the wait, the barrel disappears (emptied first, so nothing spills).
		helper.runAfterDelay(64, () -> {
			barrel(helper).clearContent();
			helper.setBlock(BARREL, Blocks.AIR);
		});
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone: " + courier(s.allay).describe());
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
		});
	}

	@GameTest(maxTicks = 300)
	public void copperChestIsNeverFetchedFrom(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		copperChest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		handIn(s, Items.STONE, 9);
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 9, count(s.player, Items.STONE), "only the sample comes back");
			assertEquals(helper, 64, copperChest(helper).countItem(Items.STONE), "stone in the copper chest");
			assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "the order is closed");
		});
	}

	@GameTest(maxTicks = 400)
	public void barrelOnTheNoteBlockIsADropOffToo(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.BARREL);
		Container dropOff = helper.getBlockEntity(COPPER_CHEST, BarrelBlockEntity.class);
		dropOff.setItem(0, new ItemStack(Items.STONE, 64));
		handIn(s, Items.STONE, 9);
		pickUpDeliveries(helper, s);
		helper.runAfterDelay(200, () -> drop(helper, new ItemStack(Items.DIRT, 3), DROP_POS));
		helper.succeedWhen(() -> {
			assertEquals(helper, 9, count(s.player, Items.STONE), "never fetched from: only the sample comes back");
			assertEquals(helper, 64, dropOff.countItem(Items.STONE), "stone in the barrel");
			assertEquals(helper, 3, dropOff.countItem(Items.DIRT), "the dropped dirt went into the barrel");
		});
	}

	// ------------------------------------------------------------------ leftovers

	@GameTest(maxTicks = 400)
	public void leftoversGoToTheCopperChest(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		for (int slot = 0; slot < 3; slot++) {
			chest(helper).setItem(slot, new ItemStack(Items.STONE, 64));
		}
		handIn(s, Items.STONE, 9);
		fillUpWhenFetched(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 56, copperChest(helper).countItem(Items.STONE), "leftovers in the copper chest");
			assertEquals(helper, 192 - 55, chest(helper).countItem(Items.STONE), "nothing went back to the source chest");
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
		});
	}

	@GameTest(maxTicks = 400)
	public void withoutCopperChestLeftoversGoBackToStorage(GameTestHelper helper) {
		Setup s = setup(helper, true);
		for (int slot = 0; slot < 3; slot++) {
			chest(helper).setItem(slot, new ItemStack(Items.STONE, 64));
		}
		handIn(s, Items.STONE, 9);
		fillUpWhenFetched(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 192 + 1, chest(helper).countItem(Items.STONE), "everything back in the chest, sample included");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
		});
	}

	// ------------------------------------------------------------------ collecting dropped items

	@GameTest(maxTicks = 300)
	public void droppedItemsGoToTheCopperChest(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		chest(helper).setItem(0, new ItemStack(Items.ROTTEN_FLESH, 1));
		drop(helper, new ItemStack(Items.ROTTEN_FLESH, 5), DROP_POS);
		ItemEntity thrown = drop(helper, new ItemStack(Items.DIRT, 3), DROP_POS.add(1, 0, 0));
		thrown.setThrower(s.player);
		helper.succeedWhen(() -> {
			assertEquals(helper, 5, copperChest(helper).countItem(Items.ROTTEN_FLESH), "any item is collected");
			assertEquals(helper, 3, copperChest(helper).countItem(Items.DIRT), "including the owner's own");
			assertEquals(helper, 1, chest(helper).countItem(Items.ROTTEN_FLESH), "the normal storage is untouched");
		});
	}

	@GameTest(maxTicks = 200)
	public void withoutCopperChestNothingIsPickedUp(GameTestHelper helper) {
		Setup s = setup(helper, true);
		ItemEntity dirt = drop(helper, new ItemStack(Items.DIRT, 5), DROP_POS);
		helper.runAfterDelay(180, () -> {
			assertTrue(helper, dirt.isAlive(), "the item stays on the ground");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void itemsOutOfSightAreLeftAlone(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		BlockPos pocket = new BlockPos(6, 1, 6);
		for (BlockPos wall : List.of(pocket.north(), pocket.south(), pocket.east(), pocket.west(), pocket.above())) {
			helper.setBlock(wall, Blocks.STONE);
		}
		ItemEntity dirt = drop(helper, new ItemStack(Items.DIRT, 5), Vec3.atBottomCenterOf(pocket).add(0, 0.1, 0));
		helper.runAfterDelay(180, () -> {
			assertTrue(helper, dirt.isAlive(), "the walled-in item stays where it is");
			assertEquals(helper, 0, copperChest(helper).countItem(Items.DIRT), "dirt in the copper chest");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void itemsThrownByOtherPlayersAreIgnored(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		ServerPlayer other = helper.makeMockServerPlayerInLevel();
		other.snapTo(helper.absoluteVec(new Vec3(6.5, 1, 1.5)));
		ItemEntity thrown = drop(helper, new ItemStack(Items.STONE, 8), DROP_POS);
		thrown.setThrower(other);
		helper.runAfterDelay(200, () -> {
			assertTrue(helper, thrown.isAlive(), "the other player's item stays on the ground");
			assertEquals(helper, 0, copperChest(helper).countItem(Items.STONE), "stone in the copper chest");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void fullCopperChestLeavesItemsAtTheNoteBlock(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		Container copper = copperChest(helper);
		for (int slot = 0; slot < copper.getContainerSize(); slot++) {
			copper.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
		}
		ItemEntity dirt = drop(helper, new ItemStack(Items.DIRT, 4), DROP_POS);
		helper.succeedWhen(() -> {
			assertTrue(helper, !dirt.isAlive(), "the courier picked up the dirt");
			assertTrue(helper, cargo(s.allay).isEmpty(), "and left it again: " + courier(s.allay).describe());
			AABB home = new AABB(helper.absolutePos(COPPER_CHEST)).inflate(1.5);
			int left = helper.getLevel().getEntitiesOfClass(ItemEntity.class, home, item -> item.getItem().is(Items.DIRT))
				.stream().mapToInt(item -> item.getItem().getCount()).sum();
			assertEquals(helper, 4, left, "dirt left at the note block");
		});
	}

	// ------------------------------------------------------------------ items the player doesn't pick up

	@GameTest(maxTicks = 1000)
	public void missedItemsAreDeliveredAgain(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		inTheMiddle(helper, s);
		handIn(s, Items.STONE, 60); // the order is for 5: 4 more and the sample
		// The player ignores the first delivery, and only picks items up once the courier has gone back for them.
		boolean[] retried = {false};
		helper.onEachTick(() -> retried[0] |= !courier(s.allay).getOrders().isEmpty()
			&& courier(s.allay).getOrders().get(0).retries() == 1 && countIn(cargo(s.allay), Items.STONE) > 0);
		pickUpDeliveries(helper, s, () -> retried[0]);
		helper.succeedWhen(() -> {
			assertTrue(helper, retried[0], "the courier picked the missed stone up again: " + courier(s.allay).describe());
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 60, chest(helper).countItem(Items.STONE), "stone left in the chest");
			assertEquals(helper, 0, stoneOnTheGround(helper), "stone on the ground");
			assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "the order is done");
		});
	}

	@GameTest(maxTicks = 1500)
	public void missedItemsGoToTheDropOffAfterTwoRetries(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(COPPER_CHEST, Blocks.COPPER_CHEST.weathering().unaffected());
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		inTheMiddle(helper, s);
		handIn(s, Items.STONE, 60);
		int[] mostRetries = {0};
		helper.onEachTick(() -> courier(s.allay).getOrders().forEach(order -> mostRetries[0] = Math.max(mostRetries[0], order.retries())));
		helper.succeedWhen(() -> {
			assertEquals(helper, CourierBrain.MAX_RETRIES, mostRetries[0], "retries: " + courier(s.allay).describe() + where(helper, s));
			assertEquals(helper, 5, copperChest(helper).countItem(Items.STONE), "the missed stone is in the drop-off: " + courier(s.allay).describe()
				+ " ground=" + stoneOnTheGround(helper) + " cargo=" + countIn(cargo(s.allay), Items.STONE) + " player=" + count(s.player, Items.STONE) + " chest=" + chest(helper).countItem(Items.STONE) + where(helper, s));
			assertEquals(helper, 59, count(s.player, Items.STONE), "player stone");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
			assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "the order is closed");
		});
	}

	@GameTest(maxTicks = 1500)
	public void missedItemsWithoutDropOffStayOnTheGround(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		inTheMiddle(helper, s);
		handIn(s, Items.STONE, 60);
		int[] mostRetries = {0};
		helper.onEachTick(() -> courier(s.allay).getOrders().forEach(order -> mostRetries[0] = Math.max(mostRetries[0], order.retries())));
		helper.succeedWhen(() -> {
			assertEquals(helper, CourierBrain.MAX_RETRIES, mostRetries[0], "retries: " + courier(s.allay).describe() + where(helper, s));
			assertTrue(helper, courier(s.allay).getOrders().isEmpty(), "the order is closed");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
			assertEquals(helper, 5, stoneOnTheGround(helper), "the missed stone stays on the ground");
		});
	}

	/** Missed items land just past the player: keep them on the floor, in sight of the allay. */
	private static void inTheMiddle(GameTestHelper helper, Setup s) {
		s.player.snapTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
	}

	private static String where(GameTestHelper helper, Setup s) {
		AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).expandTowards(8, 8, 8).inflate(4);
		StringBuilder b = new StringBuilder(" allay=" + helper.relativeVec(s.allay.position()) + " player=" + helper.relativeVec(s.player.position()));
		helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, item -> true).forEach(item -> b.append(" item=" + item.getItem() + "@" + helper.relativeVec(item.position())));
		return b.toString();
	}

	private static int stoneOnTheGround(GameTestHelper helper) {
		AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).expandTowards(8, 8, 8).inflate(4);
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, item -> item.isAlive() && item.getItem().is(Items.STONE))
			.stream().mapToInt(item -> item.getItem().getCount()).sum();
	}

	// ------------------------------------------------------------------ giving the bundle back

	@GameTest(maxTicks = 20)
	public void takingTheBundleBackReturnsTheCargo(GameTestHelper helper) {
		Setup s = setup(helper, true);
		BundleContents.Mutable contents = new BundleContents.Mutable();
		contents.tryInsert(new ItemStack(Items.STONE, 12));
		s.allay.getMainHandItem().set(DataComponents.BUNDLE_CONTENTS, contents.toImmutable());
		s.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		s.allay.interact(s.player, InteractionHand.MAIN_HAND, s.allay.position());

		assertTrue(helper, s.allay.getMainHandItem().isEmpty(), "the allay is a normal allay again");
		ItemStack bundle = s.player.getInventory().getNonEquipmentItems().stream()
			.filter(stack -> stack.is(Items.BUNDLE)).findFirst().orElse(ItemStack.EMPTY);
		assertEquals(helper, 12, countIn(bundle.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY), Items.STONE),
			"items in the returned bundle");
		helper.succeed();
	}

	// ------------------------------------------------------------------ setup and helpers

	private record Setup(ServerPlayer player, Allay allay) {
	}

	/**
	 * Builds the test site. {@code linked}: null = plain allay, false = courier without a link, true = linked courier.
	 */
	private static Setup setup(GameTestHelper helper, Boolean linked) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		helper.setBlock(CHEST, Blocks.CHEST);
		helper.setBlock(NOTE_BLOCK, Blocks.NOTE_BLOCK);

		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(PLAYER_POS));
		player.setGameMode(GameType.SURVIVAL); // the mock player is in creative, where handing over items uses none up
		Allay allay = helper.spawn(EntityTypes.ALLAY, ALLAY_POS);

		if (linked != null) {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUNDLE));
			allay.interact(player, InteractionHand.MAIN_HAND, allay.position());
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			if (linked) {
				courier(allay).setHome(GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(NOTE_BLOCK)));
			}
		}
		return new Setup(player, allay);
	}

	/**
	 * The player holds {@code count} more of an item and right-clicks the courier with it. Whatever was in the hand
	 * before stays in the inventory.
	 */
	private static InteractionResult handIn(Setup s, Item item, int count) {
		ItemStack previous = s.player.getMainHandItem();
		s.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, count));
		InteractionResult result = s.allay.interact(s.player, InteractionHand.MAIN_HAND, s.allay.position());
		ItemStack left = s.player.getMainHandItem();
		s.player.setItemInHand(InteractionHand.MAIN_HAND, previous);
		if (!left.isEmpty()) {
			s.player.getInventory().add(left);
		}
		return result;
	}

	/**
	 * The player right-clicks the courier with {@code count} of an item, and the courier's answer is returned. Whatever
	 * isn't taken goes back into the player's inventory.
	 */
	private static CourierBrain.Offer offer(Setup s, ServerPlayer player, Item item, int count) {
		ItemStack previous = player.getMainHandItem();
		ItemStack held = new ItemStack(item, count);
		player.setItemInHand(InteractionHand.MAIN_HAND, held);
		CourierBrain.Offer result = courier(s.allay).offer(s.allay, player, held);
		player.setItemInHand(InteractionHand.MAIN_HAND, previous);
		if (!held.isEmpty()) {
			player.getInventory().add(held);
		}
		return result;
	}

	/**
	 * The mock player isn't ticked by a real connection, so let it pick up items thrown to it, with vanilla's pickup
	 * reach: deliveries must land at its feet.
	 */
	private static void pickUpDeliveries(GameTestHelper helper, Setup s) {
		pickUpDeliveries(helper, s, () -> true);
	}

	/** Like {@link #pickUpDeliveries(GameTestHelper, Setup)}, but only on ticks where {@code when} is true. */
	private static void pickUpDeliveries(GameTestHelper helper, Setup s, BooleanSupplier when) {
		helper.onEachTick(() -> {
			if (!when.getAsBoolean()) {
				return;
			}
			AABB reach = s.player.getBoundingBox().inflate(1.0, 0.5, 1.0);
			for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, reach)) {
				item.playerTouch(s.player);
			}
		});
	}

	/** Once the courier has fetched the stone, the player gets a full stack elsewhere: what it carries is left over. */
	private static void fillUpWhenFetched(GameTestHelper helper, Setup s) {
		boolean[] done = {false};
		helper.onEachTick(() -> {
			if (!done[0] && countIn(cargo(s.allay), Items.STONE) >= 56) {
				done[0] = true;
				s.player.getInventory().clearContent();
				s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 64));
			}
		});
	}

	private static ItemEntity drop(GameTestHelper helper, ItemStack stack, Vec3 relative) {
		Vec3 pos = helper.absoluteVec(relative);
		ItemEntity item = new ItemEntity(helper.getLevel(), pos.x, pos.y, pos.z, stack, 0, 0, 0);
		helper.getLevel().addFreshEntity(item);
		return item;
	}

	private static Container chest(GameTestHelper helper) {
		return helper.getBlockEntity(CHEST, ChestBlockEntity.class);
	}

	private static ItemStack shown(Setup s) {
		return ((CourierHolder) s.allay).courierAllays$getShownItem();
	}

	private static Container copperChest(GameTestHelper helper) {
		return helper.getBlockEntity(COPPER_CHEST, ChestBlockEntity.class);
	}

	private static Container barrel(GameTestHelper helper) {
		return helper.getBlockEntity(BARREL, BarrelBlockEntity.class);
	}

	private static CourierBrain courier(Allay allay) {
		return ((CourierHolder) allay).courierAllays$getCourier();
	}

	private static boolean homeIs(GameTestHelper helper, Setup s, BlockPos relative) {
		GlobalPos home = courier(s.allay).getHome();
		return home != null && home.pos().equals(helper.absolutePos(relative));
	}

	private static BundleContents cargo(Allay allay) {
		return allay.getMainHandItem().getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
	}

	private static int countIn(BundleContents contents, Item item) {
		return contents.itemCopies().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
	}

	private static int count(ServerPlayer player, Item item) {
		return player.getInventory().countItem(item);
	}

	private static void assertTrue(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, message);
	}

	private static void assertEquals(GameTestHelper helper, int expected, int actual, String what) {
		helper.assertTrue(expected == actual, what + ": expected " + expected + " but was " + actual);
	}
}
