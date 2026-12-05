package com.jaywithabeanie.courierallays;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CourierAllays implements ModInitializer {
	public static final String MOD_ID = "courier_allays";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		CourierConfig.load();
		// Re-read the config on every server start, so owners can edit it between restarts.
		ServerLifecycleEvents.SERVER_STARTING.register(server -> CourierConfig.load());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> Reservations.clear());
		LOGGER.info("Courier Allays loaded");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
