package com.teamops.common.csv;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A data row: its line number in the file (header = line 1), the raw cell text for each known column, in column order,
 * and for a workbook with several sheets the sheet it comes from ({@code null} otherwise).
 */
public record CsvRow(int line, Map<String, String> values, String sheet) {

	public CsvRow {
		values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
	}

	public CsvRow(int line, Map<String, String> values) {
		this(line, values, null);
	}

	/**
	 * The trimmed cell, or {@code null} when it is blank or the column is absent. No-break spaces, which spreadsheets
	 * and copied web pages often carry, count as spaces.
	 */
	public String get(String column) {
		String value = values.get(column);
		return isBlank(value) ? null : clean(value);
	}

	/** "Row 12", or "Sheet 'Visitors' row 12" in a workbook with several sheets. */
	public String label() {
		return sheet == null ? "row " + line : "sheet '" + sheet + "' row " + line;
	}

	static boolean isBlank(String value) {
		return value == null || clean(value).isEmpty();
	}

	private static String clean(String value) {
		return value.replace(' ', ' ').replace(' ', ' ').strip();
	}

}
