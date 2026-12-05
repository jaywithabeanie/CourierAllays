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
	/** A stack counts as "low" below this amount (scaled down for items that stack to 16). */
	public int refillThreshold = 16;
	/** Radius (blocks) around the linked note block in which chests, barrels and shulker boxes count as storage. */
	public int storageRadius = 8;
	/** Radius (blocks) around the player in which the courier collects dropped items. */
	public int collectRadius = 32;
	/** Once a stack runs low, the trip also tops up every stocked item below this amount (scaled like the threshold). */
	public int topUpThreshold = 32;
	/** Ticks to wait after the first low stack before leaving, so stacks that run low meanwhile join the same trip. */
	public int batchDelayTicks = 40;
	/** How long (seconds) an item the player used up completely is still refilled. 0 turns this off. */
	public int usedUpMemorySeconds = 180;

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
		refillThreshold = Math.clamp(refillThreshold, 1, 64);
		topUpThreshold = Math.clamp(topUpThreshold, refillThreshold, 64);
		storageRadius = Math.clamp(storageRadius, 1, 16);
		collectRadius = Math.clamp(collectRadius, 1, 64);
		batchDelayTicks = Math.clamp(batchDelayTicks, 0, 200);
		usedUpMemorySeconds = Math.clamp(usedUpMemorySeconds, 0, 3600);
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
