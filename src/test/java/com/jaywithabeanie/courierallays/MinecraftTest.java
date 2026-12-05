package com.jaywithabeanie.courierallays;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;

/**
 * Base class for unit tests that use Minecraft classes. Bootstraps the registries once and binds item components
 * (max stack size etc.), which since 26.x normally only happens when a world's data is loaded.
 */
public abstract class MinecraftTest {
	private static boolean ready;

	@BeforeAll
	static synchronized void bootstrapMinecraft() {
		if (ready) {
			return;
		}
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		HolderLookup.Provider registries = VanillaRegistries.createReloadableLookup(VanillaRegistries.createWorldLookup());
		BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(registries).forEach(DataComponentInitializers.PendingComponents::apply);
		ready = true;
	}
}
