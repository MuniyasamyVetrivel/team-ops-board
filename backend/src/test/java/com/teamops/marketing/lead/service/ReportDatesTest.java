package com.teamops.marketing.lead.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

class ReportDatesTest {

	private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");

	@Test
	void rb2bTimesWithAZoneBecomeBusinessTime() {
		// 12:44 AM EDT (UTC-4) on 9 August is 10:14 the same morning in Kolkata (UTC+5:30).
		assertThat(ReportDates.parse("08/09/2026 12:44 AM EDT", KOLKATA))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 8, 9), LocalTime.of(10, 14)));
		// 10:32 PM EDT on 22 September is already 23 September in Kolkata.
		assertThat(ReportDates.parse("09/22/2026 10:32 PM EDT", KOLKATA))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 9, 23), LocalTime.of(8, 2)));
		// EST is UTC-5.
		assertThat(ReportDates.parse("12/01/2026 9:00 am est", KOLKATA).time()).isEqualTo(LocalTime.of(19, 30));
		// The abbreviation is the offset, whatever New York's clocks said that day.
		assertThat(ReportDates.parse("12/23/2026 12:44 AM EDT", KOLKATA).time()).isEqualTo(LocalTime.of(10, 14));
		assertThat(ReportDates.parse("07/01/2026 12:44 AM EST", KOLKATA).time()).isEqualTo(LocalTime.of(11, 14));
	}

	@Test
	void isoDatesExcelNumbersAndUsDatesWithoutAZone() {
		assertThat(ReportDates.parse("2026-09-17", KOLKATA))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 9, 17), null));
		assertThat(ReportDates.parse("2026-09-17 14:30", KOLKATA).time()).isEqualTo(LocalTime.of(14, 30));
		assertThat(ReportDates.parse("46282", KOLKATA))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 9, 17), null));
		assertThat(ReportDates.parse("46282.75", KOLKATA).time()).isEqualTo(LocalTime.of(18, 0));
		assertThat(ReportDates.parse("8/9/2026", KOLKATA).date()).isEqualTo(LocalDate.of(2026, 8, 9));
		assertThat(ReportDates.parse("08/09/2026 14:05", KOLKATA))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 8, 9), LocalTime.of(14, 5)));
	}

	@Test
	void anythingElseIsRefusedWithAMessage() {
		assertThatThrownBy(() -> ReportDates.parse("17/09/2026", KOLKATA)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ReportDates.parse("yesterday", KOLKATA)).hasMessageContaining("month first");
		assertThatThrownBy(() -> ReportDates.parse("08/09/2026 12:44 AM XYZ", KOLKATA))
			.hasMessageContaining("Unknown time zone");
		assertThatThrownBy(() -> ReportDates.parse("12345", KOLKATA)).hasMessageContaining("Not a valid date");
	}

}
