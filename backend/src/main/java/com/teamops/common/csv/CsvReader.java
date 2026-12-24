package com.teamops.common.csv;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import com.teamops.common.exception.ApiException;

/**
 * Reads an uploaded CSV (UTF-8, optional BOM, comma separated, RFC 4180 quoting) or Excel workbook (.xlsx, every
 * sheet; see {@link XlsxReader}) into rows keyed by the importer's column names. File-level problems (no header,
 * missing required columns, too many rows) fail the whole file with a 400; row-level problems are reported by the
 * importer per row.
 */
public final class CsvReader {

	private static final CSVFormat FORMAT = CSVFormat.RFC4180;

	private CsvReader() {
	}

	/**
	 * The header and the non-blank data rows, in file order. Unknown columns are ignored. For a workbook,
	 * {@code sheets} names the sheets read and {@code ignoredSheets} those with none of the importer's columns; both are
	 * empty for a CSV.
	 */
	public record CsvTable(List<String> unknownColumns, List<CsvRow> rows, List<String> sheets,
			List<String> ignoredSheets) {

		public CsvTable(List<String> unknownColumns, List<CsvRow> rows) {
			this(unknownColumns, rows, List.of(), List.of());
		}

	}

	public static CsvTable read(byte[] bytes, List<CsvColumn> columns, int maxRows) {
		String text = decode(bytes);
		List<CSVRecord> records;
		try (CSVParser parser = CSVParser.parse(new StringReader(text), FORMAT)) {
			records = parser.getRecords();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		catch (RuntimeException ex) {
			throw ApiException.badRequest("CSV_MALFORMED", "The file is not valid CSV. Check for unclosed quotes.");
		}
		if (records.isEmpty()) {
			throw ApiException.badRequest("CSV_EMPTY", "The file is empty. Download the template to see the columns.");
		}
		List<XlsxReader.Line> lines = new ArrayList<>();
		for (CSVRecord record : records) {
			// Line numbers as a spreadsheet shows them: the header is line 1.
			lines.add(new XlsxReader.Line((int) record.getRecordNumber(), record.toList()));
		}
		Header header = header(lines.get(0), columns);
		requireColumns(header, columns, null);
		List<CsvRow> rows = new ArrayList<>();
		addRows(rows, lines.subList(1, lines.size()), header, null, maxRows);
		return new CsvTable(header.unknown(), List.copyOf(rows));
	}

	/**
	 * Reads every sheet of a workbook whose first non-blank row names at least one of the importer's columns; the
	 * others (notes, pivot tables) are listed as ignored. A sheet that is read must have the required columns.
	 */
	public static CsvTable readWorkbook(byte[] bytes, List<CsvColumn> columns, int maxRows) {
		List<XlsxReader.Sheet> sheets = XlsxReader.read(bytes, maxRows);
		List<String> used = new ArrayList<>();
		List<String> ignored = new ArrayList<>();
		List<String> unknown = new ArrayList<>();
		List<CsvRow> rows = new ArrayList<>();
		boolean named = sheets.size() > 1;
		for (XlsxReader.Sheet sheet : sheets) {
			if (sheet.lines().isEmpty()) {
				ignored.add(sheet.name());
				continue;
			}
			Header header = header(sheet.lines().get(0), columns);
			if (header.positions().isEmpty()) {
				ignored.add(sheet.name());
				continue;
			}
			requireColumns(header, columns, named ? sheet.name() : null);
			used.add(sheet.name());
			header.unknown().stream().filter(c -> !unknown.contains(c)).forEach(unknown::add);
			addRows(rows, sheet.lines().subList(1, sheet.lines().size()), header, named ? sheet.name() : null, maxRows);
		}
		if (used.isEmpty()) {
			throw ApiException.badRequest("CSV_MISSING_COLUMNS", "No sheet in this workbook has the import's columns ("
					+ columns.stream().limit(4).map(CsvColumn::name).collect(Collectors.joining(", "))
					+ ", ...). Download the template to see them.");
		}
		return new CsvTable(List.copyOf(unknown), List.copyOf(rows), List.copyOf(used), List.copyOf(ignored));
	}

	/** Which file column holds which importer column, and the header cells that match none. */
	private record Header(Map<Integer, String> positions, List<String> unknown) {
	}

	private static Header header(XlsxReader.Line line, List<CsvColumn> columns) {
		Map<String, CsvColumn> known = new HashMap<>();
		columns.forEach(column -> {
			known.put(CsvColumn.normalise(column.name()), column);
			column.aliases().forEach(alias -> known.putIfAbsent(CsvColumn.normalise(alias), column));
		});
		Map<Integer, String> positions = new LinkedHashMap<>();
		List<String> unknown = new ArrayList<>();
		for (int i = 0; i < line.cells().size(); i++) {
			String cell = line.cells().get(i);
			CsvColumn column = known.get(CsvColumn.normalise(cell));
			if (column == null) {
				if (!cell.isBlank()) {
					unknown.add(cell.strip());
				}
			}
			else if (positions.containsValue(column.name())) {
				throw ApiException.badRequest("CSV_DUPLICATE_COLUMN", "The column '" + column.name() + "' appears twice");
			}
			else {
				positions.put(i, column.name());
			}
		}
		return new Header(positions, List.copyOf(unknown));
	}

	private static void requireColumns(Header header, List<CsvColumn> columns, String sheet) {
		List<String> missing = columns.stream()
			.filter(CsvColumn::required)
			.map(CsvColumn::name)
			.filter(name -> !header.positions().containsValue(name))
			.toList();
		if (!missing.isEmpty()) {
			throw ApiException.badRequest("CSV_MISSING_COLUMNS", "Missing required column" + (missing.size() > 1 ? "s" : "")
					+ (sheet == null ? "" : " in sheet '" + sheet + "'") + ": " + String.join(", ", missing));
		}
	}

	private static void addRows(List<CsvRow> rows, List<XlsxReader.Line> lines, Header header, String sheet, int maxRows) {
		for (XlsxReader.Line line : lines) {
			Map<String, String> values = new LinkedHashMap<>();
			boolean blank = true;
			for (Map.Entry<Integer, String> position : header.positions().entrySet()) {
				String value = position.getKey() < line.cells().size() ? line.cells().get(position.getKey()) : "";
				values.put(position.getValue(), value);
				blank &= CsvRow.isBlank(value);
			}
			if (blank) {
				continue;
			}
			if (rows.size() == maxRows) {
				throw ApiException.badRequest("CSV_TOO_MANY_ROWS",
						"A file can hold at most " + maxRows + " rows. Split it into smaller files.");
			}
			rows.add(new CsvRow(line.number(), values, sheet));
		}
	}

	private static String decode(byte[] bytes) {
		try {
			String text = StandardCharsets.UTF_8.newDecoder()
				.onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT)
				.decode(ByteBuffer.wrap(bytes))
				.toString();
			return text.startsWith("﻿") ? text.substring(1) : text;
		}
		catch (CharacterCodingException ex) {
			throw ApiException.badRequest("CSV_ENCODING", "Save the file as CSV UTF-8 and upload it again.");
		}
	}

}
