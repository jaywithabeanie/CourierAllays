package com.jaywithabeanie.foundation;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.gradle.api.GradleException;

/** What GitHub does with a mod: testing commits and making releases. An interface, so tests can pretend to be GitHub. */
interface GitHub {
	/** Waits until GitHub has tested a commit. Fails when the tests do. */
	void waitForTests(String commit);

	/** The web address of a release. Fails when there is no such release. */
	String release(String tag);

	/** The real GitHub, through its own tool {@code gh}. */
	static GitHub of(Path dir) {
		return new GitHub() {
			private static final Duration TO_START = Duration.ofMinutes(5);
			private static final Duration TO_FINISH = Duration.ofMinutes(60);
			private static final Duration BETWEEN_LOOKS = Duration.ofSeconds(15);

			@Override
			public void waitForTests(String commit) {
				Instant start = Instant.now();
				while (true) {
					// Three lines, or nothing when it hasn't started yet. Without quotes, because Windows loses those on the way.
					String found = Commands.run(dir, List.of("gh", "run", "list", "--commit", commit, "--workflow", "build.yml",
							"--event", "push", "--limit", "1", "--json", "status,conclusion,url",
							"--jq", ".[] | [.status, .conclusion, .url] | .[]"));
					String[] run = found.split("\n");
					if (run[0].equals("completed")) {
						if (!run[1].equals("success")) {
							throw new GradleException("GitHub's tests didn't pass (" + run[1] + "): " + run[2]);
						}
						return;
					}
					Duration limit = found.isEmpty() ? TO_START : TO_FINISH;
					if (Duration.between(start, Instant.now()).compareTo(limit) > 0) {
						throw new GradleException(found.isEmpty()
								? "GitHub didn't start testing " + commit
								: "GitHub is still testing: " + run[run.length - 1]);
					}
					sleep();
				}
			}

			@Override
			public String release(String tag) {
				return Commands.run(dir, List.of("gh", "release", "view", tag, "--json", "url", "--jq", ".url"));
			}

			private static void sleep() {
				try {
					Thread.sleep(BETWEEN_LOOKS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					throw new GradleException("Stopped waiting for GitHub", e);
				}
			}
		};
	}
}
