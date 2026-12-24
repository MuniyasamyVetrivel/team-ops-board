package com.teamops.marketing.lead.entity;

/**
 * An extra field a lead source asks for (docs/leads-feature, "Lead Source Information"). TRAFFIC_SOURCE is where a
 * tracked visitor came from (Google, LinkedIn, Bing, ...), as a visitor tracking tool such as RB2B reports it.
 */
public enum LeadSourceField {

	CAMPAIGN_NAME, EVENT_NAME, WEBINAR_NAME, CONTENT_DOWNLOADED, PAGES_VISITED, FORM_NAME, LANDING_PAGE, POST_URL,
	SOURCE_DETAILS, REFERRED_BY, TRAFFIC_SOURCE

}
