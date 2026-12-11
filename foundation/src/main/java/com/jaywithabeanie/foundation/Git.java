package com.jaywithabeanie.foundation;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The Git repository of a mod. GitHub's copy of it is {@code origin}. */
final class Git {
	private final Path dir;

	Git(Path dir) {
		this.dir = dir;
	}

	/** Runs a Git command and returns what it printed. */
	String run(String... arguments) {
		return Commands.run(dir, command(List.of(), arguments));
	}

	/** Gets what's new on GitHub, including tags. */
	void fetch() {
		online("fetch", "--quiet", "--prune", "--tags", "origin");
	}

	void push(String what) {
		online("push", "--quiet", "origin", what);
	}

	/** The current branch; empty when there is none, as in a build of a pull request. */
	String branch() {
		return run("branch", "--show-current");
	}

	boolean hasChanges() {
		return !run("status", "--porcelain").isEmpty();
	}

	boolean hasBranch(String name) {
		return !run("branch", "--all", "--list", name, "origin/" + name).isEmpty();
	}

	/** Whether {@code newer} already has everything of {@code older}, as it is now. */
	boolean contains(String newer, String older) {
		return Commands.attempt(dir, command(List.of(), "merge-base", "--is-ancestor", older, newer)).code() == 0;
	}

	/**
	 * Whether {@code main} on GitHub has changes that aren't in the current branch. Releasing a version makes a merge on
	 * {@code main}; that brings nothing new, so it doesn't count.
	 */
	boolean missesMain() {
		return !run("log", "--no-merges", "--format=%h", "HEAD..origin/main").isEmpty();
	}

	/** The versions that were released. */
	List<Version> released() {
		return run("tag", "--list").lines().map(Version::ofTag).flatMap(Optional::stream).sorted().toList();
	}

	/** A command that talks to GitHub, with the login of GitHub's own tool. */
	private void online(String... arguments) {
		List<String> login = List.of("-c", "credential.helper=", "-c", "credential.helper=!gh auth git-credential");
		// On GitHub itself, Git is signed in already.
		Commands.run(dir, command(System.getenv("CI") == null ? login : List.of(), arguments));
	}

	private static List<String> command(List<String> options, String... arguments) {
		List<String> command = new ArrayList<>(List.of("git"));
		command.addAll(options);
		command.addAll(List.of(arguments));
		return command;
	}
}
