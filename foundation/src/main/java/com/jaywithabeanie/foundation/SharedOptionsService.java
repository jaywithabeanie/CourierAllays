package com.jaywithabeanie.foundation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.gradle.api.logging.Logger;
import org.gradle.api.logging.Logging;
import org.gradle.api.services.BuildService;
import org.gradle.api.services.BuildServiceParameters;

/**
 * Watches the options.txt of every running game while Gradle runs it, and saves each changed setting to the central
 * file right away (see {@link OptionsSync}). One watcher per game run folder. Closing the service (end of the Gradle
 * build, also after a crash) stops every watcher with a final save.
 */
public abstract class SharedOptionsService implements BuildService<BuildServiceParameters.None>, AutoCloseable {
	public static final String NAME = "beaniesSharedOptions";
	private static final Logger LOGGER = Logging.getLogger(SharedOptionsService.class);
	private static final long POLL_MILLIS = 500;

	private final Map<Path, Watcher> watchers = new ConcurrentHashMap<>();

	public void start(Path central, Path runOptions) throws IOException {
		stop(runOptions);
		LinkedHashMap<String, String> baseline = OptionsSync.prepareLaunch(central, runOptions);
		Watcher watcher = new Watcher(central, runOptions, baseline);
		watchers.put(runOptions, watcher);
		watcher.start();
		LOGGER.lifecycle("Shared settings: using {}", central);
	}

	public void stop(Path runOptions) {
		Watcher watcher = watchers.remove(runOptions);
		if (watcher != null) {
			watcher.finish();
		}
	}

	@Override
	public void close() {
		watchers.keySet().forEach(this::stop);
	}

	private static final class Watcher extends Thread {
		private final Path central;
		private final Path runOptions;
		private Map<String, String> baseline;
		private volatile boolean running = true;
		private Stamp lastSaved;

		Watcher(Path central, Path runOptions, Map<String, String> baseline) {
			super("Beanie's shared settings: " + runOptions);
			setDaemon(true);
			this.central = central;
			this.runOptions = runOptions;
			this.baseline = baseline;
			this.lastSaved = Stamp.of(runOptions);
		}

		@Override
		public void run() {
			Stamp previous = lastSaved;
			while (running) {
				try {
					Thread.sleep(POLL_MILLIS);
				} catch (InterruptedException e) {
					break;
				}
				Stamp now = Stamp.of(runOptions);
				// Save once the file stopped changing (same stamp twice), so a half-written file is never read.
				if (now != null && now.equals(previous) && !now.equals(lastSaved)) {
					push();
					lastSaved = now;
				}
				previous = now;
			}
		}

		void finish() {
			running = false;
			interrupt();
			try {
				join(5000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			push();
		}

		private synchronized void push() {
			try {
				Map<String, String> before = baseline;
				baseline = OptionsSync.pushChanges(baseline, runOptions, central);
				Map<String, String> changed = OptionsSync.changes(before, baseline);
				if (!changed.isEmpty()) {
					LOGGER.lifecycle("Shared settings: saved {}", changed.keySet());
				}
			} catch (IOException e) {
				LOGGER.warn("Shared settings: could not save {} to {}: {}", runOptions, central, e.toString());
			}
		}
	}

	private record Stamp(FileTime modified, long size) {
		static Stamp of(Path file) {
			try {
				return new Stamp(Files.getLastModifiedTime(file), Files.size(file));
			} catch (IOException e) {
				return null;
			}
		}
	}
}
