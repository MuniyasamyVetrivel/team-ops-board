package com.teamops.marketing.lead.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;

import com.teamops.common.config.BusinessCalendar;
import com.teamops.common.csv.CsvColumn;
import com.teamops.common.csv.CsvImporter;
import com.teamops.common.csv.ImportDtos.ImportOption;
import com.teamops.common.csv.ImportDtos.ImportOption.Kind;
import com.teamops.common.csv.RowReader;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.marketing.lead.dto.LeadDtos.SourceFields;
import com.teamops.marketing.lead.entity.LeadFollowUpStatus;
import com.teamops.marketing.lead.entity.LeadOrigin;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.LeadStatus;
import com.teamops.marketing.lead.entity.LeadType;
import com.teamops.marketing.lead.service.ReportDates.DateOrder;

import lombok.RequiredArgsConstructor;

/**
 * Bulk upload of RB2B website visitor exports (docs/lead_source, "… RB2B Visitors & Personal Leads.xlsx"). Both sheets
 * are read: a row with a person (first name, last name or email) becomes an individual lead, any other a company-only
 * lead. Every row's source is the tracking tool ({@code TRACKING_TOOL}); the report's "Source" (Google, LinkedIn, ...)
 * is kept as the traffic source, the first page visited as the landing page. "Date and Time" is US style with a time
 * zone and is converted to the business day and time.
 */
@Component
@RequiredArgsConstructor
public class Rb2bLeadImporter implements CsvImporter<LeadImportRow> {

	public static final String TYPE = "rb2b-leads";

	static final String LEAD_DATE = "leadDate";

	private static final List<CsvColumn> COLUMNS = List.of(
			CsvColumn.optional("company_name", "Company; required for a company-only row", "Acme Manufacturing")
				.alias("Company"),
			CsvColumn.optional("first_name", "First name (personal visitors)", "Anita"),
			CsvColumn.optional("last_name", "Last name (personal visitors)", "Rao"),
			CsvColumn.optional("work_email", "Email address (personal visitors)", "anita.rao@acme.example")
				.alias("Email", "Lead Email", "Business Email"),
			CsvColumn.optional("phone_number", "Contact number", "+1 530-000-0000").alias("Phone"),
			CsvColumn.optional("job_title", "Job title (designation)", "Head of QA").alias("Title"),
			CsvColumn.optional("linkedin", "LinkedIn profile URL (personal visitors)", "https://www.linkedin.com/in/anita-rao")
				.alias("LinkedIn URL", "Profile URL"),
			CsvColumn.optional("industry", "Industry", "Information Technology"),
			CsvColumn.optional("employees_count", "Employees count", "51-200").alias("Employee Count", "Company Size"),
			CsvColumn.optional("visitor_location", "Where the visitor is", "Chennai, TN").alias("Location"),
			CsvColumn.optional("company_website", "Company website", "https://acme.example").alias("Website"),
			CsvColumn.optional("company_linkedin_url", "Company LinkedIn page", "https://www.linkedin.com/company/acme")
				.alias("Company LinkedIn"),
			CsvColumn.optional("company_location", "Company location", "Melbourne, Australia"),
			CsvColumn.optional("source", "Traffic source (Google, LinkedIn, Bing, ...)", "Google")
				.alias("Traffic Source", "Referrer"),
			CsvColumn.optional("pages_visited", "Pages visited, one per line", "https://tritusa.com.au/contact-us/")
				.alias("Pages", "Page Visited"),
			CsvColumn.optional("date_and_time", "When the visit was, e.g. 08/09/2026 12:44 AM EDT (month first)",
					"08/09/2026 12:44 AM EDT").alias("Date", "Visit Date", "Last Seen", "Date & Time"));

	private static final LeadImports.Columns CHECKED = new LeadImports.Columns("first_name", "company_name",
			"date_and_time", "work_email");

	private final LeadImports imports;

	private final BusinessCalendar calendar;

	@Override
	public String type() {
		return TYPE;
	}

	@Override
	public String label() {
		return "RB2B visitors";
	}

	@Override
	public String description() {
		return "Website visitors identified by RB2B (Excel or CSV): company-level visitors become company-only leads, personal-level visitors individual leads, all from the tracking tool.";
	}

	@Override
	public String permission() {
		return LeadService.LEAD_EDIT;
	}

	@Override
	public List<CsvColumn> columns() {
		return COLUMNS;
	}

	@Override
	public List<ImportOption> options(AuthenticatedUser actor) {
		return List.of(EmailCampaignLeadImporter.leadTypeOption(),
				new ImportOption(LEAD_DATE, "Date for rows without a date", Kind.DATE, false,
						"Used for rows with an empty Date and Time, such as the personal-level sheet.",
						calendar.today().toString(), List.of()),
				LeadImports.dateOrderOption(DateOrder.MONTH_FIRST));
	}

	@Override
	public ImportSession<LeadImportRow> open(AuthenticatedUser actor) {
		return open(actor, ImportOptions.NONE);
	}

	@Override
	public ImportSession<LeadImportRow> open(AuthenticatedUser actor, ImportOptions options) {
		LeadType leadType = options.get(EmailCampaignLeadImporter.LEAD_TYPE) == null ? LeadType.PROSPECTIVE
				: LeadType.valueOf(options.get(EmailCampaignLeadImporter.LEAD_TYPE));
		LocalDate fallbackDate = options.get(LEAD_DATE) == null ? null : LocalDate.parse(options.get(LEAD_DATE));
		DateOrder dateOrder = LeadImports.dateOrder(options, DateOrder.MONTH_FIRST);

		return new ImportSession<>() {

			@Override
			public LeadImportRow parse(RowReader row) {
				String name = LeadImports.fullName(LeadImports.text(row, "first_name", 100),
						LeadImports.text(row, "last_name", 100));
				String email = LeadImports.email(row, "work_email");
				String company = LeadImports.text(row, "company_name", 200);
				String phone = LeadImports.text(row, "phone_number", 50);
				String designation = LeadImports.text(row, "job_title", 200);
				String linkedin = LeadImports.url(row, "linkedin");
				String industry = LeadImports.text(row, "industry", 200);
				String size = LeadImports.text(row, "employees_count", 50);
				String location = LeadImports.text(row, "visitor_location", 200);
				String website = LeadImports.url(row, "company_website");
				String companyLinkedin = LeadImports.url(row, "company_linkedin_url");
				String companyLocation = LeadImports.text(row, "company_location", 200);
				String trafficSource = LeadImports.text(row, "source", 100);
				String pages = LeadImports.urls(row, "pages_visited", 2000);
				ReportDates.Received received = received(row);
				if (!row.valid()) {
					return null;
				}
				boolean person = name != null || email != null;
				if (person && name == null) {
					row.error("first_name", "First name or last name is required for a personal visitor");
					return null;
				}
				String landingPage = pages == null ? null : pages.lines().findFirst().orElse(null);
				SourceFields fields = new SourceFields(null, null, null, null, pages, null,
						landingPage != null && landingPage.length() <= 500 ? landingPage : null, null, null, null,
						trafficSource);
				LeadImportRow lead = new LeadImportRow(LeadOrigin.RB2B, null, leadType,
						person ? LeadRecordType.INDIVIDUAL : LeadRecordType.COMPANY, name, designation, company, email,
						phone, linkedin, website, companyLinkedin, null, location, industry, size, companyLocation,
						LeadSourceType.TRACKING_TOOL, fields, null, received.date(), received.time(), LeadStatus.NEW,
						LeadFollowUpStatus.NOT_STARTED, null, null, null, null, null, null, null);
				imports.check(row, lead, CHECKED, actor);
				return row.valid() ? lead : null;
			}

			@Override
			public String key(LeadImportRow record) {
				return LeadImports.key(record);
			}

			@Override
			public int commit(List<LeadImportRow> records) {
				return imports.commit(records, actor);
			}

			private ReportDates.Received received(RowReader row) {
				String value = LeadImports.text(row, "date_and_time", 100);
				if (value == null) {
					if (fallbackDate == null) {
						row.error("date_and_time", "Required: fill it in, or choose a date for rows without one");
						return null;
					}
					return new ReportDates.Received(fallbackDate, null);
				}
				try {
					return ReportDates.parse(value, calendar.zone(), dateOrder);
				}
				catch (IllegalArgumentException ex) {
					row.error("date_and_time", ex.getMessage());
					return null;
				}
			}

		};
	}

}
