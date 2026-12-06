package com.jaywithabeanie.courierallays;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * What a courier remembers about the containers it opened. An allay has a small, unreliable memory: it only remembers
 * the last few containers, forgets them after a while, and sometimes misremembers what was inside. It has no world
 * access, so it can be unit-tested.
 */
public final class ContainerMemory {
	/** How many containers an allay remembers at once. */
	public static final int CAPACITY = 5;
	/** The chance that a remembered fact ("this one has it", "this one hasn't") is recalled the wrong way round. */
	public static final float MISREMEMBER_CHANCE = 0.2F;

	private record Entry(List<ItemStack> contents, long seenAt) {
	}

	/** Oldest first: re-remembering a container moves it to the end. */
	private final Map<BlockPos, Entry> entries = new LinkedHashMap<>();
	private final float misrememberChance;

	public ContainerMemory() {
		this(MISREMEMBER_CHANCE);
	}

	/** Package-private for tests, which need a memory that never (0) or always (1) misremembers. */
	ContainerMemory(float misrememberChance) {
		this.misrememberChance = misrememberChance;
	}

	/** Remembers what's in a container right now ({@link Storage#stockIndex} style: one prototype per item). */
	public void remember(BlockPos pos, List<ItemStack> contents, long now) {
		entries.remove(pos);
		List<ItemStack> copy = new ArrayList<>(contents.size());
		for (ItemStack stack : contents) {
			copy.add(stack.copyWithCount(1));
		}
		entries.put(pos.immutable(), new Entry(copy, now));
		while (entries.size() > CAPACITY) {
			entries.remove(entries.keySet().iterator().next());
		}
	}

	/**
	 * The order in which to open the candidate containers when looking for an item: first those it believes hold it
	 * (most recently seen first), then those it knows nothing about, then those it believes don't hold it. The last two
	 * groups are shuffled. Each belief can be misremembered.
	 */
	public List<BlockPos> searchOrder(List<BlockPos> candidates, ItemStack wanted, long now, long memoryTicks, RandomSource random) {
		forgetOlderThan(now - memoryTicks);
		List<BlockPos> believedHas = new ArrayList<>();
		List<BlockPos> unknown = new ArrayList<>();
		List<BlockPos> believedNot = new ArrayList<>();
		for (BlockPos pos : candidates) {
			Entry entry = entries.get(pos);
			if (entry == null) {
				unknown.add(pos);
				continue;
			}
			boolean has = Storage.indexContains(entry.contents(), wanted);
			if (random.nextFloat() < misrememberChance) {
				has = !has;
			}
			(has ? believedHas : believedNot).add(pos);
		}
		believedHas.sort(Comparator.comparingLong((BlockPos pos) -> entries.get(pos).seenAt()).reversed());
		shuffle(unknown, random);
		shuffle(believedNot, random);

		List<BlockPos> order = new ArrayList<>(candidates.size());
		order.addAll(believedHas);
		order.addAll(unknown);
		order.addAll(believedNot);
		return order;
	}

	/** How many containers are remembered right now (for tests and debugging). */
	public int size() {
		return entries.size();
	}

	public void clear() {
		entries.clear();
	}

	private void forgetOlderThan(long time) {
		entries.values().removeIf(entry -> entry.seenAt() <= time);
	}

	private static <T> void shuffle(List<T> list, RandomSource random) {
		for (int i = list.size() - 1; i > 0; i--) {
			int j = random.nextInt(i + 1);
			list.set(i, list.set(j, list.get(i)));
		}
	}
}
