package com.teamops.marketing.lead.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.teamops.marketing.lead.service.ReportDates.DateOrder;

class ReportDatesTest {

	private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");

	@Test
	void rb2bTimesWithAZoneBecomeBusinessTime() {
		// 12:44 AM EDT (UTC-4) on 9 August is 10:14 the same morning in Kolkata (UTC+5:30).
		assertThat(ReportDates.parse("08/09/2026 12:44 AM EDT", KOLKATA, DateOrder.DETECT))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 8, 9), LocalTime.of(10, 14)));
		// 10:32 PM EDT on 22 September is already 23 September in Kolkata.
		assertThat(ReportDates.parse("09/22/2026 10:32 PM EDT", KOLKATA, DateOrder.DETECT))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 9, 23), LocalTime.of(8, 2)));
		// EST is UTC-5.
		assertThat(ReportDates.parse("12/01/2026 9:00 am est", KOLKATA, DateOrder.DETECT).time()).isEqualTo(LocalTime.of(19, 30));
		// The abbreviation is the offset, whatever New York's clocks said that day.
		assertThat(ReportDates.parse("12/23/2026 12:44 AM EDT", KOLKATA, DateOrder.DETECT).time()).isEqualTo(LocalTime.of(10, 14));
		assertThat(ReportDates.parse("07/01/2026 12:44 AM EST", KOLKATA, DateOrder.DETECT).time()).isEqualTo(LocalTime.of(11, 14));
	}

	@Test
	void isoDatesExcelNumbersAndUsDatesWithoutAZone() {
		assertThat(ReportDates.parse("2026-09-17", KOLKATA, DateOrder.DETECT))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 9, 17), null));
		assertThat(ReportDates.parse("2026-09-17 14:30", KOLKATA, DateOrder.DETECT).time()).isEqualTo(LocalTime.of(14, 30));
		assertThat(ReportDates.parse("46282", KOLKATA, DateOrder.DETECT))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 9, 17), null));
		assertThat(ReportDates.parse("46282.75", KOLKATA, DateOrder.DETECT).time()).isEqualTo(LocalTime.of(18, 0));
		assertThat(ReportDates.parse("8/9/2026", KOLKATA, DateOrder.MONTH_FIRST).date()).isEqualTo(LocalDate.of(2026, 8, 9));
		assertThat(ReportDates.parse("08/09/2026 14:05", KOLKATA, DateOrder.MONTH_FIRST))
			.isEqualTo(new ReportDates.Received(LocalDate.of(2026, 8, 9), LocalTime.of(14, 5)));
	}

	@Test
	void anythingElseIsRefusedWithAMessage() {
		assertThatThrownBy(() -> ReportDates.parse("yesterday", KOLKATA, DateOrder.DETECT)).hasMessageContaining("Not a date this reads");
		assertThatThrownBy(() -> ReportDates.parse("08/09/2026 12:44 AM XYZ", KOLKATA, DateOrder.MONTH_FIRST))
			.hasMessageContaining("Unknown time zone");
		assertThatThrownBy(() -> ReportDates.parse("12345", KOLKATA, DateOrder.DETECT)).hasMessageContaining("Not a valid date");
	}

	@Test
	void datesAsExcelWritesThemInACsvAreRead() {
		LocalDate day = LocalDate.of(2026, 9, 17);
		for (String value : List.of("17/09/2026", "17-09-2026", "17.09.2026", "17/9/26", "09/17/2026", "9-17-26",
				"17-Sep-26", "17-Sep-2026", "17 September 2026", "Sep 17, 2026", "September 17th, 2026", "2026/09/17",
				"Thu, 17 Sep 2026", "Thursday, September 17, 2026")) {
			assertThat(ReportDates.parse(value, KOLKATA, DateOrder.DETECT)).as(value)
				.isEqualTo(new ReportDates.Received(day, null));
		}
		for (String value : List.of("17/09/2026 14:30", "17-09-2026 2:30 PM", "09/17/2026, 2:30:00\u202fpm",
				"2026-09-17T14:30:00", "2026-09-17T09:00:00.000Z", "2026-09-17T19:00:00+10:00")) {
			assertThat(ReportDates.parse(value, KOLKATA, DateOrder.DETECT)).as(value)
				.isEqualTo(new ReportDates.Received(day, LocalTime.of(14, 30)));
		}
	}

	@Test
	void aDateThatCouldBeEitherOrderIsNeverGuessed() {
		assertThatThrownBy(() -> ReportDates.parse("05/11/2026", KOLKATA, DateOrder.DETECT))
			.hasMessageContaining("5 Nov 2026 or 11 May 2026")
			.hasMessageContaining("Day and month order");
		assertThat(ReportDates.parse("05/11/2026", KOLKATA, DateOrder.DAY_FIRST).date()).isEqualTo(LocalDate.of(2026, 11, 5));
		assertThat(ReportDates.parse("05/11/2026", KOLKATA, DateOrder.MONTH_FIRST).date()).isEqualTo(LocalDate.of(2026, 5, 11));
		assertThat(ReportDates.parse("11/11/2026", KOLKATA, DateOrder.DETECT).date()).isEqualTo(LocalDate.of(2026, 11, 11));
		// The chosen order is kept: a value that does not fit it is an error, not read the other way.
		assertThatThrownBy(() -> ReportDates.parse("17/09/2026", KOLKATA, DateOrder.MONTH_FIRST))
			.hasMessageContaining("Not a valid date");
		assertThatThrownBy(() -> ReportDates.parse("31/02/2026", KOLKATA, DateOrder.DETECT))
			.hasMessageContaining("Not a valid date");
	}

}
