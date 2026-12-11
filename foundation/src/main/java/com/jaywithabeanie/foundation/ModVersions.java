package com.jaywithabeanie.foundation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;

/**
 * Starts, checks and releases versions of a mod. Every version is made on its own branch, {@code release/1.2.3}. Merging
 * that into {@code main} makes GitHub release it (the mod's {@code .github/workflows/build.yml}).
 */
final class ModVersions {
	private static final String MAIN = "main";
	private static final Pattern VERSION_LINE = Pattern.compile("(?m)^version=(.*)$");

	private final Path dir;
	private final Git git;
	private final GitHub github;

	ModVersions(Path dir, GitHub github) {
		this.dir = dir;
		this.git = new Git(dir);
		this.github = github;
	}

	/** Makes the branch of a new version from the newest {@code main}. Returns what to tell the user. */
	String start(String to) throws IOException {
		Version version = wanted(to);
		if (git.hasChanges()) {
			throw new GradleException("There are changes that aren't committed yet.");
		}
		git.fetch();
		refuseUsed(version);
		// --no-track, or Git would see main as the place to push this branch to.
		git.run("switch", "--quiet", "--no-track", "--create", version.branch(), "origin/" + MAIN);
		Path changelog = dir.resolve(version.changelog());
		Files.createDirectories(changelog.getParent());
		if (Files.notExists(changelog)) {
			Files.createFile(changelog);
		}
		writeVersion(version);
		return "Started " + version + " on " + version.branch() + ". List the changes in " + version.changelog() + ".";
	}

	/** Gives the version that's being made another number. Returns what to tell the user. */
	String rename(String to) throws IOException {
		Version version = wanted(to);
		Version old = current();
		git.fetch();
		refuseUsed(version);
		if (git.released().contains(old)) {
			throw new GradleException(old + " is already released, so it keeps its number.");
		}
		boolean online = !git.run("branch", "--remotes", "--list", "origin/" + old.branch()).isEmpty();
		git.run("branch", "--move", version.branch());
		Files.move(dir.resolve(old.changelog()), dir.resolve(version.changelog()));
		writeVersion(version);
		return old + " is now " + version + "."
				+ (online ? " GitHub still has the old branch: git push origin --delete " + old.branch() : "");
	}

	/** Checks the version that's being made, or the one on {@code main}. Other branches have no version to check. */
	String check() throws IOException {
		String branch = git.branch();
		Optional<Version> version = branch.equals(MAIN) ? Optional.of(readVersion()) : Version.ofBranch(branch);
		if (version.isEmpty()) {
			return "Nothing to check: this isn't a release branch.";
		}
		// On main, the version is there before its release and stays until the next one.
		if (branch.equals(MAIN) && git.released().contains(version.get())) {
			return version.get() + " is already released, so there's nothing to release.";
		}
		List<String> problems = problems(version.get());
		if (!problems.isEmpty()) {
			throw new GradleException(version.get() + " isn't ready:\n- " + String.join("\n- ", problems));
		}
		return version.get() + " is ready.";
	}

	/** Merges the current version into {@code main} when all is well, and waits until GitHub has released it. */
	String finish() throws IOException {
		Version version = current();
		if (git.hasChanges()) {
			throw new GradleException("There are changes that aren't committed yet.");
		}
		git.fetch();
		check();
		// Done already when an earlier try stopped halfway.
		if (!git.contains("origin/" + MAIN, "HEAD")) {
			git.push(version.branch());
			github.waitForTests(git.run("rev-parse", "HEAD"));
			// The check made sure that this branch has all of main. So the merge has exactly the files of this branch, and
			// can be made without switching branches. When something fails, you're still where you can fix it.
			String merge = git.run("commit-tree", "HEAD^{tree}", "-p", "origin/" + MAIN, "-p", "HEAD", "-m", "Release " + version);
			git.push(merge + ":refs/heads/" + MAIN);
			git.fetch();
		}
		github.waitForTests(git.run("rev-parse", "origin/" + MAIN));
		String address = github.release(version.tag());
		git.fetch();
		git.run("switch", "--quiet", MAIN);
		git.run("merge", "--quiet", "--ff-only", "origin/" + MAIN);
		return "Released " + version + ": " + address;
	}

	/** Everything that's wrong with the current branch as the version {@code expected}. */
	private List<String> problems(Version expected) throws IOException {
		List<String> problems = new ArrayList<>();
		Version written = readVersion();
		if (!written.equals(expected)) {
			problems.add("The branch is for " + expected + ", but gradle.properties says " + written + ".");
		}
		List<Version> released = git.released();
		if (released.contains(expected)) {
			problems.add(expected + " is already released. Start a new version for more changes.");
		} else if (!released.isEmpty() && expected.compareTo(released.getLast()) < 0) {
			problems.add(expected + " is lower than the last release, " + released.getLast() + ".");
		}
		Path changelog = dir.resolve(expected.changelog());
		if (Files.notExists(changelog)) {
			problems.add("There is no list of changes: " + expected.changelog() + ".");
		} else if (Files.readAllLines(changelog).stream().noneMatch(line -> line.matches("- .*\\S.*"))) {
			problems.add("The list of changes is empty: " + expected.changelog() + ".");
		}
		if (git.missesMain()) {
			problems.add("main has changes that aren't in this branch. Merge origin/main into it first.");
		}
		return problems;
	}

	/** The version of the current branch. */
	private Version current() {
		return Version.ofBranch(git.branch())
				.orElseThrow(() -> new GradleException("This only works on a release branch, such as release/1.2.3."));
	}

	private static Version wanted(String to) {
		return Version.parse(to)
				.orElseThrow(() -> new GradleException("Say which version, for example: -Pto=1.2.3"));
	}

	/** Refuses a version that was released or started before, or that comes before the last release. */
	private void refuseUsed(Version version) {
		List<Version> released = git.released();
		if (!released.isEmpty() && version.compareTo(released.getLast()) <= 0) {
			throw new GradleException(version + " has to be higher than the last release, " + released.getLast() + ".");
		}
		if (git.hasBranch(version.branch())) {
			throw new GradleException("The branch " + version.branch() + " is already there.");
		}
	}

	private Version readVersion() throws IOException {
		Matcher line = VERSION_LINE.matcher(Files.readString(properties()));
		if (!line.find()) {
			throw new GradleException("gradle.properties has no version.");
		}
		return Version.parse(line.group(1).strip())
				.orElseThrow(() -> new GradleException("The version in gradle.properties isn't like 1.2.3: " + line.group(1)));
	}

	private void writeVersion(Version version) throws IOException {
		Matcher line = VERSION_LINE.matcher(Files.readString(properties()));
		Files.writeString(properties(), line.replaceFirst("version=" + version));
	}

	private Path properties() {
		return dir.resolve("gradle.properties");
	}
}
