package com.teamops.marketing.lead.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.teamops.marketing.common.LeadSource;

/** docs/leads-feature: each detailed source asks for its own fields and counts towards one channel. */
class LeadSourceTypeTest {

	@Test
	void eachSourceAsksForTheFieldsInTheDiagram() {
		assertThat(LeadSourceType.EMAIL_CAMPAIGN.fields()).containsExactly(LeadSourceField.CAMPAIGN_NAME);
		assertThat(LeadSourceType.BOOTH_VISITOR.fields()).containsExactly(LeadSourceField.EVENT_NAME);
		assertThat(LeadSourceType.WEBINAR_ATTENDEE.fields()).containsExactly(LeadSourceField.WEBINAR_NAME);
		assertThat(LeadSourceType.WEBSITE_CONTENT_DOWNLOAD.fields())
			.containsExactlyInAnyOrder(LeadSourceField.CONTENT_DOWNLOADED, LeadSourceField.PAGES_VISITED);
		assertThat(LeadSourceType.WEBSITE_FORM_SUBMISSION.fields())
			.containsExactlyInAnyOrder(LeadSourceField.FORM_NAME, LeadSourceField.PAGES_VISITED);
		assertThat(LeadSourceType.GOOGLE_ORGANIC_SEARCH.fields())
			.containsExactlyInAnyOrder(LeadSourceField.LANDING_PAGE, LeadSourceField.PAGES_VISITED);
		assertThat(LeadSourceType.LINKEDIN_SHARE.fields()).containsExactly(LeadSourceField.POST_URL);
		assertThat(LeadSourceType.LINKEDIN_LEAD_FORM_SUBMISSION.fields())
			.containsExactlyInAnyOrder(LeadSourceField.CAMPAIGN_NAME, LeadSourceField.FORM_NAME);
		assertThat(LeadSourceType.DIRECT_LINKEDIN_MESSAGE.fields()).containsExactly(LeadSourceField.SOURCE_DETAILS);
		assertThat(LeadSourceType.FACEBOOK.fields())
			.containsExactlyInAnyOrder(LeadSourceField.POST_URL, LeadSourceField.SOURCE_DETAILS);
		assertThat(LeadSourceType.REFERRAL.fields()).containsExactly(LeadSourceField.REFERRED_BY);
	}

	@Test
	void sourcesRollUpIntoTheirChannels() {
		assertThat(LeadSourceType.of(LeadSource.EMAIL))
			.containsExactlyInAnyOrder(LeadSourceType.EMAIL_CAMPAIGN, LeadSourceType.DIRECT_EMAIL);
		assertThat(LeadSourceType.of(LeadSource.ORGANIC)).containsExactly(LeadSourceType.GOOGLE_ORGANIC_SEARCH);
		assertThat(LeadSourceType.of(LeadSource.LINKEDIN)).hasSize(8).allMatch(t -> t.name().contains("LINKEDIN"));
		assertThat(LeadSourceType.of(LeadSource.WEBSITE)).containsExactlyInAnyOrder(
				LeadSourceType.WEBSITE_CONTENT_DOWNLOAD, LeadSourceType.WEBSITE_FORM_SUBMISSION,
				LeadSourceType.TRACKING_TOOL, LeadSourceType.WEBSITE_VISITOR, LeadSourceType.DIRECT);
		assertThat(LeadSourceType.of(LeadSource.OTHER)).contains(LeadSourceType.BOOTH_VISITOR,
				LeadSourceType.WEBINAR_REGISTRATION, LeadSourceType.FACEBOOK, LeadSourceType.OTHER);
		assertThat(LeadSourceType.of(Set.of(LeadSource.REFERRAL, LeadSource.BLOG)))
			.containsExactlyInAnyOrder(LeadSourceType.REFERRAL, LeadSourceType.BLOG);
	}

	@Test
	void everyChannelKeepsAtLeastOneSourceAndOldSourcesKeepTheirChannel() {
		for (LeadSource channel : LeadSource.values()) {
			assertThat(LeadSourceType.of(channel)).as(channel.name()).isNotEmpty();
			assertThat(LeadSourceType.fromLegacy(channel).channel()).as(channel.name()).isEqualTo(channel);
		}
	}

	@Test
	void spamIsTheOnlyStatusThatIsNotCounted() {
		for (LeadStatus status : LeadStatus.values()) {
			assertThat(status.counted()).as(status.name()).isEqualTo(status != LeadStatus.SPAM);
		}
	}

}
