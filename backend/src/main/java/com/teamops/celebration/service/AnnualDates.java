package com.teamops.celebration.service;

import java.time.LocalDate;
import java.time.Month;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Yearly occurrences of a date (birthdays, work anniversaries, yearly important days). A 29 February date falls on
 * 28 February in years that have no 29th.
 */
public final class AnnualDates {

	private AnnualDates() {
	}

	/** The date's month and day in {@code year}. */
	public static LocalDate in(LocalDate date, int year) {
		if (date.getMonth() == Month.FEBRUARY && date.getDayOfMonth() == 29 && !Year.isLeap(year)) {
			return LocalDate.of(year, Month.FEBRUARY, 28);
		}
		return date.withYear(year);
	}

	/**
	 * Occurrences in [from, to] (inclusive), earliest first.
	 * @param firstYear the first year that has an occurrence (e.g. the year after joining for anniversaries)
	 */
	public static List<LocalDate> between(LocalDate date, int firstYear, LocalDate from, LocalDate to) {
		List<LocalDate> dates = new ArrayList<>(2);
		for (int year = Math.max(from.getYear(), firstYear); year <= to.getYear(); year++) {
			LocalDate occurrence = in(date, year);
			if (!occurrence.isBefore(from) && !occurrence.isAfter(to)) {
				dates.add(occurrence);
			}
		}
		return dates;
	}

	/** The first occurrence on or after {@code day} (from {@code firstYear} on). */
	public static LocalDate next(LocalDate date, int firstYear, LocalDate day) {
		int year = Math.max(day.getYear(), firstYear);
		LocalDate occurrence = in(date, year);
		return occurrence.isBefore(day) ? in(date, year + 1) : occurrence;
	}

	/**
	 * Where each upcoming occurrence goes when the yearly date changes: the next occurrence of the old date becomes the
	 * next occurrence of the new one, and later ones follow year by year. So 31 December moved to 1 January lands in
	 * the following year, not in the past. Null for a year before {@code afterFirstYear}, which has no occurrence.
	 */
	public static UnaryOperator<LocalDate> move(LocalDate before, int beforeFirstYear, LocalDate after,
			int afterFirstYear, LocalDate today) {
		int years = MonthDay.from(before).equals(MonthDay.from(after)) ? 0
				: next(after, afterFirstYear, today).getYear() - next(before, beforeFirstYear, today).getYear();
		return occurrence -> {
			int year = occurrence.getYear() + years;
			return year < afterFirstYear ? null : in(after, year);
		};
	}

	/** Birthdays from the year after birth. */
	public static int firstBirthdayYear(LocalDate dateOfBirth) {
		return dateOfBirth.getYear() + 1;
	}

	/** Work anniversaries from the first full year after joining. */
	public static int firstAnniversaryYear(LocalDate dateOfJoining) {
		return dateOfJoining.getYear() + 1;
	}

	/** Completed years on an occurrence, e.g. 5 for the fifth work anniversary. */
	public static int years(LocalDate date, LocalDate occurrence) {
		return occurrence.getYear() - date.getYear();
	}

}
