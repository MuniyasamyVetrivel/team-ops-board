package com.teamops.marketing.lead.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.teamops.common.csv.CsvRow;
import com.teamops.common.csv.RowReader;
import com.teamops.marketing.lead.entity.EmailEngagement;

class EmailCampaignLeadImporterTest {

	private final EmailCampaignLeadImporter importer = new EmailCampaignLeadImporter(null, null, null, null);

	@Test
	void engagementWords() {
		assertThat(EmailCampaignLeadImporter.engagementOf("Opened")).isEqualTo(EmailEngagement.OPENED);
		assertThat(EmailCampaignLeadImporter.engagementOf("Opened/Clicked")).isEqualTo(EmailEngagement.CLICKED);
		assertThat(EmailCampaignLeadImporter.engagementOf("opened & clicked")).isEqualTo(EmailEngagement.CLICKED);
		assertThat(EmailCampaignLeadImporter.engagementOf("Clicked")).isEqualTo(EmailEngagement.CLICKED);
		assertThat(EmailCampaignLeadImporter.engagementOf("https://tritusa.com.au/")).isNull();
		assertThat(EmailCampaignLeadImporter.engagementOf(null)).isNull();
	}

	@Test
	void theReportsSwappedHeadersAreReadByTheirContent() {
		// As in "Email Campaign SAP 5 Reports.xlsx": the engagement sits under "Lead Clicked Source URL" and the
		// clicked pages under "Audience Action".
		RowReader swapped = row("Opened/Clicked", "https://tritusa.com.au/\nhttps://tritusa.com.au/contact-us/");
		assertThat(EmailCampaignLeadImporter.engagement(swapped)).isEqualTo(new EmailCampaignLeadImporter.Engagement(
				EmailEngagement.CLICKED, "https://tritusa.com.au/\nhttps://tritusa.com.au/contact-us/"));
		assertThat(swapped.valid()).isTrue();

		RowReader opened = row("Opened", "NA");
		assertThat(EmailCampaignLeadImporter.engagement(opened))
			.isEqualTo(new EmailCampaignLeadImporter.Engagement(EmailEngagement.OPENED, null));

		RowReader asLabelled = row("https://tritusa.com.au/about-us/", "Opened/Clicked");
		assertThat(EmailCampaignLeadImporter.engagement(asLabelled)).isEqualTo(
				new EmailCampaignLeadImporter.Engagement(EmailEngagement.CLICKED, "https://tritusa.com.au/about-us/"));
	}

	@Test
	void anUnknownActionIsAnError() {
		RowReader row = row(null, "Bounced");
		EmailCampaignLeadImporter.engagement(row);
		assertThat(row.valid()).isFalse();
		assertThat(row.errors().get(0).column()).isEqualTo("audience_action");
	}

	@Test
	void theReportsHeadersMatchTheColumns() {
		assertThat(importer.columns()).extracting(c -> c.name())
			.contains("first_name", "last_name", "company_name", "lead_email", "job_title", "linkedin",
					"lead_clicked_source_url", "engagement_date", "audience_action", "phone", "location");
	}

	private RowReader row(String clickedColumn, String actionColumn) {
		Map<String, String> values = new HashMap<>();
		values.put("lead_clicked_source_url", clickedColumn);
		values.put("audience_action", actionColumn);
		values.values().removeIf(v -> v == null);
		return new RowReader(new CsvRow(2, values), importer.columns());
	}

}
