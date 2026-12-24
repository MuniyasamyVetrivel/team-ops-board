package com.teamops.marketing.lead.service;

import java.time.LocalDate;
import java.time.LocalTime;

import com.teamops.marketing.lead.dto.LeadDtos.SourceFields;
import com.teamops.marketing.lead.entity.EmailEngagement;
import com.teamops.marketing.lead.entity.LeadFollowUpStatus;
import com.teamops.marketing.lead.entity.LeadOrigin;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.LeadStatus;
import com.teamops.marketing.lead.entity.LeadType;

/** One validated lead from an import (lead CSV, email campaign report or RB2B export), ready to save. */
public record LeadImportRow(LeadOrigin origin, String externalId, LeadType leadType, LeadRecordType recordType,
		String name, String designation, String company, String email, String phone, String linkedinUrl,
		String companyWebsite, String companyLinkedinUrl, String country, String location, String industry,
		String companySize, String companyLocation, LeadSourceType source, SourceFields sourceFields,
		EmailEngagement engagement, LocalDate leadDate, LocalTime receivedTime, LeadStatus status,
		LeadFollowUpStatus followUpStatus, Long emailCampaignId, Long paidCampaignId, Long contentItemId, Long ownerId,
		Long departmentId, String notes, String salesUpdate) {

	/** Whether the lead will count towards targets: prospective and not spam. */
	public boolean counted() {
		return leadType.counted() && status.counted();
	}

}
