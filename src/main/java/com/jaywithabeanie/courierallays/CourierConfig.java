package com.jaywithabeanie.courierallays;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Server-side settings, stored in config/courier_allays.json.
 */
public final class CourierConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(CourierAllays.MOD_ID + ".json");

	private static CourierConfig instance = new CourierConfig();

	/** Max distance (blocks) between the player and the linked note block for deliveries to work. */
	public int maxDistance = 64;
	/** Radius (blocks) around the linked note block in which chests, barrels and shulker boxes count as storage. */
	public int storageRadius = 8;
	/** Ticks the courier waits after being handed an item, so more items can join the same errand. */
	public int orderWaitTicks = 60;
	/** How long (seconds) the courier remembers what it saw in a container. */
	public int containerMemorySeconds = 300;

	public static CourierConfig get() {
		return instance;
	}

	public static void load() {
		CourierConfig loaded = null;
		if (Files.exists(FILE)) {
			try (Reader reader = Files.newBufferedReader(FILE)) {
				loaded = GSON.fromJson(reader, CourierConfig.class);
			} catch (Exception e) {
				CourierAllays.LOGGER.error("Could not read {}, using defaults", FILE, e);
			}
		}

		instance = loaded != null ? loaded : new CourierConfig();
		instance.sanitize();
		save();
	}

	/** Clamps every value to a sensible range. Package-private for tests. */
	void sanitize() {
		maxDistance = Math.max(8, maxDistance);
		storageRadius = Math.clamp(storageRadius, 1, 16);
		orderWaitTicks = Math.clamp(orderWaitTicks, 0, 200);
		containerMemorySeconds = Math.clamp(containerMemorySeconds, 0, 3600);
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(instance, writer);
			}
		} catch (IOException e) {
			CourierAllays.LOGGER.error("Could not write {}", FILE, e);
		}
	}
}
