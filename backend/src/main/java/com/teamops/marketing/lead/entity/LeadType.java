package com.teamops.marketing.lead.entity;

/**
 * What a lead is about, chosen at the top of the lead form. Only a prospective lead is a sales lead: promotional and
 * job enquiries are kept, listed and downloaded, but count towards no target, dashboard figure or report.
 */
public enum LeadType {

	PROSPECTIVE, PROMOTIONAL_ENQUIRY, JOB_ENQUIRY;

	public boolean counted() {
		return this == PROSPECTIVE;
	}

}
