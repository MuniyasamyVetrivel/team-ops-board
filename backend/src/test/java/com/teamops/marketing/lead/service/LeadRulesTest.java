package com.teamops.marketing.lead.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.repository.LeadQuery.LinkKind;

/** Brief sections 43–44 and docs/leads-feature: which campaign or content each lead source may name. */
class LeadRulesTest {

	@Test
	void eachSourceTakesItsOwnKindOfLink() {
		assertThat(LeadRules.linkFor(LeadSourceType.EMAIL_CAMPAIGN)).contains(LinkKind.EMAIL_CAMPAIGN);
		assertThat(LeadRules.linkFor(LeadSourceType.LINKEDIN_CAMPAIGN)).contains(LinkKind.PAID_CAMPAIGN);
		assertThat(LeadRules.linkFor(LeadSourceType.LINKEDIN_LEAD_FORM_SUBMISSION)).contains(LinkKind.PAID_CAMPAIGN);
		assertThat(LeadRules.linkFor(LeadSourceType.PAID_CAMPAIGN)).contains(LinkKind.PAID_CAMPAIGN);
		assertThat(LeadRules.linkFor(LeadSourceType.WEBSITE_CONTENT_DOWNLOAD)).contains(LinkKind.CONTENT);
		assertThat(LeadRules.linkFor(LeadSourceType.BLOG)).contains(LinkKind.CONTENT);
		Set<LeadSourceType> linked = Set.of(LeadSourceType.EMAIL_CAMPAIGN, LeadSourceType.LINKEDIN_CAMPAIGN,
				LeadSourceType.LINKEDIN_LEAD_FORM_SUBMISSION, LeadSourceType.PAID_CAMPAIGN,
				LeadSourceType.WEBSITE_CONTENT_DOWNLOAD, LeadSourceType.BLOG);
		for (LeadSourceType source : LeadSourceType.values()) {
			if (!linked.contains(source)) {
				assertThat(LeadRules.linkFor(source)).as(source.name()).isEmpty();
			}
		}
	}

	@Test
	void aSourceAcceptsOnlyItsKind() {
		assertThat(LeadRules.accepts(LeadSourceType.EMAIL_CAMPAIGN, LinkKind.EMAIL_CAMPAIGN)).isTrue();
		assertThat(LeadRules.accepts(LeadSourceType.EMAIL_CAMPAIGN, LinkKind.PAID_CAMPAIGN)).isFalse();
		assertThat(LeadRules.accepts(LeadSourceType.DIRECT_EMAIL, LinkKind.EMAIL_CAMPAIGN)).isFalse();
		assertThat(LeadRules.accepts(LeadSourceType.LINKEDIN_CAMPAIGN, LinkKind.CONTENT)).isFalse();
		assertThat(LeadRules.accepts(LeadSourceType.BLOG, LinkKind.CONTENT)).isTrue();
		assertThat(LeadRules.accepts(LeadSourceType.GOOGLE_ORGANIC_SEARCH, LinkKind.CONTENT)).isFalse();
	}

	@Test
	void aLeadCannotComeInBeforeItsCampaignOrContent() {
		LocalDate sent = LocalDate.of(2026, 10, 6);
		assertThat(LeadRules.before(LocalDate.of(2026, 10, 5), sent)).isTrue();
		assertThat(LeadRules.before(sent, sent)).isFalse();
		assertThat(LeadRules.before(LocalDate.of(2026, 10, 9), sent)).isFalse();
		assertThat(LeadRules.before(LocalDate.of(2026, 10, 9), null)).isFalse();
	}

}
