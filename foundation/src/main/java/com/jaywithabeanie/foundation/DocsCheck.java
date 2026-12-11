package com.jaywithabeanie.foundation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Checks what a script can check about a mod's docs (the rules are in {@code docs/rules/docs.md}). */
final class DocsCheck {
	private static final int MOST_LINES = 60;
	private static final String INDEX = "docs/README.md";
	/** The page that says what every code file is for. */
	private static final String MAP = "docs/structure.md";
	private static final String CHANGELOG = "docs/changelog";
	private static final Pattern LINK = Pattern.compile("\\[[^\\]]*\\]\\(([^)\\s]+)\\)");
	private static final Pattern JAVA_FILE = Pattern.compile("\\b\\w+\\.java\\b");

	private final Path dir;
	private final List<String> problems = new ArrayList<>();

	private DocsCheck(Path dir) {
		this.dir = dir;
	}

	/** Everything that's wrong with the docs of the mod in {@code dir}. */
	static List<String> problems(Path dir) throws IOException {
		DocsCheck check = new DocsCheck(dir);
		check.run();
		return check.problems;
	}

	private void run() throws IOException {
		for (String page : List.of(INDEX, MAP)) {
			if (Files.notExists(dir.resolve(page))) {
				problems.add("There is no " + page + ".");
			}
		}
		if (!problems.isEmpty()) {
			return;
		}
		List<Path> pages = files("docs", ".md").stream().filter(page -> !page.startsWith(dir.resolve(CHANGELOG))).toList();
		Set<Path> indexed = new TreeSet<>(links(dir.resolve(INDEX)));
		Set<String> code = names(files("src", ".java"));
		for (Path page : pages) {
			int lines = Files.readAllLines(page).size();
			if (lines > MOST_LINES) {
				problems.add(name(page) + " has " + lines + " lines. At most " + MOST_LINES + " are allowed.");
			}
			if (!page.equals(dir.resolve(INDEX)) && !indexed.contains(page)) {
				problems.add(name(page) + " isn't in " + INDEX + ".");
			}
			for (String file : codeNamed(page)) {
				if (!code.contains(file)) {
					problems.add(name(page) + " names " + file + ", which isn't there.");
				}
			}
		}
		List<Path> linking = new ArrayList<>(pages);
		Stream.of("README.md", "CLAUDE.md").map(dir::resolve).filter(Files::exists).forEach(linking::add);
		for (Path page : linking) {
			for (Path target : links(page)) {
				if (Files.notExists(target)) {
					problems.add(name(page) + " links to " + name(target) + ", which isn't there.");
				}
			}
		}
		Set<String> unmapped = names(files("src/main/java", ".java"));
		unmapped.removeAll(codeNamed(dir.resolve(MAP)));
		unmapped.forEach(file -> problems.add(file + " isn't in " + MAP + "."));
	}

	/** The files that a page links to, without links to websites and to places on the same page. */
	private static List<Path> links(Path page) throws IOException {
		List<Path> links = new ArrayList<>();
		Matcher matcher = LINK.matcher(Files.readString(page));
		while (matcher.find()) {
			String target = matcher.group(1).replaceFirst("#.*", "");
			if (!target.isEmpty() && !target.contains(":")) {
				links.add(page.resolveSibling(target).normalize());
			}
		}
		return links;
	}

	private static Set<String> codeNamed(Path page) throws IOException {
		Set<String> names = new TreeSet<>();
		Matcher matcher = JAVA_FILE.matcher(Files.readString(page));
		while (matcher.find()) {
			names.add(matcher.group());
		}
		return names;
	}

	private static Set<String> names(Collection<Path> files) {
		Set<String> names = new TreeSet<>();
		files.forEach(file -> names.add(file.getFileName().toString()));
		return names;
	}

	/** The files in a folder and the folders in it, in a fixed order. */
	private List<Path> files(String folder, String ending) throws IOException {
		Path start = dir.resolve(folder);
		if (Files.notExists(start)) {
			return List.of();
		}
		try (Stream<Path> files = Files.walk(start)) {
			return files.filter(file -> file.toString().endsWith(ending)).sorted().toList();
		}
	}

	private String name(Path file) {
		return dir.relativize(file).toString().replace('\\', '/');
	}
}
