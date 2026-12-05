package com.jaywithabeanie.courierallays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ReservationsTest extends MinecraftTest {
	private final UUID player = UUID.randomUUID();
	private final UUID otherPlayer = UUID.randomUUID();

	@AfterEach
	void clear() {
		Reservations.clear();
	}

	@Test
	void reservedItemsArePerPlayer() {
		Reservations.reserve(player, Items.STONE, 100);
		assertTrue(Reservations.isReserved(player, Items.STONE, 101));
		assertFalse(Reservations.isReserved(player, Items.DIRT, 101));
		assertFalse(Reservations.isReserved(otherPlayer, Items.STONE, 101));
	}

	@Test
	void reservationsExpire() {
		Reservations.reserve(player, Items.STONE, 100);
		assertTrue(Reservations.isReserved(player, Items.STONE, 100 + 20 * 30 - 1));
		assertFalse(Reservations.isReserved(player, Items.STONE, 100 + 20 * 30));
	}

	@Test
	void releaseAndClearRemoveReservations() {
		Reservations.reserve(player, Items.STONE, 0);
		Reservations.reserve(player, Items.DIRT, 0);
		Reservations.release(player, Items.STONE);
		assertFalse(Reservations.isReserved(player, Items.STONE, 1));
		assertTrue(Reservations.isReserved(player, Items.DIRT, 1));
		Reservations.clear();
		assertFalse(Reservations.isReserved(player, Items.DIRT, 1));
	}
}
