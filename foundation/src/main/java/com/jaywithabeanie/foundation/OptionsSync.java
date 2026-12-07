package com.jaywithabeanie.foundation;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Shares Minecraft's client settings (options.txt) between every mod and the Playground.
 *
 * <p>There is one central options.txt. Before a game launches, the central file is copied into the game's run folder;
 * that copy is the game's <em>baseline</em>. Whenever the game rewrites its options.txt, only the settings that differ
 * from the baseline (the ones changed in <em>that</em> game) are merged into the central file. So two games open at the
 * same time never undo each other's changes, whatever order they close in, and a game that rewrites its old values
 * on shutdown changes nothing.
 *
 * <p>An options.txt line is {@code key:value}; the value may contain more colons. Line order is kept.
 */
public final class OptionsSync {
	private OptionsSync() {
	}

	/** Parses options.txt lines into an ordered key → value map. Lines without a colon are skipped. */
	public static LinkedHashMap<String, String> parse(List<String> lines) {
		LinkedHashMap<String, String> options = new LinkedHashMap<>();
		for (String line : lines) {
			int colon = line.indexOf(':');
			if (colon > 0) {
				options.put(line.substring(0, colon), line.substring(colon + 1));
			}
		}
		return options;
	}

	public static List<String> format(Map<String, String> options) {
		List<String> lines = new ArrayList<>(options.size());
		options.forEach((key, value) -> lines.add(key + ":" + value));
		return lines;
	}

	public static LinkedHashMap<String, String> read(Path file) throws IOException {
		if (!Files.isRegularFile(file)) {
			return new LinkedHashMap<>();
		}
		return parse(Files.readAllLines(file, StandardCharsets.UTF_8));
	}

	/**
	 * Keys that describe one game's own state rather than a preference, so they are never shared. {@code startedCleanly}
	 * is Minecraft's crash detection: it is false while a game runs, and sharing it would make other games think they
	 * crashed.
	 */
	public static final Set<String> PER_GAME_KEYS = Set.of("startedCleanly");

	/** {@code options} without the per-game keys. */
	public static LinkedHashMap<String, String> shared(Map<String, String> options) {
		LinkedHashMap<String, String> shared = new LinkedHashMap<>(options);
		shared.keySet().removeAll(PER_GAME_KEYS);
		return shared;
	}

	/** The shared settings in {@code current} that are new or different compared to {@code baseline}. */
	public static LinkedHashMap<String, String> changes(Map<String, String> baseline, Map<String, String> current) {
		LinkedHashMap<String, String> changed = new LinkedHashMap<>();
		shared(current).forEach((key, value) -> {
			if (!Objects.equals(baseline.get(key), value)) {
				changed.put(key, value);
			}
		});
		return changed;
	}

	/** {@code central} with {@code changes} applied: changed keys keep their place, new keys go at the end. */
	public static LinkedHashMap<String, String> merge(Map<String, String> central, Map<String, String> changes) {
		LinkedHashMap<String, String> merged = shared(central);
		merged.putAll(shared(changes));
		return merged;
	}

	/**
	 * Called just before a game launches. Copies the central settings over the game's options.txt (keeping the game's own
	 * per-game keys) and returns that content as the baseline. If there is no central file yet, the game's own options.txt
	 * (if any) becomes the central file.
	 */
	public static LinkedHashMap<String, String> prepareLaunch(Path central, Path runOptions) throws IOException {
		try (Lock ignored = lock(central)) {
			LinkedHashMap<String, String> own = read(runOptions);
			if (Files.isRegularFile(central)) {
				LinkedHashMap<String, String> launch = shared(read(central));
				own.forEach((key, value) -> {
					if (PER_GAME_KEYS.contains(key)) {
						launch.put(key, value);
					}
				});
				writeAtomically(runOptions, format(launch));
				return launch;
			}
			if (!own.isEmpty()) {
				writeAtomically(central, format(shared(own)));
			}
			return own;
		}
	}

	/**
	 * Called whenever the game has rewritten its options.txt. Merges the settings changed since {@code baseline} into the
	 * central file and returns the new baseline (the game's current settings). Does nothing if nothing changed.
	 */
	public static LinkedHashMap<String, String> pushChanges(Map<String, String> baseline, Path runOptions, Path central)
			throws IOException {
		LinkedHashMap<String, String> current = read(runOptions);
		if (current.isEmpty()) {
			// Missing or mid-write; try again on the next change.
			return new LinkedHashMap<>(baseline);
		}
		LinkedHashMap<String, String> changed = changes(baseline, current);
		if (!changed.isEmpty()) {
			try (Lock ignored = lock(central)) {
				writeAtomically(central, format(merge(read(central), changed)));
			}
		}
		return current;
	}

	/** Locks a sidecar file next to {@code central}, so games saving at the same moment take turns. */
	static Lock lock(Path central) throws IOException {
		Path lockFile = central.resolveSibling(central.getFileName() + ".lock");
		Files.createDirectories(lockFile.toAbsolutePath().getParent());
		FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
		try {
			channel.lock();
		} catch (IOException | RuntimeException e) {
			channel.close();
			throw e;
		}
		return channel::close; // closing the channel releases the lock
	}

	/** Writes to a temp file and renames it over the target, so a reader never sees a half-written file. */
	static void writeAtomically(Path target, List<String> lines) throws IOException {
		Path dir = target.toAbsolutePath().getParent();
		Files.createDirectories(dir);
		Path temp = Files.createTempFile(dir, target.getFileName().toString(), ".tmp");
		try {
			Files.write(temp, lines, StandardCharsets.UTF_8);
			moveWithRetry(temp, target);
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	// OneDrive and virus scanners can hold a file for a moment; retry a few times before giving up.
	private static void moveWithRetry(Path from, Path to) throws IOException {
		for (int attempt = 1; ; attempt++) {
			try {
				try {
					Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				} catch (AtomicMoveNotSupportedException e) {
					Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
				}
				return;
			} catch (AccessDeniedException e) {
				if (attempt >= 10) {
					throw e;
				}
			} catch (FileSystemException e) {
				if (attempt >= 10) {
					throw e;
				}
			}
			try {
				Thread.sleep(50L * attempt);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IOException("interrupted while saving " + to, e);
			}
		}
	}

	/** A held lock; closing it releases the lock. */
	interface Lock extends AutoCloseable {
		@Override
		void close() throws IOException;
	}
}
