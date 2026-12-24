package com.teamops.common.csv;

import static com.teamops.common.csv.TestWorkbooks.date;
import static com.teamops.common.csv.TestWorkbooks.number;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class XlsxReaderTest {

	@Test
	void readsTextNumbersAndDatesOfEverySheetSkippingBlankRows() {
		Map<String, List<List<Object>>> sheets = new LinkedHashMap<>();
		sheets.put("Company Level Vistors", List.of(List.of("Company Name", "Employees count", "Date"),
				List.of("Northwind Learning ", number("1001"), date(46282)), Arrays.asList(null, null, null),
				List.of("Fabrikam", number("1.23456789E8"), date(46282.5))));
		sheets.put("Personal Level Vistors", List.of(List.of("First Name"), List.of("Sam")));

		List<XlsxReader.Sheet> read = XlsxReader.read(TestWorkbooks.of(sheets), 100);

		assertThat(read).extracting(XlsxReader.Sheet::name)
			.containsExactly("Company Level Vistors", "Personal Level Vistors");
		List<XlsxReader.Line> lines = read.get(0).lines();
		assertThat(lines).extracting(XlsxReader.Line::number).containsExactly(1, 2, 4);
		assertThat(lines.get(1).cells()).containsExactly("Northwind Learning ", "1001", "2026-09-17");
		// No exponent, and a date with a time of day.
		assertThat(lines.get(2).cells()).containsExactly("Fabrikam", "123456789", "2026-09-17 12:00");
		assertThat(read.get(1).lines().get(1).cells()).containsExactly("Sam");
	}

	@Test
	void customDateFormatsAreRecognisedButQuotedTextIsNot() {
		assertThat(XlsxReader.isDateFormat("dd/mm/yyyy")).isTrue();
		assertThat(XlsxReader.isDateFormat("[$-409]h:mm AM/PM;@")).isTrue();
		assertThat(XlsxReader.isDateFormat("0.00")).isFalse();
		assertThat(XlsxReader.isDateFormat("#,##0 \"days\"")).isFalse();
		assertThat(XlsxReader.isDateFormat("[Red]0.00")).isFalse();
		assertThat(XlsxReader.isDateFormat("General")).isFalse();
	}

	@Test
	void numbersAreWrittenPlainly() {
		assertThat(XlsxReader.number("42.0", false, false)).isEqualTo("42");
		assertThat(XlsxReader.number("1.5", false, false)).isEqualTo("1.5");
		assertThat(XlsxReader.number("46282", true, false)).isEqualTo("2026-09-17");
		assertThat(XlsxReader.number("0", true, true)).isEqualTo("1904-01-01");
		assertThat(XlsxReader.column("A1")).isZero();
		assertThat(XlsxReader.column("AB12")).isEqualTo(27);
	}

	@Test
	void aFileThatIsNoWorkbookIsRefused() {
		assertThatThrownBy(() -> XlsxReader.read(new byte[] { 1, 2, 3 }, 10)).extracting("code")
			.isEqualTo("XLSX_UNREADABLE");
		assertThatThrownBy(() -> XlsxReader.read(TestWorkbooks.zip(Map.of("hello.txt", "hi")), 10)).extracting("code")
			.isEqualTo("XLSX_UNREADABLE");
	}

	@Test
	void documentTypeDeclarationsAndExternalEntitiesAreRefused() {
		Map<String, String> parts = new LinkedHashMap<>();
		parts.put("xl/workbook.xml", """
				<?xml version="1.0"?>
				<!DOCTYPE workbook [<!ENTITY xxe SYSTEM "file:///etc/hosts">]>
				<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" \
				xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">\
				<sheets><sheet name="&xxe;" sheetId="1" r:id="rId1"/></sheets></workbook>""");
		parts.put("xl/_rels/workbook.xml.rels", """
				<?xml version="1.0"?>
				<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
				<Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>""");
		parts.put("xl/worksheets/sheet1.xml", "<worksheet><sheetData/></worksheet>");
		assertThatThrownBy(() -> XlsxReader.read(TestWorkbooks.zip(parts), 10)).extracting("code")
			.isEqualTo("XLSX_UNREADABLE");
	}

	@Test
	void aSheetWithTooManyRowsIsRefused() {
		List<List<Object>> rows = new ArrayList<>();
		rows.add(List.of("Company Name"));
		for (int i = 0; i < 4; i++) {
			rows.add(List.of("Company " + i));
		}
		assertThatThrownBy(() -> XlsxReader.read(TestWorkbooks.of(rows), 3)).extracting("code")
			.isEqualTo("CSV_TOO_MANY_ROWS");
		assertThat(XlsxReader.read(TestWorkbooks.of(rows), 4).get(0).lines()).hasSize(5);
	}

	@Test
	void workbookTablesUseTheSheetsWithTheImportersColumns() {
		Map<String, List<List<Object>>> sheets = new LinkedHashMap<>();
		sheets.put("Notes", List.of(List.of("Read me first")));
		sheets.put("Companies", List.of(List.of("Company Name", "Source ", "Extra"), List.of("Acme", "Google", "x")));
		sheets.put("People", List.of(List.of("Work Email"), List.of("sam@contoso.example")));
		List<CsvColumn> columns = List.of(CsvColumn.optional("company_name", "", ""),
				CsvColumn.optional("source", "", ""), CsvColumn.optional("email", "", "").alias("Work Email"));

		CsvReader.CsvTable table = CsvReader.readWorkbook(TestWorkbooks.of(sheets), columns, 100);

		assertThat(table.sheets()).containsExactly("Companies", "People");
		assertThat(table.ignoredSheets()).containsExactly("Notes");
		assertThat(table.unknownColumns()).containsExactly("Extra");
		assertThat(table.rows()).extracting(CsvRow::label)
			.containsExactly("sheet 'Companies' row 2", "sheet 'People' row 2");
		assertThat(table.rows().get(0).get("company_name")).isEqualTo("Acme");
		assertThat(table.rows().get(1).get("email")).isEqualTo("sam@contoso.example");
	}

	@Test
	void aWorkbookWithoutTheRequiredColumnsIsRefused() {
		List<CsvColumn> columns = List.of(CsvColumn.required("keyword", "", ""), CsvColumn.optional("volume", "", ""));
		assertThatThrownBy(() -> CsvReader.readWorkbook(TestWorkbooks.of(List.of(List.of("volume"), List.of(number("3")))),
				columns, 10))
			.extracting("code")
			.isEqualTo("CSV_MISSING_COLUMNS");
		assertThatThrownBy(() -> CsvReader.readWorkbook(TestWorkbooks.of(List.of(List.of("Other"), List.of("x"))),
				columns, 10))
			.extracting("code")
			.isEqualTo("CSV_MISSING_COLUMNS");
	}

}
