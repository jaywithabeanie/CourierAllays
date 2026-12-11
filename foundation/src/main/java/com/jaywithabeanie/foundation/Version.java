package com.jaywithabeanie.foundation;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The version of a mod, such as 1.2.3. */
public record Version(int major, int minor, int patch) implements Comparable<Version> {
	// No zeros in front, so every version can be written in only one way.
	private static final Pattern FORM = Pattern.compile("(0|[1-9]\\d{0,5})\\.(0|[1-9]\\d{0,5})\\.(0|[1-9]\\d{0,5})");
	private static final Comparator<Version> ORDER =
			Comparator.comparingInt(Version::major).thenComparingInt(Version::minor).thenComparingInt(Version::patch);
	private static final String BRANCH = "release/";
	private static final String TAG = "v";

	/** The version in {@code text}; empty when it isn't exactly three numbers. */
	public static Optional<Version> parse(String text) {
		Matcher matcher = FORM.matcher(text);
		return matcher.matches()
				? Optional.of(new Version(number(matcher, 1), number(matcher, 2), number(matcher, 3)))
				: Optional.empty();
	}

	/** The version that a branch is for; empty when it isn't a release branch. */
	public static Optional<Version> ofBranch(String branch) {
		return branch.startsWith(BRANCH) ? parse(branch.substring(BRANCH.length())) : Optional.empty();
	}

	/** The version that a tag stands for; empty for any other tag. */
	public static Optional<Version> ofTag(String tag) {
		return tag.startsWith(TAG) ? parse(tag.substring(TAG.length())) : Optional.empty();
	}

	/** The branch where this version is made. */
	public String branch() {
		return BRANCH + this;
	}

	/** The tag of this version's release. */
	public String tag() {
		return TAG + this;
	}

	/** Where this version's list of changes is, from the mod's folder. */
	public String changelog() {
		return "docs/changelog/" + this + ".md";
	}

	@Override
	public int compareTo(Version other) {
		return ORDER.compare(this, other);
	}

	@Override
	public String toString() {
		return major + "." + minor + "." + patch;
	}

	private static int number(Matcher matcher, int group) {
		return Integer.parseInt(matcher.group(group));
	}
}
