package com.teamops.common.csv;

import java.util.List;
import java.util.Map;

/** Responses of the CSV import flow: definition → preview (valid, invalid, errors) → commit. */
public final class ImportDtos {

	private ImportDtos() {
	}

	/** What an importer accepts, for the import dialog and the template. */
	public record ImportDefinition(String type, String label, String description, List<CsvColumn> columns,
			int maxRows, List<ImportOption> options) {

		public ImportDefinition(String type, String label, String description, List<CsvColumn> columns, int maxRows) {
			this(type, label, description, columns, maxRows, List.of());
		}

	}

	/**
	 * A choice the user makes once for the whole file (e.g. the lead type, or the campaign the rows came from), sent
	 * with the preview and the commit as {@code option.<key>} parameters. {@code choices} lists the allowed values of a
	 * CHOICE option; {@code defaultValue} is used when nothing is sent.
	 */
	public record ImportOption(String key, String label, Kind kind, boolean required, String description,
			String defaultValue, List<Choice> choices) {

		public enum Kind {
			TEXT, DATE, CHOICE
		}

		public record Choice(String value, String label) {
		}

		public ImportOption {
			choices = choices == null ? List.of() : List.copyOf(choices);
		}

	}

	/** A problem with one cell; {@code column} is {@code null} when it concerns the whole row. */
	public record CellError(String column, String message) {
	}

	/**
	 * A row as uploaded (raw cell text per known column) with its errors, if any. {@code sheet} names its sheet in a
	 * workbook with several sheets, and is null otherwise.
	 */
	public record PreviewRow(int line, Map<String, String> values, List<CellError> errors, String sheet) {

		public PreviewRow(int line, Map<String, String> values, List<CellError> errors) {
			this(line, values, errors, null);
		}

	}

	/**
	 * The validation result. Nothing has been saved. {@code checksum} identifies the previewed file and must be sent
	 * back on commit. Only the first rows of each kind are listed; the counts cover the whole file.
	 */
	public record ImportPreview(String type, String fileName, String checksum, List<String> columns,
			List<String> unknownColumns, int totalRows, int validCount, int invalidCount, List<PreviewRow> validRows,
			List<PreviewRow> invalidRows, List<String> sheets, List<String> ignoredSheets) {

		public ImportPreview(String type, String fileName, String checksum, List<String> columns,
				List<String> unknownColumns, int totalRows, int validCount, int invalidCount, List<PreviewRow> validRows,
				List<PreviewRow> invalidRows) {
			this(type, fileName, checksum, columns, unknownColumns, totalRows, validCount, invalidCount, validRows,
					invalidRows, List.of(), List.of());
		}

	}

	/** {@code resultFile} is only present for importers that hand a file back, and is shown only this once. */
	public record ImportResult(String type, int imported, int skipped, ResultFile resultFile) {

		public ImportResult(String type, int imported, int skipped) {
			this(type, imported, skipped, null);
		}

	}

	/** A CSV file for the user to download from the import result. */
	public record ResultFile(String fileName, String content) {

		@Override
		public String toString() {
			return "ResultFile[fileName=" + fileName + "]";
		}

	}

}
