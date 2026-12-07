package com.jaywithabeanie.foundation;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.gradle.api.Action;
import org.gradle.api.Task;
import org.gradle.api.provider.Provider;

/** Runs first in {@code runClient}: copies the shared settings in and starts watching the game's options.txt. */
public class StartSharedOptions implements Action<Task> {
	private final Provider<SharedOptionsService> service;
	private final File central;
	private final File runOptions;

	public StartSharedOptions(Provider<SharedOptionsService> service, File central, File runOptions) {
		this.service = service;
		this.central = central;
		this.runOptions = runOptions;
	}

	@Override
	public void execute(Task task) {
		try {
			service.get().start(central.toPath(), runOptions.toPath());
		} catch (IOException e) {
			throw new UncheckedIOException("Could not prepare the shared settings", e);
		}
	}
}
