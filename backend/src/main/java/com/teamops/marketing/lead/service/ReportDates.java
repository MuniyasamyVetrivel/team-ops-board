package com.teamops.marketing.lead.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the dates of vendor reports and spreadsheets into a business day and time: ISO dates and date-times
 * ({@code 2026-09-17}, {@code 2026-09-17T14:30:00Z}), Excel date numbers ({@code 46282}), dates with a month name
 * ({@code 17-Sep-26}, {@code September 17, 2026}) and day/month/year in either order ({@code 17/09/2026},
 * {@code 09-17-2026 2:30 PM EDT}), told apart by {@link DateOrder}. A time with a time zone is converted to the
 * business time zone; a time without one is taken as business time.
 */
final class ReportDates {

	/** Which number of {@code 05/11/2026} is the day. */
	enum DateOrder {
		/** Read from the value; one that could be either is refused, never guessed. */
		DETECT, DAY_FIRST, MONTH_FIRST
	}

	/** A business day, and the time of day when the report gives one. */
	record Received(LocalDate date, LocalTime time) {
	}

	/**
	 * Zone abbreviations reports use; others are refused rather than guessed. A daylight or standard abbreviation is
	 * its own fixed offset (RB2B writes EDT for a summer time and EST for a winter one); ET and PT follow the region.
	 */
	private static final Map<String, ZoneId> ZONES = Map.ofEntries(Map.entry("EDT", ZoneOffset.ofHours(-4)),
			Map.entry("EST", ZoneOffset.ofHours(-5)), Map.entry("ET", ZoneId.of("America/New_York")),
			Map.entry("CDT", ZoneOffset.ofHours(-5)), Map.entry("CST", ZoneOffset.ofHours(-6)),
			Map.entry("MDT", ZoneOffset.ofHours(-6)), Map.entry("MST", ZoneOffset.ofHours(-7)),
			Map.entry("PDT", ZoneOffset.ofHours(-7)), Map.entry("PST", ZoneOffset.ofHours(-8)),
			Map.entry("PT", ZoneId.of("America/Los_Angeles")), Map.entry("UTC", ZoneOffset.UTC),
			Map.entry("GMT", ZoneOffset.UTC), Map.entry("Z", ZoneOffset.UTC),
			Map.entry("IST", ZoneOffset.ofHoursMinutes(5, 30)), Map.entry("AEST", ZoneOffset.ofHours(10)),
			Map.entry("AEDT", ZoneOffset.ofHours(11)), Map.entry("BST", ZoneOffset.ofHours(1)));

	private static final Pattern SERIAL = Pattern.compile("^\\d{5}(\\.\\d+)?$");

	/** An optional time, with optional AM/PM and zone: {@code 14:30}, {@code 2:30:05 PM EDT}, {@code T14:30:00.000Z}. */
	private static final String TIME = "(?:(?:,? |T)(\\d{1,2}):(\\d{2})(?::(\\d{2})(?:\\.\\d+)?)?(?: ?([AaPp])\\.?[Mm]\\.?)?(?: ?([A-Za-z]{1,5}|[+-]\\d{2}:?\\d{2}))?)?$";

	private static final Pattern YEAR_FIRST = Pattern.compile("^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})" + TIME);

	private static final Pattern YEAR_LAST = Pattern.compile("^(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4}|\\d{2})" + TIME);

	private static final Pattern DAY_MONTH_NAME = Pattern
		.compile("^(\\d{1,2})(?:st|nd|rd|th)?[-/. ]([A-Za-z]{3,9})\\.?,?[-/. ](\\d{4}|\\d{2})" + TIME);

	private static final Pattern MONTH_NAME_DAY = Pattern
		.compile("^([A-Za-z]{3,9})\\.?[-/. ](\\d{1,2})(?:st|nd|rd|th)?,?[-/. ](\\d{4}|\\d{2})" + TIME);

	private static final Pattern WEEKDAY = Pattern.compile("^(?i)(mon|tues?|wed(nes)?|thu(rs)?|fri|sat(ur)?|sun)(day)?,? ");

	/** Zones only American reports write; a date with one is month first. */
	private static final Set<String> US_ZONES = Set.of("EDT", "EST", "ET", "CDT", "CST", "MDT", "MST", "PDT", "PST", "PT");

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);

	private ReportDates() {
	}

	/**
	 * The business day and time of a report value.
	 * @throws IllegalArgumentException with a message for the user when the value is not a date this reads
	 */
	static Received parse(String value, ZoneId business, DateOrder order) {
		String v = WEEKDAY.matcher(value.replaceAll("[\\s\\u00A0\\u202F]+", " ").strip()).replaceFirst("");
		try {
			if (SERIAL.matcher(v).matches()) {
				return fromSerial(new BigDecimal(v));
			}
			Matcher m = YEAR_FIRST.matcher(v);
			if (m.matches()) {
				return at(LocalDate.of(number(m, 1), number(m, 2), number(m, 3)), m, business);
			}
			m = YEAR_LAST.matcher(v);
			if (m.matches()) {
				String zone = m.group(8);
				boolean american = zone != null && US_ZONES.contains(zone.toUpperCase(Locale.ROOT));
				DateOrder known = order == DateOrder.DETECT && american ? DateOrder.MONTH_FIRST : order;
				return at(numeric(number(m, 1), number(m, 2), year(m.group(3)), known, value.strip()), m, business);
			}
			m = DAY_MONTH_NAME.matcher(v);
			if (m.matches()) {
				return at(LocalDate.of(year(m.group(3)), month(m.group(2)), number(m, 1)), m, business);
			}
			m = MONTH_NAME_DAY.matcher(v);
			if (m.matches()) {
				return at(LocalDate.of(year(m.group(3)), month(m.group(1)), number(m, 2)), m, business);
			}
		}
		catch (DateTimeException ex) {
			throw new IllegalArgumentException("Not a valid date: " + value.strip()
					+ (order == DateOrder.DETECT ? "" : " (check the day and month order chosen for this file)"));
		}
		throw new IllegalArgumentException(
				"Not a date this reads: " + value.strip() + ". Use one like 2026-09-17, 17/09/2026 or 17-Sep-2026");
	}

	private static LocalDate numeric(int first, int second, int year, DateOrder order, String value) {
		if (order == DateOrder.DAY_FIRST || (order == DateOrder.DETECT && first > 12)) {
			return LocalDate.of(year, second, first);
		}
		if (order == DateOrder.MONTH_FIRST || second > 12 || first == second) {
			return LocalDate.of(year, first, second);
		}
		throw new IllegalArgumentException("%s could be %s or %s. Go back and choose \"Day and month order\" for this file"
			.formatted(value, DAY.format(LocalDate.of(year, second, first)), DAY.format(LocalDate.of(year, first, second))));
	}

	/** The date with the matched time (groups 4 to 8), moved to business time when it names a zone. */
	private static Received at(LocalDate date, Matcher m, ZoneId business) {
		if (m.group(4) == null) {
			return new Received(date, null);
		}
		int hour = number(m, 4);
		if (m.group(7) != null) {
			if (hour < 1 || hour > 12) {
				throw new DateTimeException("Not a 12-hour time");
			}
			hour = hour % 12 + (m.group(7).equalsIgnoreCase("p") ? 12 : 0);
		}
		LocalTime time = LocalTime.of(hour, number(m, 5), m.group(6) == null ? 0 : number(m, 6));
		String name = m.group(8);
		if (name == null) {
			return new Received(date, time);
		}
		ZoneId zone = name.matches("[+-].*") ? ZoneOffset.of(name) : ZONES.get(name.toUpperCase(Locale.ROOT));
		if (zone == null) {
			throw new IllegalArgumentException("Unknown time zone '" + name + "'");
		}
		ZonedDateTime there = ZonedDateTime.of(date, time, zone).withZoneSameInstant(business);
		return new Received(there.toLocalDate(), there.toLocalTime());
	}

	private static int number(Matcher m, int group) {
		return Integer.parseInt(m.group(group));
	}

	private static int year(String digits) {
		return digits.length() == 2 ? 2000 + Integer.parseInt(digits) : Integer.parseInt(digits);
	}

	/** "Sep", "Sept" or "September" → 9. */
	private static int month(String name) {
		String wanted = name.toLowerCase(Locale.ROOT);
		for (Month month : Month.values()) {
			if (month.name().toLowerCase(Locale.ROOT).startsWith(wanted)) {
				return month.getValue();
			}
		}
		throw new DateTimeException("Not a month: " + name);
	}

	/** An Excel date number: days since 1899-12-30, the fraction is the time of day (taken as business time). */
	private static Received fromSerial(BigDecimal serial) {
		long days = serial.longValue();
		if (days < 20_000 || days > 80_000) {
			throw new IllegalArgumentException("Not a valid date: " + serial.toPlainString());
		}
		long seconds = serial.subtract(BigDecimal.valueOf(days))
			.multiply(BigDecimal.valueOf(86_400))
			.setScale(0, RoundingMode.HALF_UP)
			.longValueExact();
		LocalDateTime at = LocalDate.of(1899, 12, 30).plusDays(days).atStartOfDay().plusSeconds(seconds);
		return new Received(at.toLocalDate(), seconds == 0 ? null : at.toLocalTime());
	}

}
