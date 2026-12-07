package com.jaywithabeanie.foundation;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;

/** The shared versions from the foundation's gradle.properties, baked into the plugin jar at build time. */
public final class FoundationVersions {
	private static final Properties VERSIONS = load();

	private FoundationVersions() {
	}

	public static String get(String key) {
		String value = VERSIONS.getProperty(key);
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("Beanie's Foundation has no version for '" + key + "'");
		}
		return value;
	}

	private static Properties load() {
		Properties properties = new Properties();
		try (InputStream in = FoundationVersions.class.getResourceAsStream("versions.properties")) {
			if (in == null) {
				throw new IllegalStateException("versions.properties is missing from Beanie's Foundation");
			}
			properties.load(in);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return properties;
	}
}
