package com.teamops.marketing.lead.entity;

import static com.teamops.marketing.lead.entity.LeadSourceField.CAMPAIGN_NAME;
import static com.teamops.marketing.lead.entity.LeadSourceField.CONTENT_DOWNLOADED;
import static com.teamops.marketing.lead.entity.LeadSourceField.EVENT_NAME;
import static com.teamops.marketing.lead.entity.LeadSourceField.FORM_NAME;
import static com.teamops.marketing.lead.entity.LeadSourceField.LANDING_PAGE;
import static com.teamops.marketing.lead.entity.LeadSourceField.PAGES_VISITED;
import static com.teamops.marketing.lead.entity.LeadSourceField.POST_URL;
import static com.teamops.marketing.lead.entity.LeadSourceField.REFERRED_BY;
import static com.teamops.marketing.lead.entity.LeadSourceField.SOURCE_DETAILS;
import static com.teamops.marketing.lead.entity.LeadSourceField.TRAFFIC_SOURCE;
import static com.teamops.marketing.lead.entity.LeadSourceField.WEBINAR_NAME;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

import com.teamops.marketing.common.LeadSource;

/**
 * Where exactly a lead came from (docs/leads-feature). Each type counts towards one channel ({@link LeadSource}),
 * which drives the per-source targets, the dashboard and the reports, and asks for its own extra fields. The channel is
 * fixed by the type and never stored. PAID_CAMPAIGN and BLOG are kept for leads recorded before the detailed sources.
 * Beyond the diagrams, an email campaign lead can keep the pages its contact clicked through to, and a tracked visitor
 * its traffic source (the email and RB2B reports carry both).
 */
public enum LeadSourceType {

	EMAIL_CAMPAIGN(LeadSource.EMAIL, CAMPAIGN_NAME, PAGES_VISITED),
	LINKEDIN_CAMPAIGN(LeadSource.LINKEDIN, CAMPAIGN_NAME),
	BOOTH_VISITOR(LeadSource.OTHER, EVENT_NAME),
	EVENT_REGISTRATION(LeadSource.OTHER, EVENT_NAME),
	WEBINAR_REGISTRATION(LeadSource.OTHER, WEBINAR_NAME),
	WEBINAR_ATTENDEE(LeadSource.OTHER, WEBINAR_NAME),
	WEBSITE_CONTENT_DOWNLOAD(LeadSource.WEBSITE, CONTENT_DOWNLOADED, PAGES_VISITED),
	WEBSITE_FORM_SUBMISSION(LeadSource.WEBSITE, FORM_NAME, PAGES_VISITED),
	TRACKING_TOOL(LeadSource.WEBSITE, LANDING_PAGE, PAGES_VISITED, TRAFFIC_SOURCE),
	WEBSITE_VISITOR(LeadSource.WEBSITE, LANDING_PAGE, PAGES_VISITED, TRAFFIC_SOURCE),
	GOOGLE_ORGANIC_SEARCH(LeadSource.ORGANIC, LANDING_PAGE, PAGES_VISITED),
	DIRECT(LeadSource.WEBSITE, LANDING_PAGE, PAGES_VISITED),
	LINKEDIN_LIKE(LeadSource.LINKEDIN, POST_URL),
	LINKEDIN_COMMENT(LeadSource.LINKEDIN, POST_URL),
	LINKEDIN_SHARE(LeadSource.LINKEDIN, POST_URL),
	LINKEDIN_LEAD_FORM_SUBMISSION(LeadSource.LINKEDIN, CAMPAIGN_NAME, FORM_NAME),
	LINKEDIN_VISITOR(LeadSource.LINKEDIN, SOURCE_DETAILS),
	LINKEDIN_PAGE_FOLLOW(LeadSource.LINKEDIN, SOURCE_DETAILS),
	DIRECT_EMAIL(LeadSource.EMAIL, SOURCE_DETAILS),
	DIRECT_LINKEDIN_MESSAGE(LeadSource.LINKEDIN, SOURCE_DETAILS),
	FACEBOOK(LeadSource.OTHER, POST_URL, SOURCE_DETAILS),
	REFERRAL(LeadSource.REFERRAL, REFERRED_BY),
	OTHER(LeadSource.OTHER, SOURCE_DETAILS),
	PAID_CAMPAIGN(LeadSource.PAID_CAMPAIGN, CAMPAIGN_NAME),
	BLOG(LeadSource.BLOG, CONTENT_DOWNLOADED, PAGES_VISITED);

	private final LeadSource channel;

	private final Set<LeadSourceField> fields;

	LeadSourceType(LeadSource channel, LeadSourceField... fields) {
		this.channel = channel;
		this.fields = fields.length == 0 ? EnumSet.noneOf(LeadSourceField.class) : EnumSet.copyOf(Arrays.asList(fields));
	}

	/** The channel the lead counts towards. */
	public LeadSource channel() {
		return channel;
	}

	/** The extra fields this source asks for; the others are cleared when a lead is saved. */
	public Set<LeadSourceField> fields() {
		return Set.copyOf(fields);
	}

	public boolean asks(LeadSourceField field) {
		return fields.contains(field);
	}

	/**
	 * The detailed source an old coarse source became (V44): ORGANIC → Google organic search, EMAIL → email campaign,
	 * LINKEDIN → LinkedIn campaign, WEBSITE → website form submission; the others keep their name.
	 */
	public static LeadSourceType fromLegacy(LeadSource source) {
		return switch (source) {
			case ORGANIC -> GOOGLE_ORGANIC_SEARCH;
			case EMAIL -> EMAIL_CAMPAIGN;
			case LINKEDIN -> LINKEDIN_CAMPAIGN;
			case WEBSITE -> WEBSITE_FORM_SUBMISSION;
			case PAID_CAMPAIGN -> PAID_CAMPAIGN;
			case BLOG -> BLOG;
			case REFERRAL -> REFERRAL;
			case OTHER -> OTHER;
		};
	}

	/** Every type that counts towards {@code channel}. */
	public static Set<LeadSourceType> of(LeadSource channel) {
		EnumSet<LeadSourceType> types = EnumSet.noneOf(LeadSourceType.class);
		for (LeadSourceType type : values()) {
			if (type.channel == channel) {
				types.add(type);
			}
		}
		return types;
	}

	/** Every type that counts towards one of {@code channels}. */
	public static Set<LeadSourceType> of(Set<LeadSource> channels) {
		EnumSet<LeadSourceType> types = EnumSet.noneOf(LeadSourceType.class);
		channels.forEach(channel -> types.addAll(of(channel)));
		return types;
	}

}
