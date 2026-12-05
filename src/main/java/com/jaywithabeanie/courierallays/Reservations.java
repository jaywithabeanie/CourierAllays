package com.jaywithabeanie.courierallays;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.item.Item;

/**
 * Keeps several couriers of the same player from fetching the same item at the same time.
 * Entries expire on their own, so an allay that unloads mid-trip never blocks an item forever.
 */
public final class Reservations {
	private static final long EXPIRY_TICKS = 20 * 30;
	private static final Map<UUID, Map<Item, Long>> RESERVED = new HashMap<>();

	private Reservations() {
	}

	public static boolean isReserved(UUID owner, Item item, long gameTime) {
		Map<Item, Long> items = RESERVED.get(owner);
		if (items == null) {
			return false;
		}
		Long until = items.get(item);
		return until != null && until > gameTime;
	}

	public static void reserve(UUID owner, Item item, long gameTime) {
		RESERVED.computeIfAbsent(owner, k -> new HashMap<>()).put(item, gameTime + EXPIRY_TICKS);
	}

	public static void release(UUID owner, Item item) {
		Map<Item, Long> items = RESERVED.get(owner);
		if (items != null) {
			items.remove(item);
			if (items.isEmpty()) {
				RESERVED.remove(owner);
			}
		}
	}

	public static void clear() {
		RESERVED.clear();
	}
}
