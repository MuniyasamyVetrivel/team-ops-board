package com.teamops.common.csv;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.teamops.common.audit.AuditAction;
import com.teamops.common.audit.AuditService;
import com.teamops.common.csv.CsvImporter.Area;
import com.teamops.common.csv.CsvImporter.ImportOptions;
import com.teamops.common.csv.CsvImporter.ImportSession;
import com.teamops.common.csv.CsvReader.CsvTable;
import com.teamops.common.csv.ImportDtos.CellError;
import com.teamops.common.csv.ImportDtos.ImportDefinition;
import com.teamops.common.csv.ImportDtos.ImportOption;
import com.teamops.common.csv.ImportDtos.ImportPreview;
import com.teamops.common.csv.ImportDtos.ImportResult;
import com.teamops.common.csv.ImportDtos.PreviewRow;
import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.storage.UploadPolicy;
import com.teamops.common.web.ClientInfo;

/**
 * The CSV import flow (brief section 53): upload → validate every row → preview valid rows, invalid rows and their
 * errors → commit. A file is a UTF-8 CSV or an Excel workbook (.xlsx, every sheet with the importer's columns), and
 * may come with the importer's options ({@link CsvImporter#options}), which are part of what the checksum binds. Nothing is saved by the preview. The commit re-validates the same file (identified by its
 * checksum) in one transaction, never saves an invalid row, and refuses to run while rows have errors unless the
 * user explicitly chose to skip them.
 */
@Service
public class CsvImportService {

	public static final int MAX_ROWS = 5_000;

	public static final long MAX_BYTES = 2L * 1024 * 1024;

	static final int PREVIEW_VALID_ROWS = 100;

	static final int PREVIEW_INVALID_ROWS = 500;

	private final Map<String, CsvImporter<?>> importers = new LinkedHashMap<>();

	private final AuditService auditService;

	/** Importers are optional beans: modules register theirs as they are built. */
	@Autowired
	public CsvImportService(ObjectProvider<CsvImporter<?>> importers, AuditService auditService) {
		this(importers.orderedStream().toList(), auditService);
	}

	CsvImportService(List<CsvImporter<?>> importers, AuditService auditService) {
		this.auditService = auditService;
		for (CsvImporter<?> importer : importers) {
			if (this.importers.put(importer.type(), importer) != null) {
				throw new IllegalStateException("Two CSV importers use the type " + importer.type());
			}
		}
	}

	/** Importers of the area the actor may use. */
	public List<ImportDefinition> definitions(Area area, AuthenticatedUser actor) {
		return importers.values()
			.stream()
			.filter(importer -> importer.area() == area && allowed(importer, actor))
			.sorted(Comparator.comparing(CsvImporter::label))
			.map(importer -> definition(importer, actor))
			.toList();
	}

	/** A header row plus one example row. */
	public byte[] template(Area area, String type, AuthenticatedUser actor) {
		CsvImporter<?> importer = importer(area, type, actor);
		List<String> header = importer.columns().stream().map(CsvColumn::name).toList();
		List<String> example = importer.columns().stream().map(c -> c.example() == null ? "" : c.example()).toList();
		return CsvWriter.write(header, List.of(example));
	}

	@Transactional(readOnly = true)
	public ImportPreview preview(Area area, String type, MultipartFile file, AuthenticatedUser actor) {
		return preview(area, type, file, Map.of(), actor);
	}

	/** {@code options} holds the importer's options by key; unknown keys are ignored. */
	@Transactional(readOnly = true)
	public ImportPreview preview(Area area, String type, MultipartFile file, Map<String, String> options,
			AuthenticatedUser actor) {
		CsvImporter<?> importer = importer(area, type, actor);
		ImportOptions checked = options(importer, options, actor);
		Upload upload = read(file, checked);
		Parsed<?> parsed = parse(importer, upload, checked, actor);
		return new ImportPreview(importer.type(), upload.fileName(), upload.checksum(),
				importer.columns().stream().map(CsvColumn::name).toList(), parsed.table().unknownColumns(),
				parsed.table().rows().size(), parsed.records().size(), parsed.invalidCount(),
				parsed.validRows().subList(0, Math.min(PREVIEW_VALID_ROWS, parsed.validRows().size())),
				parsed.invalidRows().subList(0, Math.min(PREVIEW_INVALID_ROWS, parsed.invalidRows().size())),
				parsed.table().sheets(), parsed.table().ignoredSheets());
	}

	@Transactional
	public ImportResult commit(Area area, String type, MultipartFile file, String checksum, boolean skipInvalid,
			AuthenticatedUser actor, ClientInfo client) {
		return commit(area, type, file, Map.of(), checksum, skipInvalid, actor, client);
	}

	/** Imports the previewed file with the same options; other options change the checksum. */
	@Transactional
	public ImportResult commit(Area area, String type, MultipartFile file, Map<String, String> options, String checksum,
			boolean skipInvalid, AuthenticatedUser actor, ClientInfo client) {
		CsvImporter<?> importer = importer(area, type, actor);
		ImportOptions checked = options(importer, options, actor);
		Upload upload = read(file, checked);
		if (!upload.checksum().equalsIgnoreCase(checksum == null ? "" : checksum.strip())) {
			throw ApiException.conflict("IMPORT_FILE_CHANGED",
					"This is not the file and the choices you previewed. Preview it again before importing.");
		}
		Parsed<?> parsed = parse(importer, upload, checked, actor);
		if (parsed.invalidCount() > 0 && !skipInvalid) {
			throw ApiException.badRequest("IMPORT_HAS_ERRORS", parsed.invalidCount() + " row"
					+ (parsed.invalidCount() == 1 ? " has" : "s have")
					+ " errors. Fix the file, or confirm that those rows should be skipped.");
		}
		if (parsed.records().isEmpty()) {
			throw ApiException.badRequest("NOTHING_TO_IMPORT", "The file has no valid rows to import");
		}
		int imported = parsed.commit();
		Map<String, Object> details = new HashMap<>(Map.of("type", importer.type(), "fileName", upload.fileName(),
				"checksum", upload.checksum(), "imported", imported, "skipped", parsed.invalidCount()));
		if (!checked.values().isEmpty()) {
			details.put("options", new TreeMap<>(checked.values()));
		}
		auditService.record(AuditAction.CSV_IMPORTED, actor.id(), "IMPORT", null, details, client);
		return new ImportResult(importer.type(), imported, parsed.invalidCount(), parsed.session().resultFile());
	}

	private CsvImporter<?> importer(Area area, String type, AuthenticatedUser actor) {
		CsvImporter<?> importer = importers.get(type);
		if (importer == null || importer.area() != area) {
			throw ApiException.notFound("IMPORT_TYPE_NOT_FOUND", "There is no import for '" + type + "'");
		}
		if (!allowed(importer, actor)) {
			throw ApiException.forbidden("IMPORT_NOT_ALLOWED", "You do not have permission to import " + importer.label());
		}
		return importer;
	}

	private static boolean allowed(CsvImporter<?> importer, AuthenticatedUser actor) {
		return actor.isSuperAdmin() || actor.hasPermission(importer.permission());
	}

	private ImportDefinition definition(CsvImporter<?> importer, AuthenticatedUser actor) {
		return new ImportDefinition(importer.type(), importer.label(), importer.description(), importer.columns(),
				MAX_ROWS, importer.options(actor));
	}

	/**
	 * Checks the sent options against the importer's: required ones present, dates valid, choices among the offered
	 * ones, text at most {@link #MAX_OPTION_LENGTH} characters. Missing ones take their default.
	 */
	static ImportOptions options(CsvImporter<?> importer, Map<String, String> sent, AuthenticatedUser actor) {
		List<ImportOption> declared = importer.options(actor);
		if (declared.isEmpty()) {
			return ImportOptions.NONE;
		}
		Map<String, String> values = new HashMap<>();
		for (ImportOption option : declared) {
			String value = sent == null ? null : sent.get(option.key());
			value = value == null || value.isBlank() ? option.defaultValue() : value.strip();
			if (value == null || value.isBlank()) {
				if (option.required()) {
					throw ApiException.badRequest("IMPORT_OPTION_REQUIRED", option.label() + " is required");
				}
				continue;
			}
			if (value.length() > MAX_OPTION_LENGTH) {
				throw ApiException.badRequest("IMPORT_OPTION_INVALID",
						option.label() + " must be at most " + MAX_OPTION_LENGTH + " characters");
			}
			switch (option.kind()) {
				case DATE -> {
					try {
						LocalDate.parse(value);
					}
					catch (DateTimeParseException ex) {
						throw ApiException.badRequest("IMPORT_OPTION_INVALID", option.label() + " must be a date like 2026-10-31");
					}
				}
				case CHOICE -> {
					String chosen = value;
					if (option.choices().stream().noneMatch(c -> c.value().equals(chosen))) {
						throw ApiException.badRequest("IMPORT_OPTION_INVALID", option.label() + " is not one of the choices");
					}
				}
				case TEXT -> {
					// any text
				}
			}
			values.put(option.key(), value);
		}
		return new ImportOptions(values);
	}

	static final int MAX_OPTION_LENGTH = 200;

	private record Upload(String fileName, byte[] bytes, String checksum, boolean workbook) {
	}

	private static Upload read(MultipartFile file, ImportOptions options) {
		if (file == null) {
			throw ApiException.badRequest("MISSING_FILE", "No file was uploaded");
		}
		UploadPolicy.Checked checked = UploadPolicy.check(file.getOriginalFilename(), file.getSize(), MAX_BYTES);
		boolean workbook = checked.extension().equals("xlsx");
		if (!workbook && !checked.extension().equals("csv")) {
			throw ApiException.badRequest("CSV_REQUIRED",
					"Upload a .csv or .xlsx file. For an older .xls workbook, save it as Excel Workbook (.xlsx) first.");
		}
		try {
			byte[] bytes = file.getBytes();
			return new Upload(checked.fileName(), bytes, checksum(bytes, options), workbook);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/** The file's SHA-256, extended with the options (sorted) when there are any. */
	static String checksum(byte[] bytes, ImportOptions options) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			digest.update(bytes);
			if (!options.values().isEmpty()) {
				digest.update((byte) 0);
				new TreeMap<>(options.values()).forEach((key, value) -> digest
					.update((key + "=" + value + "\n").getBytes(StandardCharsets.UTF_8)));
			}
			return HexFormat.of().formatHex(digest.digest());
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Every row validated: the records to save, and the rows for the preview. */
	private record Parsed<T>(CsvTable table, ImportSession<T> session, List<T> records, List<PreviewRow> validRows,
			List<PreviewRow> invalidRows) {

		int invalidCount() {
			return invalidRows.size();
		}

		int commit() {
			return session.commit(records);
		}

	}

	private static <T> Parsed<T> parse(CsvImporter<T> importer, Upload upload, ImportOptions options,
			AuthenticatedUser actor) {
		CsvTable table = upload.workbook() ? CsvReader.readWorkbook(upload.bytes(), importer.columns(), MAX_ROWS)
				: CsvReader.read(upload.bytes(), importer.columns(), MAX_ROWS);
		ImportSession<T> session = importer.open(actor, options);
		Map<String, String> seen = new HashMap<>();
		List<T> records = new ArrayList<>();
		List<PreviewRow> valid = new ArrayList<>();
		List<PreviewRow> invalid = new ArrayList<>();
		for (CsvRow row : table.rows()) {
			RowReader reader = new RowReader(row, importer.columns());
			T record = session.parse(reader);
			if (reader.valid() && record != null) {
				String key = session.key(record);
				String first = key == null ? null : seen.putIfAbsent(key, row.label());
				if (first != null) {
					reader.error(null, "Duplicate of " + first);
				}
			}
			else if (reader.valid()) {
				reader.error(null, "The row could not be read");
			}
			List<CellError> errors = reader.errors();
			if (errors.isEmpty()) {
				records.add(record);
				valid.add(new PreviewRow(row.line(), row.values(), List.of(), row.sheet()));
			}
			else {
				invalid.add(new PreviewRow(row.line(), row.values(), errors, row.sheet()));
			}
		}
		return new Parsed<>(table, session, records, valid, invalid);
	}

}
