package com.teamops.marketing.lead.entity;

/**
 * A lead's stage (brief section 43, docs/leads-feature). Every status but SPAM counts towards the lead targets of its
 * month; a spam record is kept for the history but is not a lead.
 */
public enum LeadStatus {

	NEW, CONTACTED, QUALIFIED, CONVERTED, LOST, DISQUALIFIED, SPAM;

	public boolean counted() {
		return this != SPAM;
	}

}
