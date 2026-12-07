package com.jaywithabeanie.foundation;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;

/** Finalizer of {@code runClient} (runs even after a crash): stops watching and saves any last changes. */
@UntrackedTask(because = "Saves the shared settings every time the game closes")
public abstract class StopSharedOptions extends DefaultTask {
	@Internal
	public abstract Property<SharedOptionsService> getService();

	@Internal
	public abstract RegularFileProperty getRunOptions();

	@TaskAction
	public void stop() {
		getService().get().stop(getRunOptions().get().getAsFile().toPath());
	}
}
