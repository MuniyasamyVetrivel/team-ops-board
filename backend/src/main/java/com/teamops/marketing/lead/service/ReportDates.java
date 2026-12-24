package com.teamops.marketing.lead.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the dates of vendor reports into a business day and time: ISO dates and date-times ({@code 2026-09-17},
 * {@code 2026-09-17 14:30}), Excel date numbers ({@code 46282}), and US dates as RB2B writes them
 * ({@code 08/09/2026 12:44 AM EDT}, month first). A time with a time zone is converted to the business time zone; a
 * time without one is taken as business time.
 */
final class ReportDates {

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

	private static final Pattern ISO = Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})(?:[ T](\\d{1,2}:\\d{2}(?::\\d{2})?))?$");

	/** {@code 8/9/2026}, {@code 08/09/2026 12:44 AM EDT}, {@code 08/09/2026 14:05}. */
	private static final Pattern US = Pattern.compile(
			"^(\\d{1,2}/\\d{1,2}/\\d{4})(?:\\s+(\\d{1,2}:\\d{2}(?::\\d{2})?)\\s*([AaPp][Mm])?)?(?:\\s+([A-Za-z]{1,5}))?$");

	private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("M/d/uuuu", Locale.ROOT);

	private static final DateTimeFormatter CLOCK = new DateTimeFormatterBuilder().appendPattern("H:mm[:ss]")
		.toFormatter(Locale.ROOT);

	private static final DateTimeFormatter CLOCK_12 = new DateTimeFormatterBuilder().parseCaseInsensitive()
		.appendPattern("h:mm[:ss] a")
		.toFormatter(Locale.ROOT);

	private ReportDates() {
	}

	/**
	 * The business day and time of a report value.
	 * @throws IllegalArgumentException with a message for the user when the value is not a date this reads
	 */
	static Received parse(String value, ZoneId business) {
		String v = value.strip().replaceAll("\\s+", " ");
		try {
			if (SERIAL.matcher(v).matches()) {
				return fromSerial(new BigDecimal(v));
			}
			Matcher iso = ISO.matcher(v);
			if (iso.matches()) {
				LocalDate date = LocalDate.parse(iso.group(1));
				return iso.group(2) == null ? new Received(date, null)
						: new Received(date, LocalTime.parse(iso.group(2), CLOCK));
			}
			Matcher us = US.matcher(v);
			if (us.matches()) {
				LocalDate date = LocalDate.parse(us.group(1), US_DATE);
				if (us.group(2) == null) {
					return new Received(date, null);
				}
				LocalTime time = us.group(3) == null ? LocalTime.parse(us.group(2), CLOCK)
						: LocalTime.parse(us.group(2) + " " + us.group(3).toUpperCase(Locale.ROOT), CLOCK_12);
				if (us.group(4) == null) {
					return new Received(date, time);
				}
				ZoneId zone = ZONES.get(us.group(4).toUpperCase(Locale.ROOT));
				if (zone == null) {
					throw new IllegalArgumentException("Unknown time zone '" + us.group(4) + "'");
				}
				ZonedDateTime there = ZonedDateTime.of(date, time, zone).withZoneSameInstant(business);
				return new Received(there.toLocalDate(), there.toLocalTime());
			}
		}
		catch (DateTimeException ex) {
			throw new IllegalArgumentException("Not a valid date: " + value.strip());
		}
		throw new IllegalArgumentException(
				"Must be a date like 2026-09-17, 2026-09-17 14:30 or 09/17/2026 02:30 PM EDT (month first)");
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
