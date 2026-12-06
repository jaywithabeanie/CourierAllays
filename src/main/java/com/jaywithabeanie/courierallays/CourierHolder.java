package com.jaywithabeanie.courierallays;

import net.minecraft.world.item.ItemStack;

/**
 * Implemented by every allay (via mixin) to give access to its courier behaviour.
 */
public interface CourierHolder {
	CourierBrain courierAllays$getCourier();

	/**
	 * The item the courier holds up instead of its bundle right after being handed it; empty otherwise. Synced to
	 * clients, purely visual.
	 */
	ItemStack courierAllays$getShownItem();

	void courierAllays$setShownItem(ItemStack stack);
}
