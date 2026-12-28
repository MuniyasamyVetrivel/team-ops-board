package com.teamops.marketing.lead.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.teamops.common.config.BusinessCalendar;
import com.teamops.common.csv.CsvColumn;
import com.teamops.common.csv.CsvImporter;
import com.teamops.common.csv.ImportDtos.ImportOption;
import com.teamops.common.csv.ImportDtos.ImportOption.Choice;
import com.teamops.common.csv.ImportDtos.ImportOption.Kind;
import com.teamops.common.csv.RowReader;
import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.marketing.email.entity.EmailCampaign;
import com.teamops.marketing.email.repository.EmailCampaignRepository;
import com.teamops.marketing.lead.dto.LeadDtos.SourceFields;
import com.teamops.marketing.lead.entity.EmailEngagement;
import com.teamops.marketing.lead.entity.LeadFollowUpStatus;
import com.teamops.marketing.lead.entity.LeadOrigin;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.LeadStatus;
import com.teamops.marketing.lead.entity.LeadType;
import com.teamops.marketing.lead.service.ReportDates.DateOrder;

import lombok.RequiredArgsConstructor;

/**
 * Bulk upload of an email campaign report (docs/lead_source, "Email Campaign … Reports.xlsx"): one contact per row
 * who opened the email or clicked through. Every row becomes an email campaign lead ({@code EMAIL_CAMPAIGN}) of the
 * campaign named in the upload, with its engagement (opened, or opened and clicked) and the pages clicked. Reports
 * sometimes swap the headers "Lead Clicked Source URL" and "Audience Action", so each row's engagement is read from
 * whichever of the two holds it.
 */
@Component
@RequiredArgsConstructor
public class EmailCampaignLeadImporter implements CsvImporter<LeadImportRow> {

	public static final String TYPE = "email-campaign-leads";

	static final String LEAD_TYPE = "leadType";

	static final String CAMPAIGN_NAME = "campaignName";

	static final String EMAIL_CAMPAIGN = "emailCampaignId";

	static final String LEAD_DATE = "leadDate";

	/** How many sent campaigns the upload offers to link to, newest first. */
	static final int CAMPAIGN_CHOICES = 100;

	private static final List<CsvColumn> COLUMNS = List.of(
			CsvColumn.optional("first_name", "First name", "Anita"),
			CsvColumn.optional("last_name", "Last name", "Rao"),
			CsvColumn.optional("company_name", "Company", "Acme Manufacturing").alias("Company"),
			CsvColumn.required("lead_email", "The contact's email address", "anita.rao@acme.example").alias("Email",
					"Work Email", "Email Address"),
			CsvColumn.optional("job_title", "Job title (designation)", "Head of QA").alias("Designation", "Title"),
			CsvColumn.optional("linkedin", "LinkedIn profile URL", "https://www.linkedin.com/in/anita-rao")
				.alias("LinkedIn URL", "LinkedIn Profile"),
			CsvColumn.optional("audience_action", "Opened, or Opened/Clicked", "Opened/Clicked")
				.alias("Engagement", "Action"),
			CsvColumn.optional("lead_clicked_source_url", "The pages the contact clicked through to, one per line",
					"https://tritusa.com.au/contact-us/").alias("Clicked URL", "Clicked URLs"),
			CsvColumn.optional("engagement_date", "Date of the engagement, e.g. 2026-09-17, 17/09/2026 or 17-Sep-2026", "2026-09-17")
				.alias("Date", "Engagement Date and Time"),
			CsvColumn.optional("phone", "Contact number", "+61 400 000 000").alias("Phone Number", "Contact Number"),
			CsvColumn.optional("location", "Country", "Australia").alias("Country"));

	private static final LeadImports.Columns CHECKED = new LeadImports.Columns("first_name", "company_name",
			"engagement_date", "lead_email");

	private final LeadImports imports;

	private final LeadService leadService;

	private final EmailCampaignRepository emailCampaignRepository;

	private final BusinessCalendar calendar;

	@Override
	public String type() {
		return TYPE;
	}

	@Override
	public String label() {
		return "Email campaign report";
	}

	@Override
	public String description() {
		return "Contacts who opened or clicked an email campaign, from the campaign report (Excel or CSV). Each row becomes an email campaign lead with its engagement and the pages clicked.";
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
		List<Choice> campaigns = new ArrayList<>();
		for (EmailCampaign c : emailCampaignRepository.findLinkable(null, PageRequest.of(0, CAMPAIGN_CHOICES))) {
			campaigns.add(new Choice(String.valueOf(c.getId()), c.getName() + " (" + c.getCampaignDate() + ")"));
		}
		return List.of(leadTypeOption(),
				new ImportOption(CAMPAIGN_NAME, "Campaign name", Kind.TEXT, false,
						"The campaign these contacts engaged with. Leave empty to use the linked campaign's name.", null,
						List.of()),
				new ImportOption(EMAIL_CAMPAIGN, "Linked email campaign", Kind.CHOICE, false,
						"Optional: a sent campaign in Email Campaigns, so its lead count includes these leads.", null,
						campaigns),
				new ImportOption(LEAD_DATE, "Date for rows without an engagement date", Kind.DATE, false,
						"Used only when a row's engagement date is empty.", null, List.of()),
				LeadImports.dateOrderOption(DateOrder.DETECT));
	}

	static ImportOption leadTypeOption() {
		return new ImportOption(LEAD_TYPE, "Lead type", Kind.CHOICE, true,
				"Only prospective leads count towards targets, the dashboard and reports.", LeadType.PROSPECTIVE.name(),
				List.of(new Choice(LeadType.PROSPECTIVE.name(), "Prospective lead"),
						new Choice(LeadType.PROMOTIONAL_ENQUIRY.name(), "Promotional enquiry"),
						new Choice(LeadType.JOB_ENQUIRY.name(), "Job enquiry")));
	}

	@Override
	public ImportSession<LeadImportRow> open(AuthenticatedUser actor) {
		return open(actor, ImportOptions.NONE);
	}

	@Override
	public ImportSession<LeadImportRow> open(AuthenticatedUser actor, ImportOptions options) {
		LeadType leadType = options.get(LEAD_TYPE) == null ? LeadType.PROSPECTIVE : LeadType.valueOf(options.get(LEAD_TYPE));
		Long campaignId = options.get(EMAIL_CAMPAIGN) == null ? null : Long.valueOf(options.get(EMAIL_CAMPAIGN));
		String campaignName = options.get(CAMPAIGN_NAME);
		if (campaignName == null && campaignId != null) {
			campaignName = emailCampaignRepository.findById(campaignId).map(EmailCampaign::getName).orElse(null);
		}
		if (campaignName == null) {
			throw ApiException.badRequest("IMPORT_OPTION_REQUIRED",
					"Enter the campaign name, or choose the linked email campaign");
		}
		String campaign = campaignName;
		LocalDate fallbackDate = options.get(LEAD_DATE) == null ? null : LocalDate.parse(options.get(LEAD_DATE));
		DateOrder dateOrder = LeadImports.dateOrder(options, DateOrder.DETECT);

		return new ImportSession<>() {

			@Override
			public LeadImportRow parse(RowReader row) {
				String name = LeadImports.fullName(LeadImports.text(row, "first_name", 100),
						LeadImports.text(row, "last_name", 100));
				String company = LeadImports.text(row, "company_name", 200);
				String email = LeadImports.email(row, "lead_email");
				String designation = LeadImports.text(row, "job_title", 200);
				String linkedin = LeadImports.url(row, "linkedin");
				String phone = LeadImports.text(row, "phone", 50);
				String country = LeadImports.text(row, "location", 100);
				Engagement engagement = engagement(row);
				ReportDates.Received received = received(row);
				if (name == null) {
					row.error("first_name", "First name or last name is required");
				}
				if (!row.valid()) {
					return null;
				}
				if (campaignId != null) {
					try {
						leadService.resolveLinks(LeadSourceType.EMAIL_CAMPAIGN, campaignId, null, null, received.date());
					}
					catch (ApiException ex) {
						row.error("engagement_date", ex.getMessage());
						return null;
					}
				}
				SourceFields fields = new SourceFields(campaign, null, null, null, engagement.pages(), null, null, null,
						null, null, null);
				LeadImportRow lead = new LeadImportRow(LeadOrigin.EMAIL_REPORT, null, leadType, LeadRecordType.INDIVIDUAL,
						name, designation, company, email, phone, linkedin, null, null, country, null, null, null, null,
						LeadSourceType.EMAIL_CAMPAIGN, fields, engagement.engagement(), received.date(), received.time(),
						LeadStatus.NEW, LeadFollowUpStatus.NOT_STARTED, campaignId, null, null, null, null, null, null);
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
				String value = LeadImports.text(row, "engagement_date", 100);
				if (value == null) {
					if (fallbackDate == null) {
						row.error("engagement_date", "Required: fill it in, or choose a date for rows without one");
						return null;
					}
					return new ReportDates.Received(fallbackDate, null);
				}
				try {
					return ReportDates.parse(value, calendar.zone(), dateOrder);
				}
				catch (IllegalArgumentException ex) {
					row.error("engagement_date", ex.getMessage());
					return null;
				}
			}

		};
	}

	/** A row's engagement and clicked pages. */
	record Engagement(EmailEngagement engagement, String pages) {
	}

	/**
	 * The engagement is whichever of "Audience Action" and "Lead Clicked Source URL" reads as one (the report may have
	 * their headers swapped); the other holds the clicked pages.
	 */
	static Engagement engagement(RowReader row) {
		String action = LeadImports.text(row, "audience_action", 2000);
		String clicked = LeadImports.text(row, "lead_clicked_source_url", Integer.MAX_VALUE);
		EmailEngagement fromAction = engagementOf(action);
		EmailEngagement fromClicked = engagementOf(clicked);
		if (fromAction == null && fromClicked != null) {
			return new Engagement(fromClicked, LeadImports.joinUrls(action, row, "audience_action", 2000));
		}
		if (fromAction == null && action != null && !action.matches("(?is).*https?://.*")) {
			row.error("audience_action", "Must be Opened, Clicked or Opened/Clicked");
			return new Engagement(null, null);
		}
		// With no engagement in either column, links in "Audience Action" are still the clicked pages.
		String pages = LeadImports.joinUrls(fromAction == null && action != null ? action : clicked, row,
				fromAction == null && action != null ? "audience_action" : "lead_clicked_source_url", 2000);
		// A contact with clicked pages but no recorded action clicked through.
		return new Engagement(fromAction != null ? fromAction : pages != null ? EmailEngagement.CLICKED : null, pages);
	}

	/** "Opened" → OPENED; "Clicked", "Opened/Clicked" or "Opened & Clicked" → CLICKED; anything else → null. */
	static EmailEngagement engagementOf(String value) {
		if (value == null) {
			return null;
		}
		String v = value.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
		if (v.equals("opened") || v.equals("open")) {
			return EmailEngagement.OPENED;
		}
		if (v.matches("(opened(/|&|and|,|\\+))?click(ed)?")) {
			return EmailEngagement.CLICKED;
		}
		return null;
	}

}
