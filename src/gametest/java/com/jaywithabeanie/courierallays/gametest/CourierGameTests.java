package com.jaywithabeanie.courierallays.gametest;

import com.jaywithabeanie.courierallays.CourierBrain;
import com.jaywithabeanie.courierallays.CourierHolder;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.core.Direction;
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
 * with a note block next to it, a mock player and an allay. Run with {@code gradlew runGameTest}.
 */
public class CourierGameTests {
	private static final BlockPos CHEST = new BlockPos(1, 1, 1);
	private static final BlockPos NOTE_BLOCK = new BlockPos(1, 1, 3);
	private static final BlockPos BARREL = new BlockPos(6, 1, 1);
	private static final Vec3 PLAYER_POS = new Vec3(5.5, 1, 5.5);
	private static final Vec3 ALLAY_POS = new Vec3(4.5, 2, 4.5);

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
	public void redstoneNoteBlockDoesNotLink(GameTestHelper helper) {
		Setup s = setup(helper, false);
		helper.setBlock(NOTE_BLOCK.east(), Blocks.REDSTONE_BLOCK);
		helper.runAfterDelay(60, () -> {
			assertTrue(helper, courier(s.allay).getHome() == null, "redstone-played note blocks never link a courier");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 20)
	public void linkSurvivesSaveAndLoad(GameTestHelper helper) {
		Setup s = setup(helper, true);
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		s.allay.saveWithoutId(output);
		Allay copy = EntityTypes.ALLAY.create(helper.getLevel(), EntitySpawnReason.LOAD);
		copy.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
		assertTrue(helper, courier(copy).getHome() != null
			&& courier(copy).getHome().pos().equals(helper.absolutePos(NOTE_BLOCK)), "the link is saved with the allay");
		helper.succeed();
	}

	// ------------------------------------------------------------------ fetching

	@GameTest(maxTicks = 400)
	public void lowStackIsRefilledFromStorage(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 10));
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 10, chest(helper).countItem(Items.STONE), "stone left in the chest");
		});
	}

	@GameTest(maxTicks = 400)
	public void severalItemsComeInOneFairlySharedTrip(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		chest(helper).setItem(1, new ItemStack(Items.OAK_PLANKS, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 10));      // low: starts the trip
		s.player.getInventory().setItem(1, new ItemStack(Items.OAK_PLANKS, 20)); // below 32: topped up too
		pickUpDeliveries(helper, s);
		// The bundle (64) is shared: 32 each. After this one trip nothing is low any more.
		helper.succeedWhen(() -> {
			assertEquals(helper, 42, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 52, count(s.player, Items.OAK_PLANKS), "player planks");
		});
	}

	@GameTest(maxTicks = 400)
	public void stackThatRunsLowDuringTheWaitJoinsTheTrip(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		chest(helper).setItem(1, new ItemStack(Items.OAK_PLANKS, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 10));
		s.player.getInventory().setItem(1, new ItemStack(Items.OAK_PLANKS, 40)); // not low yet
		// Shortly after the trip is planned (but before the 2-second wait ends) the planks run low.
		helper.runAfterDelay(20, () -> s.player.getInventory().setItem(1, new ItemStack(Items.OAK_PLANKS, 20)));
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 42, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 52, count(s.player, Items.OAK_PLANKS), "player planks");
		});
	}

	@GameTest(maxTicks = 220)
	public void unstockedItemsAreNeverFetched(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.DIRT, 5));
		helper.runAfterDelay(200, () -> {
			assertEquals(helper, 5, count(s.player, Items.DIRT), "player dirt");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
			helper.succeed();
		});
	}

	// ------------------------------------------------------------------ used-up stacks

	@GameTest(maxTicks = 400)
	public void usedUpStackIsRefilled(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 40)); // plenty: no trip
		pickUpDeliveries(helper, s);
		helper.runAfterDelay(30, () -> useUp(s.player, Items.STONE, 40));
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 0, chest(helper).countItem(Items.STONE), "stone left in the chest");
		});
	}

	@GameTest(maxTicks = 260)
	public void thrownAwayStackIsNotRefilled(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 40));
		// Gone without the "times used" statistic going up, like throwing it away or storing it by hand.
		helper.runAfterDelay(30, () -> s.player.getInventory().setItem(0, ItemStack.EMPTY));
		helper.runAfterDelay(240, () -> {
			assertEquals(helper, 0, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 64, chest(helper).countItem(Items.STONE), "stone in the chest");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 500)
	public void stackUsedUpWhileBusyIsRefilledAfterwards(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 64));
		chest(helper).setItem(1, new ItemStack(Items.DIRT, 1));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 40));
		s.player.getInventory().setItem(1, new ItemStack(Items.DIRT, 64)); // so the cargo goes back to storage
		BundleContents.Mutable contents = new BundleContents.Mutable();
		contents.tryInsert(new ItemStack(Items.DIRT, 20));
		s.allay.getMainHandItem().set(DataComponents.BUNDLE_CONTENTS, contents.toImmutable());
		pickUpDeliveries(helper, s);
		helper.runAfterDelay(15, () -> useUp(s.player, Items.STONE, 40)); // while the courier is returning the dirt
		helper.succeedWhen(() -> {
			assertEquals(helper, 21, chest(helper).countItem(Items.DIRT), "dirt returned first");
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
		});
	}

	// ------------------------------------------------------------------ collecting dropped items

	@GameTest(maxTicks = 300)
	public void droppedItemGoesToStorageWhenPlayerHasPlenty(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 64));
		drop(helper, new ItemStack(Items.STONE, 10), new Vec3(4.5, 1.2, 2.5));
		helper.succeedWhen(() -> {
			assertEquals(helper, 11, chest(helper).countItem(Items.STONE), "stone in the chest");
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
		});
	}

	@GameTest(maxTicks = 300)
	public void droppedItemGoesToPlayerWhenLow(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 20)); // below the top-up threshold, not low
		drop(helper, new ItemStack(Items.STONE, 3), new Vec3(4.5, 1.2, 2.5));
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 23, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 1, chest(helper).countItem(Items.STONE), "stone in the chest");
		});
	}

	@GameTest(maxTicks = 200)
	public void junkIsLeftAlone(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
		ItemEntity dirt = drop(helper, new ItemStack(Items.DIRT, 5), new Vec3(4.5, 1.2, 2.5));
		helper.runAfterDelay(180, () -> {
			assertTrue(helper, dirt.isAlive(), "items the storage doesn't stock stay on the ground");
			assertEquals(helper, 0, chest(helper).countItem(Items.DIRT), "dirt in the chest");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void itemsThrownAwayByTheOwnerAreStoredNotReturned(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
		ItemEntity thrown = drop(helper, new ItemStack(Items.STONE, 8), new Vec3(4.5, 1.2, 2.5));
		thrown.setThrower(s.player);
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 9, chest(helper).countItem(Items.STONE), "stone in the chest");
			assertEquals(helper, 0, count(s.player, Items.STONE), "player stone");
		});
	}

	@GameTest(maxTicks = 300)
	public void itemsThrownByOtherPlayersAreIgnored(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
		ServerPlayer other = helper.makeMockServerPlayerInLevel();
		other.snapTo(helper.absoluteVec(new Vec3(6.5, 1, 1.5)));
		ItemEntity thrown = drop(helper, new ItemStack(Items.STONE, 8), new Vec3(4.5, 1.2, 2.5));
		thrown.setThrower(other);
		helper.runAfterDelay(200, () -> {
			assertTrue(helper, thrown.isAlive(), "the other player's item stays on the ground");
			assertEquals(helper, 1, chest(helper).countItem(Items.STONE), "stone in the chest");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 300)
	public void fullInventoryGetsNoDeliveries(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
		Inventory inventory = s.player.getInventory();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			inventory.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
		}
		drop(helper, new ItemStack(Items.STONE, 4), new Vec3(4.5, 1.2, 2.5));
		// The player has no stone, but also no room: it goes to storage instead of looping on the ground.
		helper.succeedWhen(() -> assertEquals(helper, 5, chest(helper).countItem(Items.STONE), "stone in the chest"));
	}

	@GameTest(maxTicks = 300)
	public void carriedItemGoesToStorageWhenPlayerHasPlenty(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
		s.player.getInventory().setItem(0, new ItemStack(Items.DIRT, 64)); // carried, but no chest holds dirt
		drop(helper, new ItemStack(Items.DIRT, 5), new Vec3(4.5, 1.2, 2.5));
		helper.succeedWhen(() -> {
			assertEquals(helper, 5, chest(helper).countItem(Items.DIRT), "dirt stored in a free slot");
			assertEquals(helper, 64, count(s.player, Items.DIRT), "player dirt");
		});
	}

	@GameTest(maxTicks = 300)
	public void carriedItemGoesToPlayerWhenLow(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.STONE, 1));
		s.player.getInventory().setItem(0, new ItemStack(Items.DIRT, 20));
		drop(helper, new ItemStack(Items.DIRT, 3), new Vec3(4.5, 1.2, 2.5));
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 23, count(s.player, Items.DIRT), "player dirt");
			assertEquals(helper, 0, chest(helper).countItem(Items.DIRT), "dirt in the chest");
		});
	}

	// ------------------------------------------------------------------ visiting the right container

	@GameTest(maxTicks = 400)
	public void refillOpensTheContainerHoldingTheItem(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.OAK_PLANKS, 64));
		helper.setBlock(BARREL, Blocks.BARREL);
		barrel(helper).setItem(0, new ItemStack(Items.STONE, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 10));
		pickUpDeliveries(helper, s);
		boolean[] barrelOpened = {false};
		helper.onEachTick(() -> barrelOpened[0] |= helper.getBlockState(BARREL).getValue(BarrelBlock.OPEN));
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone");
			assertEquals(helper, 10, barrel(helper).countItem(Items.STONE), "stone left in the barrel");
			assertEquals(helper, 64, chest(helper).countItem(Items.OAK_PLANKS), "the chest is untouched");
			assertTrue(helper, barrelOpened[0], "the courier opened the barrel");
			assertTrue(helper, !helper.getBlockState(BARREL).getValue(BarrelBlock.OPEN), "and closed it again");
		});
	}

	@GameTest(maxTicks = 300)
	public void returnGoesToTheContainerThatHoldsTheItem(GameTestHelper helper) {
		Setup s = setup(helper, true);
		chest(helper).setItem(0, new ItemStack(Items.DIRT, 1));
		helper.setBlock(BARREL, Blocks.BARREL);
		barrel(helper).setItem(0, new ItemStack(Items.STONE, 1));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 64));
		drop(helper, new ItemStack(Items.STONE, 10), new Vec3(4.5, 1.2, 2.5));
		helper.succeedWhen(() -> {
			assertEquals(helper, 11, barrel(helper).countItem(Items.STONE), "stone in the barrel");
			assertEquals(helper, 0, chest(helper).countItem(Items.STONE), "stone in the chest");
			assertTrue(helper, !helper.getBlockState(BARREL).getValue(BarrelBlock.OPEN), "the barrel is closed again");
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
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 10));
		pickUpDeliveries(helper, s);
		helper.succeedWhen(() -> {
			assertEquals(helper, 64, count(s.player, Items.STONE), "player stone, taken from both halves");
			int left = chest(helper).countItem(Items.STONE) + helper.getBlockEntity(CHEST.east(), ChestBlockEntity.class).countItem(Items.STONE);
			assertEquals(helper, 6, left, "stone left in the double chest");
		});
	}

	@GameTest(maxTicks = 600)
	public void removedContainerIsSkipped(GameTestHelper helper) {
		Setup s = setup(helper, true);
		helper.setBlock(BARREL, Blocks.BARREL);
		barrel(helper).setItem(0, new ItemStack(Items.STONE, 64));
		s.player.getInventory().setItem(0, new ItemStack(Items.STONE, 10));
		pickUpDeliveries(helper, s);
		// The barrel disappears while the courier is on its way; later the chest gets stone.
		// (It's emptied first: breaking a barrel would spill its items, which the courier would tidy up.)
		int[] takenFromBarrel = {0};
		helper.runAfterDelay(52, () -> {
			takenFromBarrel[0] = 64 - barrel(helper).countItem(Items.STONE);
			barrel(helper).clearContent();
			helper.setBlock(BARREL, Blocks.AIR);
		});
		helper.runAfterDelay(70, () -> chest(helper).setItem(0, new ItemStack(Items.STONE, 64)));
		// Thrown items that miss the (unmoving) mock player are collected and stored again, so check the totals.
		helper.succeedWhen(() -> {
			assertTrue(helper, count(s.player, Items.STONE) >= 32, "the player got stone: " + count(s.player, Items.STONE)
				+ " (" + courier(s.allay).describe() + ")");
			assertEquals(helper, 74 + takenFromBarrel[0], count(s.player, Items.STONE) + chest(helper).countItem(Items.STONE),
				"stone in player + chest");
			assertTrue(helper, cargo(s.allay).isEmpty(), "the courier carries nothing");
		});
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
		ItemStack bundle = List.of(s.player.getInventory().getNonEquipmentItems().toArray(new ItemStack[0])).stream()
			.filter(stack -> stack.is(Items.BUNDLE)).findFirst().orElse(ItemStack.EMPTY);
		assertEquals(helper, 12, bundle.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY)
			.itemCopies().mapToInt(ItemStack::getCount).sum(), "items in the returned bundle");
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

	/** The mock player isn't ticked by a real connection, so let it pick up items thrown to it. */
	private static void pickUpDeliveries(GameTestHelper helper, Setup s) {
		helper.onEachTick(() -> {
			AABB reach = s.player.getBoundingBox().inflate(1.0, 0.5, 1.0);
			for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, reach)) {
				item.playerTouch(s.player);
			}
		});
	}

	/** Simulates placing every one of an item: the stack disappears and the "times used" statistic goes up. */
	private static void useUp(ServerPlayer player, Item item, int amount) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (inventory.getItem(slot).is(item)) {
				inventory.setItem(slot, ItemStack.EMPTY);
			}
		}
		player.awardStat(Stats.ITEM_USED.get(item), amount);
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
