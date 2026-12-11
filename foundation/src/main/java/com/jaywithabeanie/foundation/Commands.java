package com.jaywithabeanie.foundation;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.gradle.api.GradleException;

/** Runs other programs, such as Git, in a mod's folder. */
final class Commands {
	private Commands() {
	}

	/** How a program ended: its answer, and the warnings and errors next to it. */
	record Result(int code, String output, String errors) {
	}

	/** Runs a program and returns what it printed. Fails with that text when the program fails. */
	static String run(Path dir, List<String> command) {
		Result result = attempt(dir, command);
		if (result.code != 0) {
			throw new GradleException("\"" + String.join(" ", command) + "\" failed:\n" + (result.output + "\n" + result.errors).strip());
		}
		return result.output;
	}

	/** Runs a program that's allowed to fail. */
	static Result attempt(Path dir, List<String> command) {
		ProcessBuilder builder = new ProcessBuilder(command).directory(dir.toFile());
		// Never wait for a sign-in window: fail instead, with the reason.
		builder.environment().put("GIT_TERMINAL_PROMPT", "0");
		builder.environment().put("GCM_INTERACTIVE", "never");
		try {
			Process process = builder.start();
			process.getOutputStream().close();
			// Both at the same time, or a program with a lot to say in one of them would wait forever.
			CompletableFuture<String> errors = CompletableFuture.supplyAsync(() -> read(process.getErrorStream()));
			String output = read(process.getInputStream());
			return new Result(process.waitFor(), output, errors.join());
		} catch (IOException e) {
			throw new UncheckedIOException("Can't start " + command.getFirst(), e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new GradleException(command.getFirst() + " was interrupted", e);
		}
	}

	private static String read(InputStream stream) {
		try {
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8).strip();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
