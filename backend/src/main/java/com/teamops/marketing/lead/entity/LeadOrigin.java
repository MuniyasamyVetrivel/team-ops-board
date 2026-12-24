package com.teamops.marketing.lead.entity;

/**
 * Where a lead record came from; {@code external_id} is unique per provider. EMAIL_REPORT and RB2B are the bulk
 * uploads of an email campaign report and of RB2B visitor exports.
 */
public enum LeadOrigin {

	MANUAL, CSV, WEBSITE, CRM, EMAIL_REPORT, RB2B;

	/** A bulk upload (CSV, email campaign report or RB2B), which may backfill any past month and be deleted there. */
	public boolean uploaded() {
		return this == CSV || this == EMAIL_REPORT || this == RB2B;
	}

}
