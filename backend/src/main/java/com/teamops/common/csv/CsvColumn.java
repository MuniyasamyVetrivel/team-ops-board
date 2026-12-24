package com.teamops.common.csv;

import java.util.List;
import java.util.Locale;

/**
 * One column an importer understands. Header matching ignores case, surrounding spaces, and treats spaces and hyphens
 * as underscores, so "Search Volume" matches {@code search_volume}. {@code aliases} are other headers that mean the same
 * column, e.g. "Work Email" for {@code email} in a vendor's report.
 */
public record CsvColumn(String name, boolean required, String description, String example, List<String> aliases) {

	public CsvColumn {
		aliases = aliases == null ? List.of() : List.copyOf(aliases);
	}

	public CsvColumn(String name, boolean required, String description, String example) {
		this(name, required, description, example, List.of());
	}

	/** The same column, also matched by these headers. */
	public CsvColumn alias(String... headers) {
		return new CsvColumn(name, required, description, example, List.of(headers));
	}

	public static CsvColumn required(String name, String description, String example) {
		return new CsvColumn(name, true, description, example);
	}

	public static CsvColumn optional(String name, String description, String example) {
		return new CsvColumn(name, false, description, example);
	}

	/** The comparable form of a header cell. */
	static String normalise(String header) {
		return header == null ? ""
				: header.replace(' ', ' ').strip().toLowerCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
	}

}
