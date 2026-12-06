package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class ContainerMemoryTest extends MinecraftTest {
	private static final long MEMORY = 6000;
	private static final ItemStack STONE = new ItemStack(Items.STONE);
	private static final ItemStack DIRT = new ItemStack(Items.DIRT);

	private static BlockPos pos(int i) {
		return new BlockPos(i, 0, 0);
	}

	private static List<BlockPos> positions(int count) {
		return java.util.stream.IntStream.range(0, count).mapToObj(ContainerMemoryTest::pos).toList();
	}

	@Test
	void containersBelievedToHoldTheItemComeFirstMostRecentFirst() {
		ContainerMemory memory = new ContainerMemory(0);
		memory.remember(pos(3), List.of(STONE), 10);
		memory.remember(pos(1), List.of(STONE, DIRT), 20);
		memory.remember(pos(0), List.of(DIRT), 30);

		List<BlockPos> order = memory.searchOrder(positions(5), STONE, 40, MEMORY, RandomSource.create(1));

		assertEquals(List.of(pos(1), pos(3)), order.subList(0, 2), "believed to hold stone, newest first");
		assertEquals(Set.of(pos(2), pos(4)), new HashSet<>(order.subList(2, 4)), "then the unknown ones");
		assertEquals(pos(0), order.get(4), "the one believed to hold only dirt comes last");
	}

	@Test
	void withoutMemoryEveryContainerIsACandidateInRandomOrder() {
		ContainerMemory memory = new ContainerMemory(0);
		List<BlockPos> candidates = positions(8);
		List<BlockPos> first = memory.searchOrder(candidates, STONE, 0, MEMORY, RandomSource.create(1));
		List<BlockPos> second = memory.searchOrder(candidates, STONE, 0, MEMORY, RandomSource.create(2));
		assertEquals(Set.copyOf(candidates), Set.copyOf(first));
		assertEquals(8, first.size());
		assertNotEquals(first, second, "different seeds search in a different order");
	}

	@Test
	void onlyTheCandidatesAreReturned() {
		ContainerMemory memory = new ContainerMemory(0);
		memory.remember(pos(9), List.of(STONE), 0);
		assertEquals(List.of(pos(0)), memory.searchOrder(List.of(pos(0)), STONE, 1, MEMORY, RandomSource.create(1)),
			"remembered containers that aren't candidates (removed, already opened) are skipped");
	}

	@Test
	void memoriesFade() {
		ContainerMemory memory = new ContainerMemory(0);
		memory.remember(pos(0), List.of(DIRT), 0);
		memory.remember(pos(1), List.of(STONE), 100);
		memory.searchOrder(positions(2), STONE, MEMORY + 50, MEMORY, RandomSource.create(1));
		assertEquals(1, memory.size(), "the oldest memory is forgotten");
	}

	@Test
	void zeroMemoryTimeRemembersNothing() {
		ContainerMemory memory = new ContainerMemory(0);
		memory.remember(pos(0), List.of(STONE), 10);
		memory.searchOrder(positions(1), STONE, 10, 0, RandomSource.create(1));
		assertEquals(0, memory.size());
	}

	@Test
	void onlyTheLastFewContainersAreRemembered() {
		ContainerMemory memory = new ContainerMemory(0);
		for (int i = 0; i < ContainerMemory.CAPACITY + 3; i++) {
			memory.remember(pos(i), List.of(STONE), i);
		}
		assertEquals(ContainerMemory.CAPACITY, memory.size());
		List<BlockPos> order = memory.searchOrder(List.of(pos(0), pos(7)), STONE, 10, MEMORY, RandomSource.create(1));
		assertEquals(pos(7), order.get(0), "the newest is still remembered");
	}

	@Test
	void rememberingAgainRefreshesAContainer() {
		ContainerMemory memory = new ContainerMemory(0);
		memory.remember(pos(0), List.of(STONE), 0);
		for (int i = 1; i < ContainerMemory.CAPACITY; i++) {
			memory.remember(pos(i), List.of(DIRT), i);
		}
		memory.remember(pos(0), List.of(DIRT), 10); // looked again: the stone is gone
		memory.remember(pos(99), List.of(DIRT), 11); // pushes out the oldest, which is no longer pos(0)
		List<BlockPos> order = memory.searchOrder(List.of(pos(0)), STONE, 12, MEMORY, RandomSource.create(1));
		assertEquals(List.of(pos(0)), order);
		assertEquals(ContainerMemory.CAPACITY, memory.size());
	}

	@Test
	void anAllayThatAlwaysMisremembersLooksInTheWrongPlaceFirst() {
		ContainerMemory memory = new ContainerMemory(1);
		memory.remember(pos(0), List.of(STONE), 0);
		memory.remember(pos(1), List.of(DIRT), 0);
		List<BlockPos> order = memory.searchOrder(positions(2), STONE, 1, MEMORY, RandomSource.create(1));
		assertEquals(List.of(pos(1), pos(0)), order);
	}

	@Test
	void misrememberingHappensSometimes() {
		int wrongFirst = 0;
		RandomSource random = RandomSource.create(42);
		for (int i = 0; i < 200; i++) {
			ContainerMemory memory = new ContainerMemory();
			memory.remember(pos(0), List.of(STONE), 0);
			memory.remember(pos(1), List.of(DIRT), 0);
			if (!memory.searchOrder(positions(2), STONE, 1, MEMORY, random).get(0).equals(pos(0))) {
				wrongFirst++;
			}
		}
		assertTrue(wrongFirst > 10 && wrongFirst < 100, "wrong first " + wrongFirst + " of 200 times");
	}
}
