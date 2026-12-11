package com.jaywithabeanie.foundation;

import java.io.IOException;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/** One of the commands for versions: {@code startVersion}, {@code renameVersion}, {@code checkVersion} or {@code finishVersion}. */
@DisableCachingByDefault(because = "It changes or looks at the Git repository")
public abstract class VersionTask extends DefaultTask {
	/** What a command does. */
	public enum Step { START, RENAME, CHECK, FINISH }

	@Input
	public abstract Property<Step> getStep();

	/** The number of the version, for starting and renaming. */
	@Input
	@Optional
	public abstract Property<String> getTo();

	/** The mod's folder. */
	@Internal
	public abstract DirectoryProperty getMod();

	@TaskAction
	public void run() throws IOException {
		Path dir = getMod().get().getAsFile().toPath();
		ModVersions versions = new ModVersions(dir, GitHub.of(dir));
		String to = getTo().getOrElse("");
		getLogger().quiet(switch (getStep().get()) {
			case START -> versions.start(to);
			case RENAME -> versions.rename(to);
			case CHECK -> versions.check();
			case FINISH -> versions.finish();
		});
	}
}
