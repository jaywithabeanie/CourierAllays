package com.jaywithabeanie.foundation;

import java.io.IOException;
import java.util.List;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/** The command {@code checkDocs}, which is also part of {@code build}. Fails when something in the docs is wrong. */
@DisableCachingByDefault(because = "It's faster than looking up whether something changed")
public abstract class DocsTask extends DefaultTask {
	/** The mod's folder. */
	@Internal
	public abstract DirectoryProperty getMod();

	@TaskAction
	public void run() throws IOException {
		List<String> problems = DocsCheck.problems(getMod().get().getAsFile().toPath());
		if (!problems.isEmpty()) {
			throw new GradleException("The docs aren't right:\n- " + String.join("\n- ", problems));
		}
	}
}
