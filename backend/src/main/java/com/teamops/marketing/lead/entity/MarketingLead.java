package com.teamops.marketing.lead.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import com.teamops.common.persistence.SoftDeletableEntity;
import com.teamops.department.entity.Department;
import com.teamops.marketing.common.LeadSource;
import com.teamops.marketing.common.MarketingPeriod;
import com.teamops.marketing.content.entity.ContentItem;
import com.teamops.marketing.email.entity.EmailCampaign;
import com.teamops.marketing.paid.entity.PaidCampaign;
import com.teamops.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

/**
 * A marketing lead (brief section 43, docs/leads-feature): a person or a company-only record. A prospective lead counts
 * in the month of its lead date towards the Website Leads target and its channel's target (unless it is spam;
 * {@link #counted()}), and may name the email campaign, paid campaign or content item that brought it in.
 */
@Getter
@Setter
@Entity
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
@Table(name = "marketing_leads")
public class MarketingLead extends SoftDeletableEntity {

	@Column(name = "code", nullable = false, length = 20, updatable = false)
	private String code;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "lead_type", nullable = false, length = 32)
	private LeadType leadType = LeadType.PROSPECTIVE;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "record_type", nullable = false, length = 16)
	private LeadRecordType recordType = LeadRecordType.INDIVIDUAL;

	/** The contact's full name; empty for a company-only lead. */
	@Column(name = "name", length = 200)
	private String name;

	@Column(name = "designation", length = 200)
	private String designation;

	@Column(name = "company", length = 200)
	private String company;

	@Column(name = "email", length = 255)
	private String email;

	@Column(name = "phone", length = 50)
	private String phone;

	@Column(name = "linkedin_url", length = 500)
	private String linkedinUrl;

	@Column(name = "company_website", length = 500)
	private String companyWebsite;

	@Column(name = "company_linkedin_url", length = 500)
	private String companyLinkedinUrl;

	@Column(name = "country", length = 100)
	private String country;

	/** Where the contact or visitor is, e.g. "Chennai, TN" (free text, as reports give it). */
	@Column(name = "location", length = 200)
	private String location;

	@Column(name = "industry", length = 200)
	private String industry;

	/** Employees count, as reports give it ("51-200", "5001"). */
	@Column(name = "company_size", length = 50)
	private String companySize;

	@Column(name = "company_location", length = 200)
	private String companyLocation;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "source_type", nullable = false, length = 32)
	private LeadSourceType sourceType;

	@Column(name = "campaign_name", length = 200)
	private String campaignName;

	@Column(name = "event_name", length = 200)
	private String eventName;

	@Column(name = "webinar_name", length = 200)
	private String webinarName;

	@Column(name = "content_downloaded", length = 500)
	private String contentDownloaded;

	@Column(name = "pages_visited", length = 2000)
	private String pagesVisited;

	@Column(name = "form_name", length = 200)
	private String formName;

	@Column(name = "landing_page", length = 500)
	private String landingPage;

	@Column(name = "post_url", length = 500)
	private String postUrl;

	@Column(name = "source_details", length = 2000)
	private String sourceDetails;

	@Column(name = "referred_by", length = 200)
	private String referredBy;

	@Column(name = "traffic_source", length = 100)
	private String trafficSource;

	/** Email campaign leads only. */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "email_engagement", length = 16)
	private EmailEngagement emailEngagement;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "email_campaign_id")
	private EmailCampaign emailCampaign;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "paid_campaign_id")
	private PaidCampaign paidCampaign;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "content_item_id")
	private ContentItem contentItem;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "department_id")
	private Department department;

	/** The business day the lead came in; it counts towards that month. */
	@Column(name = "lead_date", nullable = false)
	private LocalDate leadDate;

	/** The time of day it came in (business time zone), when known. */
	@Column(name = "received_time")
	private LocalTime receivedTime;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "status", nullable = false, length = 32)
	private LeadStatus status = LeadStatus.NEW;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "follow_up_status", nullable = false, length = 32)
	private LeadFollowUpStatus followUpStatus = LeadFollowUpStatus.NOT_STARTED;

	@Column(name = "last_contacted_at")
	private Instant lastContactedAt;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "owner_id")
	private User owner;

	/** M-Team (marketing) notes. */
	@Column(name = "notes", length = 2000)
	private String notes;

	/** S-Team (sales) update. */
	@Column(name = "sales_update", length = 2000)
	private String salesUpdate;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "provider", nullable = false, length = 32, updatable = false)
	private LeadOrigin provider = LeadOrigin.MANUAL;

	@Column(name = "external_id", length = 100, updatable = false)
	private String externalId;

	/** The creator as a user; the column is written through the audit stamp ({@link #setCreatedBy}). */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "created_by", insertable = false, updatable = false)
	private User createdBy;

	@Version
	@Column(name = "version", nullable = false)
	private Integer version;

	public LeadSource channel() {
		return sourceType.channel();
	}

	/** Whether the lead counts towards targets and lead figures: a prospective lead that is not spam. */
	public boolean counted() {
		return leadType.counted() && status.counted();
	}

	/** The contact's name, or the company for a company-only lead. */
	public String displayName() {
		return name != null ? name : company;
	}

	public MarketingPeriod period() {
		return MarketingPeriod.of(leadDate);
	}

	public void setCreatedBy(User createdBy) {
		this.createdBy = createdBy;
		assignCreatedBy(createdBy == null ? null : createdBy.getId());
	}

}
