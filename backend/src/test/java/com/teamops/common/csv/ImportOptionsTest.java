package com.teamops.common.csv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.teamops.common.csv.CsvImporter.ImportOptions;
import com.teamops.common.csv.ImportDtos.ImportOption;
import com.teamops.common.csv.ImportDtos.ImportOption.Choice;
import com.teamops.common.csv.ImportDtos.ImportOption.Kind;
import com.teamops.common.security.AuthenticatedUser;

class ImportOptionsTest {

	private static final AuthenticatedUser EDITOR = new AuthenticatedUser(7L, "arun.kumar@teamops.local", "Arun Kumar",
			7L, Set.of("EMPLOYEE"), Set.of("MARKETING_VIEW", "LEAD_EDIT"));

	/** A lead type (required, with a default), a campaign (text) and a date. */
	private final CsvImporter<String> importer = new CsvImporter<>() {

		@Override
		public String type() {
			return "report";
		}

		@Override
		public String label() {
			return "Report";
		}

		@Override
		public String description() {
			return "";
		}

		@Override
		public String permission() {
			return "LEAD_EDIT";
		}

		@Override
		public List<CsvColumn> columns() {
			return List.of(CsvColumn.required("email", "", ""));
		}

		@Override
		public List<ImportOption> options(AuthenticatedUser actor) {
			return List.of(
					new ImportOption("leadType", "Lead type", Kind.CHOICE, true, "", "PROSPECTIVE",
							List.of(new Choice("PROSPECTIVE", "Prospective"), new Choice("JOB_ENQUIRY", "Job enquiry"))),
					new ImportOption("campaign", "Campaign name", Kind.TEXT, false, "", null, List.of()),
					new ImportOption("date", "Date", Kind.DATE, false, "", null, List.of()));
		}

		@Override
		public ImportSession<String> open(AuthenticatedUser actor) {
			throw new UnsupportedOperationException();
		}

	};

	@Test
	void missingOptionsTakeTheirDefaultAndUnknownOnesAreIgnored() {
		ImportOptions options = CsvImportService.options(importer, Map.of("campaign", " SAP 5 ", "other", "x"), EDITOR);
		assertThat(options.values()).containsExactlyInAnyOrderEntriesOf(
				Map.of("leadType", "PROSPECTIVE", "campaign", "SAP 5"));
		assertThat(options.get("date")).isNull();
	}

	@Test
	void choicesDatesAndLengthsAreChecked() {
		assertThatThrownBy(() -> CsvImportService.options(importer, Map.of("leadType", "CUSTOMER"), EDITOR))
			.extracting("code")
			.isEqualTo("IMPORT_OPTION_INVALID");
		assertThatThrownBy(() -> CsvImportService.options(importer, Map.of("date", "17/09/2026"), EDITOR))
			.extracting("code")
			.isEqualTo("IMPORT_OPTION_INVALID");
		assertThatThrownBy(() -> CsvImportService.options(importer, Map.of("campaign", "x".repeat(201)), EDITOR))
			.extracting("code")
			.isEqualTo("IMPORT_OPTION_INVALID");
	}

	@Test
	void theChecksumBindsTheFileAndTheOptions() {
		byte[] file = "email\nsam@contoso.example\n".getBytes(StandardCharsets.UTF_8);
		ImportOptions prospective = new ImportOptions(Map.of("leadType", "PROSPECTIVE"));
		ImportOptions job = new ImportOptions(Map.of("leadType", "JOB_ENQUIRY"));
		assertThat(CsvImportService.checksum(file, prospective)).isEqualTo(CsvImportService.checksum(file, prospective))
			.isNotEqualTo(CsvImportService.checksum(file, job))
			.isNotEqualTo(CsvImportService.checksum(file, ImportOptions.NONE));
		// Without options the checksum is the file's own SHA-256, as before options existed.
		assertThat(CsvImportService.checksum(new byte[0], ImportOptions.NONE))
			.isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
	}

}
