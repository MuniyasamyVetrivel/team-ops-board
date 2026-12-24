package com.teamops.common.csv;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import com.teamops.common.exception.ApiException;

/**
 * Reads the cell text of every worksheet in an Excel workbook (.xlsx) for the import flow, without a spreadsheet
 * library: an .xlsx file is a zip of XML parts. Only the parts the cell text needs are read (workbook, relationships,
 * shared strings, styles and the worksheets), each with a size limit against zip bombs, and the XML parser accepts no
 * DTD or external entity. A number formatted as a date becomes an ISO date ({@code 2026-09-17}, or
 * {@code 2026-09-17 14:30} with a time); other numbers are written without a trailing {@code .0}. Formulas give their
 * cached result.
 */
public final class XlsxReader {

	/** A worksheet's rows in file order, blank rows left out. */
	public record Sheet(String name, List<Line> lines) {
	}

	/** A row number as Excel shows it (from 1) and its cells, by column from 0; missing cells are empty strings. */
	public record Line(int number, List<String> cells) {

		boolean blank() {
			return cells.stream().allMatch(String::isBlank);
		}

	}

	static final long MAX_PART_BYTES = 30L * 1024 * 1024;

	static final long MAX_TOTAL_BYTES = 60L * 1024 * 1024;

	static final int MAX_ENTRIES = 2_000;

	static final int MAX_COLUMNS = 200;

	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

	/** Built-in number formats that show a date or time (ECMA-376 18.8.30). */
	private static final Set<Integer> DATE_FORMATS = Set.of(14, 15, 16, 17, 18, 19, 20, 21, 22, 27, 28, 29, 30, 31, 32,
			33, 34, 35, 36, 45, 46, 47, 50, 51, 52, 53, 54, 55, 56, 57, 58);

	private static final XMLInputFactory XML = secureFactory();

	private XlsxReader() {
	}

	/**
	 * Every worksheet in workbook order. Fails with a 400 when the file is not a readable workbook, or when a sheet holds
	 * more than {@code maxRows} non-blank rows besides its header.
	 */
	public static List<Sheet> read(byte[] bytes, int maxRows) {
		Map<String, byte[]> parts = unzip(bytes);
		try {
			byte[] workbook = parts.get("xl/workbook.xml");
			byte[] rels = parts.get("xl/_rels/workbook.xml.rels");
			if (workbook == null || rels == null) {
				throw unreadable();
			}
			Workbook book = workbook(workbook);
			Map<String, String> targets = relationships(rels);
			List<String> strings = parts.containsKey("xl/sharedStrings.xml") ? sharedStrings(parts.get("xl/sharedStrings.xml"))
					: List.of();
			Set<Integer> dateStyles = parts.containsKey("xl/styles.xml") ? dateStyles(parts.get("xl/styles.xml")) : Set.of();
			List<Sheet> sheets = new ArrayList<>();
			for (Map.Entry<String, String> sheet : book.sheets().entrySet()) {
				String target = targets.get(sheet.getValue());
				byte[] xml = target == null ? null : parts.get(partName(target));
				if (xml == null) {
					throw unreadable();
				}
				sheets.add(new Sheet(sheet.getKey(), lines(xml, strings, dateStyles, book.date1904(), maxRows, sheet.getKey())));
			}
			return sheets;
		}
		catch (XMLStreamException | RuntimeException ex) {
			if (ex instanceof ApiException api) {
				throw api;
			}
			throw unreadable();
		}
	}

	// --- zip ------------------------------------------------------------------------------------------------------

	private static Map<String, byte[]> unzip(byte[] bytes) {
		Map<String, byte[]> parts = new HashMap<>();
		long total = 0;
		int entries = 0;
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null) {
				if (++entries > MAX_ENTRIES) {
					throw unreadable();
				}
				String name = entry.getName();
				if (entry.isDirectory() || !wanted(name)) {
					continue;
				}
				byte[] part = readLimited(zip, Math.min(MAX_PART_BYTES, MAX_TOTAL_BYTES - total));
				total += part.length;
				parts.put(name, part);
			}
		}
		catch (IOException | IllegalArgumentException ex) {
			throw unreadable();
		}
		if (parts.isEmpty()) {
			throw unreadable();
		}
		return parts;
	}

	private static boolean wanted(String name) {
		return name.equals("xl/workbook.xml") || name.equals("xl/_rels/workbook.xml.rels")
				|| name.equals("xl/sharedStrings.xml") || name.equals("xl/styles.xml")
				|| (name.startsWith("xl/worksheets/") && name.endsWith(".xml") && name.indexOf('/', 14) < 0);
	}

	private static byte[] readLimited(InputStream in, long limit) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		long read = 0;
		int n;
		while ((n = in.read(buffer)) > 0) {
			read += n;
			if (read > limit) {
				throw ApiException.badRequest("XLSX_TOO_LARGE",
						"The workbook is too large once unpacked. Remove unused sheets or split the file.");
			}
			out.write(buffer, 0, n);
		}
		return out.toByteArray();
	}

	/** A relationship target as a zip entry name: relative to {@code xl/}, or absolute from the package root. */
	private static String partName(String target) {
		String name = target.startsWith("/") ? target.substring(1) : "xl/" + target;
		// Normalise "xl/./worksheets" and "xl/../xl/worksheets".
		List<String> segments = new ArrayList<>();
		for (String segment : name.split("/")) {
			if (segment.equals("..")) {
				if (!segments.isEmpty()) {
					segments.removeLast();
				}
			}
			else if (!segment.isEmpty() && !segment.equals(".")) {
				segments.add(segment);
			}
		}
		return String.join("/", segments);
	}

	// --- parts ----------------------------------------------------------------------------------------------------

	private record Workbook(Map<String, String> sheets, boolean date1904) {
	}

	/** Sheet names in workbook order, each with its relationship id. */
	private static Workbook workbook(byte[] xml) throws XMLStreamException {
		Map<String, String> sheets = new LinkedHashMap<>();
		boolean date1904 = false;
		XMLStreamReader r = reader(xml);
		try {
			while (r.hasNext()) {
				if (r.next() != XMLStreamConstants.START_ELEMENT) {
					continue;
				}
				switch (r.getLocalName()) {
					case "workbookPr" -> date1904 = truthy(attribute(r, "date1904"));
					case "sheet" -> {
						String name = attribute(r, "name");
						String id = attribute(r, "id");
						if (name != null && id != null) {
							sheets.put(name, id);
						}
					}
					default -> {
						// not needed
					}
				}
			}
		}
		finally {
			r.close();
		}
		return new Workbook(sheets, date1904);
	}

	private static Map<String, String> relationships(byte[] xml) throws XMLStreamException {
		Map<String, String> targets = new HashMap<>();
		XMLStreamReader r = reader(xml);
		try {
			while (r.hasNext()) {
				if (r.next() == XMLStreamConstants.START_ELEMENT && r.getLocalName().equals("Relationship")) {
					String id = attribute(r, "Id");
					String target = attribute(r, "Target");
					if (id != null && target != null) {
						targets.put(id, target);
					}
				}
			}
		}
		finally {
			r.close();
		}
		return targets;
	}

	/** The shared string table; rich text runs are joined, phonetic hints ({@code rPh}) left out. */
	private static List<String> sharedStrings(byte[] xml) throws XMLStreamException {
		List<String> strings = new ArrayList<>();
		XMLStreamReader r = reader(xml);
		try {
			StringBuilder current = null;
			int phonetic = 0;
			while (r.hasNext()) {
				int event = r.next();
				if (event == XMLStreamConstants.START_ELEMENT) {
					switch (r.getLocalName()) {
						case "si" -> current = new StringBuilder();
						case "rPh" -> phonetic++;
						case "t" -> {
							String text = r.getElementText();
							if (current != null && phonetic == 0) {
								current.append(text);
							}
						}
						default -> {
							// formatting
						}
					}
				}
				else if (event == XMLStreamConstants.END_ELEMENT) {
					if (r.getLocalName().equals("rPh")) {
						phonetic--;
					}
					else if (r.getLocalName().equals("si") && current != null) {
						strings.add(current.toString());
						current = null;
					}
				}
			}
		}
		finally {
			r.close();
		}
		return strings;
	}

	/** The indexes of the cell styles ({@code cellXfs}) whose number format shows a date or time. */
	private static Set<Integer> dateStyles(byte[] xml) throws XMLStreamException {
		Map<Integer, String> customFormats = new HashMap<>();
		List<Integer> styleFormats = new ArrayList<>();
		XMLStreamReader r = reader(xml);
		try {
			boolean inCellXfs = false;
			while (r.hasNext()) {
				int event = r.next();
				if (event == XMLStreamConstants.START_ELEMENT) {
					switch (r.getLocalName()) {
						case "numFmt" -> {
							Integer id = integer(attribute(r, "numFmtId"));
							String code = attribute(r, "formatCode");
							if (id != null && code != null) {
								customFormats.put(id, code);
							}
						}
						case "cellXfs" -> inCellXfs = true;
						case "xf" -> {
							if (inCellXfs) {
								Integer id = integer(attribute(r, "numFmtId"));
								styleFormats.add(id == null ? 0 : id);
							}
						}
						default -> {
							// fonts, fills, borders
						}
					}
				}
				else if (event == XMLStreamConstants.END_ELEMENT && r.getLocalName().equals("cellXfs")) {
					inCellXfs = false;
				}
			}
		}
		finally {
			r.close();
		}
		Set<Integer> dates = new HashSet<>();
		for (int i = 0; i < styleFormats.size(); i++) {
			int format = styleFormats.get(i);
			if (DATE_FORMATS.contains(format) || (customFormats.containsKey(format) && isDateFormat(customFormats.get(format)))) {
				dates.add(i);
			}
		}
		return dates;
	}

	/** Whether a custom number format shows a date or time: quoted text, escapes and [colour] tags do not count. */
	static boolean isDateFormat(String code) {
		String section = code.split(";", -1)[0];
		String bare = section.replaceAll("\"[^\"]*\"", "")
			.replaceAll("\\\\.", "")
			.replaceAll("\\[(?![hms]+\\])[^\\]]*\\]", "")
			.toLowerCase(Locale.ROOT);
		return !bare.contains("general") && bare.matches(".*[ymdhs].*");
	}

	private static List<Line> lines(byte[] xml, List<String> strings, Set<Integer> dateStyles, boolean date1904,
			int maxRows, String sheet) throws XMLStreamException {
		List<Line> lines = new ArrayList<>();
		XMLStreamReader r = reader(xml);
		try {
			int rowNumber = 0;
			TreeMap<Integer, String> cells = null;
			int nextColumn = 0;
			while (r.hasNext()) {
				int event = r.next();
				if (event == XMLStreamConstants.START_ELEMENT) {
					switch (r.getLocalName()) {
						case "row" -> {
							Integer number = integer(attribute(r, "r"));
							rowNumber = number == null ? rowNumber + 1 : number;
							cells = new TreeMap<>();
							nextColumn = 0;
						}
						case "c" -> {
							if (cells == null) {
								break;
							}
							String ref = attribute(r, "r");
							int column = ref == null ? nextColumn : column(ref);
							nextColumn = column + 1;
							String value = cell(r, strings, dateStyles, date1904);
							if (column < MAX_COLUMNS && !value.isEmpty()) {
								cells.put(column, value);
							}
						}
						default -> {
							// sheet properties, merged cells, ...
						}
					}
				}
				else if (event == XMLStreamConstants.END_ELEMENT && r.getLocalName().equals("row") && cells != null) {
					List<String> values = new ArrayList<>();
					if (!cells.isEmpty()) {
						for (int i = 0; i <= cells.lastKey(); i++) {
							values.add(cells.getOrDefault(i, ""));
						}
					}
					Line line = new Line(rowNumber, List.copyOf(values));
					if (!line.blank()) {
						if (lines.size() > maxRows) {
							throw ApiException.badRequest("CSV_TOO_MANY_ROWS", "The sheet '" + sheet + "' has more than "
									+ maxRows + " rows. Split it into smaller files.");
						}
						lines.add(line);
					}
					cells = null;
				}
			}
		}
		finally {
			r.close();
		}
		return lines;
	}

	/** Reads one {@code <c>} element up to its end tag and returns its text. */
	private static String cell(XMLStreamReader r, List<String> strings, Set<Integer> dateStyles, boolean date1904)
			throws XMLStreamException {
		String type = attribute(r, "t");
		Integer style = integer(attribute(r, "s"));
		String value = null;
		StringBuilder inline = new StringBuilder();
		int depth = 1;
		while (depth > 0 && r.hasNext()) {
			int event = r.next();
			if (event == XMLStreamConstants.START_ELEMENT) {
				String name = r.getLocalName();
				if (name.equals("v")) {
					value = r.getElementText();
				}
				else if (name.equals("t")) {
					inline.append(r.getElementText());
				}
				else {
					depth++;
				}
			}
			else if (event == XMLStreamConstants.END_ELEMENT) {
				depth--;
			}
		}
		if ("inlineStr".equals(type)) {
			return inline.toString();
		}
		if (value == null) {
			return "";
		}
		return switch (type == null ? "n" : type) {
			case "s" -> {
				Integer index = integer(value);
				yield index == null || index < 0 || index >= strings.size() ? "" : strings.get(index);
			}
			case "b" -> "1".equals(value.strip()) ? "TRUE" : "FALSE";
			case "e" -> "";
			case "str", "d" -> value;
			default -> number(value, style != null && dateStyles.contains(style), date1904);
		};
	}

	/** A numeric cell: an ISO date or date-time when its style shows a date, else the number without exponent. */
	static String number(String raw, boolean date, boolean date1904) {
		BigDecimal number;
		try {
			number = new BigDecimal(raw.strip());
		}
		catch (NumberFormatException ex) {
			return raw;
		}
		if (date && number.signum() >= 0 && number.compareTo(BigDecimal.valueOf(2_958_465)) <= 0) {
			long days = number.longValue();
			LocalDate epoch = date1904 ? LocalDate.of(1904, 1, 1) : LocalDate.of(1899, 12, 30);
			// Seconds of the day, rounded to the nearest second.
			long seconds = number.subtract(BigDecimal.valueOf(days)).multiply(BigDecimal.valueOf(86_400))
				.setScale(0, RoundingMode.HALF_UP)
				.longValueExact();
			LocalDateTime at = epoch.plusDays(days).atStartOfDay().plusSeconds(seconds);
			return seconds == 0 ? at.toLocalDate().toString() : DATE_TIME.format(at);
		}
		BigDecimal plain = number.stripTrailingZeros();
		return (plain.scale() < 0 ? plain.setScale(0) : plain).toPlainString();
	}

	// --- helpers --------------------------------------------------------------------------------------------------

	private static XMLInputFactory secureFactory() {
		XMLInputFactory factory = XMLInputFactory.newFactory();
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
		factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
		return factory;
	}

	private static XMLStreamReader reader(byte[] xml) throws XMLStreamException {
		return XML.createXMLStreamReader(new ByteArrayInputStream(xml));
	}

	/** An attribute by local name, whatever its namespace ({@code r:id} and transitional or strict schemas alike). */
	private static String attribute(XMLStreamReader r, String localName) {
		for (int i = 0; i < r.getAttributeCount(); i++) {
			if (r.getAttributeLocalName(i).equals(localName)) {
				return r.getAttributeValue(i);
			}
		}
		return null;
	}

	/** The 0-based column of a cell reference such as {@code AB12}. */
	static int column(String ref) {
		int column = 0;
		for (int i = 0; i < ref.length(); i++) {
			char ch = ref.charAt(i);
			if (ch < 'A' || ch > 'Z') {
				break;
			}
			column = column * 26 + (ch - 'A' + 1);
			if (column > 16_384) {
				break;
			}
		}
		return Math.max(column - 1, 0);
	}

	private static Integer integer(String value) {
		if (value == null) {
			return null;
		}
		try {
			return Integer.valueOf(value.strip());
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	private static boolean truthy(String value) {
		return value != null && (value.equals("1") || value.equalsIgnoreCase("true"));
	}

	private static ApiException unreadable() {
		return ApiException.badRequest("XLSX_UNREADABLE",
				"The file could not be read as an Excel workbook (.xlsx). Open it in Excel and save it again, or save it as CSV UTF-8.");
	}

}
