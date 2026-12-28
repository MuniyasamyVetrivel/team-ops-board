package com.teamops.marketing.lead.entity;

/**
 * Where a lead record came from; {@code external_id} is unique per provider. EMAIL_REPORT and RB2B are the bulk
 * uploads of an email campaign report and of RB2B visitor exports.
 */
public enum LeadOrigin {

	MANUAL, CSV, WEBSITE, CRM, EMAIL_REPORT, RB2B

}
