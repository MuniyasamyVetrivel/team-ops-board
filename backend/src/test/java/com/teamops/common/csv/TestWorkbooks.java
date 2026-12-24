package com.teamops.common.csv;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds small .xlsx workbooks for tests, as Excel writes them: shared strings for text, plain numbers, and numbers
 * with a date style ({@link #date}) for dates. Each sheet is a list of rows; a row is a list of cells.
 */
public final class TestWorkbooks {

	/** A numeric cell shown as a date (style 1, built-in format 14). */
	public record DateCell(double serial) {
	}

	/** A numeric cell. */
	public record NumberCell(String value) {
	}

	private TestWorkbooks() {
	}

	public static DateCell date(double serial) {
		return new DateCell(serial);
	}

	public static NumberCell number(String value) {
		return new NumberCell(value);
	}

	/** One sheet called "Sheet1". */
	public static byte[] of(List<List<Object>> rows) {
		Map<String, List<List<Object>>> sheets = new LinkedHashMap<>();
		sheets.put("Sheet1", rows);
		return of(sheets);
	}

	/** Sheets in order, by name. */
	public static byte[] of(Map<String, List<List<Object>>> sheets) {
		List<String> strings = new ArrayList<>();
		Map<String, String> parts = new LinkedHashMap<>();
		StringBuilder workbook = new StringBuilder("""
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" \
				xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""");
		StringBuilder rels = new StringBuilder("""
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""");
		int index = 1;
		for (Map.Entry<String, List<List<Object>>> sheet : sheets.entrySet()) {
			workbook.append("<sheet name=\"").append(escape(sheet.getKey())).append("\" sheetId=\"").append(index)
				.append("\" r:id=\"rId").append(index).append("\"/>");
			rels.append("<Relationship Id=\"rId").append(index)
				.append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
				.append(index).append(".xml\"/>");
			parts.put("xl/worksheets/sheet" + index + ".xml", sheet(sheet.getValue(), strings));
			index++;
		}
		workbook.append("</sheets></workbook>");
		rels.append("</Relationships>");
		parts.put("xl/workbook.xml", workbook.toString());
		parts.put("xl/_rels/workbook.xml.rels", rels.toString());
		StringBuilder shared = new StringBuilder("""
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""");
		strings.forEach(s -> shared.append("<si><t xml:space=\"preserve\">").append(escape(s)).append("</t></si>"));
		shared.append("</sst>");
		parts.put("xl/sharedStrings.xml", shared.toString());
		parts.put("xl/styles.xml", """
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
				<cellXfs count="2"><xf numFmtId="0"/><xf numFmtId="14" applyNumberFormat="1"/></cellXfs></styleSheet>""");
		return zip(parts);
	}

	/** A zip of the given parts as they are, e.g. to test a broken or hostile workbook. */
	public static byte[] zip(Map<String, String> parts) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			for (Map.Entry<String, String> part : parts.entrySet()) {
				zip.putNextEntry(new ZipEntry(part.getKey()));
				zip.write(part.getValue().getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return out.toByteArray();
	}

	private static String sheet(List<List<Object>> rows, List<String> strings) {
		StringBuilder xml = new StringBuilder("""
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""");
		for (int r = 0; r < rows.size(); r++) {
			xml.append("<row r=\"").append(r + 1).append("\">");
			List<Object> row = rows.get(r);
			for (int c = 0; c < row.size(); c++) {
				Object cell = row.get(c);
				if (cell == null) {
					continue;
				}
				String ref = column(c) + (r + 1);
				switch (cell) {
					case DateCell d -> xml.append("<c r=\"").append(ref).append("\" s=\"1\"><v>").append(d.serial())
						.append("</v></c>");
					case NumberCell n -> xml.append("<c r=\"").append(ref).append("\"><v>").append(n.value())
						.append("</v></c>");
					default -> {
						strings.add(cell.toString());
						xml.append("<c r=\"").append(ref).append("\" t=\"s\"><v>").append(strings.size() - 1)
							.append("</v></c>");
					}
				}
			}
			xml.append("</row>");
		}
		return xml.append("</sheetData></worksheet>").toString();
	}

	private static String column(int index) {
		StringBuilder name = new StringBuilder();
		for (int i = index + 1; i > 0; i = (i - 1) / 26) {
			name.insert(0, (char) ('A' + (i - 1) % 26));
		}
		return name.toString();
	}

	private static String escape(String value) {
		return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}

}
