package com.teamops.marketing.lead.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import com.teamops.department.dto.DepartmentSummary;
import com.teamops.marketing.common.LeadSource;
import com.teamops.marketing.dto.MarketingDtos.Period;
import com.teamops.marketing.lead.entity.EmailEngagement;
import com.teamops.marketing.lead.entity.LeadFollowUpStatus;
import com.teamops.marketing.lead.entity.LeadOrigin;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.LeadStatus;
import com.teamops.marketing.lead.entity.LeadType;
import com.teamops.marketing.lead.repository.LeadQuery.LinkKind;
import com.teamops.marketing.target.dto.TargetDtos.TargetItem;
import com.teamops.user.dto.UserSummary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Marketing lead API records. Counts, shares and target progress are computed per request. */
public final class LeadDtos {

	private LeadDtos() {
	}

	/** The campaign or content that brought the lead in; {@code date} is when it was sent, started or published. */
	public record LeadLink(LinkKind kind, Long id, String name, LocalDate date) {

	}

	/**
	 * A lead. {@code source} is the channel its {@code sourceType} counts towards; {@code displayName} is the contact's
	 * name, or the company for a company-only lead. {@code receivedTime} is in the business time zone. Only a prospective
	 * lead that is not spam counts towards targets ({@code counted}).
	 */
	public record LeadItem(Long id, String code, LeadType leadType, LeadRecordType recordType, String name,
			String displayName, String designation, String company, String email, String phone, String linkedinUrl,
			String companyWebsite, String companyLinkedinUrl, String country, String location, String industry,
			String companySize, String companyLocation, LeadSourceType sourceType, LeadSource source,
			SourceFields sourceFields, EmailEngagement emailEngagement, boolean counted, LeadLink link, DepartmentSummary department, LocalDate leadDate,
			LocalTime receivedTime, LeadStatus status, LeadFollowUpStatus followUpStatus, Instant lastContactedAt,
			UserSummary owner, String notes, String salesUpdate, LeadOrigin provider, String externalId,
			UserSummary createdBy, Integer version, Instant createdAt,
			Instant updatedAt) {

	}

	/** The leads to delete together: at most {@link #MAX} of them. */
	public record BulkDelete(@NotEmpty @Size(max = MAX) List<@NotNull Long> ids) {

		public static final int MAX = 1000;

	}

	/** What a bulk delete did: the leads moved to the recycle bin, and those it left with the reason. */
	public record BulkDeleteResult(List<Long> deletedIds, List<SkippedLead> skipped) {

	}

	public record SkippedLead(Long id, String code, String displayName, String reason) {

	}

	/** The ids of the leads matching a filter, newest first, for "select all"; {@code truncated} past the limit. */
	public record LeadIds(List<Long> ids, long total, boolean truncated) {

	}

	/**
	 * The extra details of a lead's source (docs/leads-feature). Each source asks for some of them
	 * ({@link LeadSourceType#fields()}); the others are cleared when the lead is saved.
	 */
	public record SourceFields(
			@Size(max = 200, message = "At most 200 characters") String campaignName,
			@Size(max = 200, message = "At most 200 characters") String eventName,
			@Size(max = 200, message = "At most 200 characters") String webinarName,
			@Size(max = 500, message = "At most 500 characters") String contentDownloaded,
			@Size(max = 2000, message = "At most 2000 characters") String pagesVisited,
			@Size(max = 200, message = "At most 200 characters") String formName,
			@Size(max = 500, message = "At most 500 characters") String landingPage,
			@Size(max = 500, message = "At most 500 characters") String postUrl,
			@Size(max = 2000, message = "At most 2000 characters") String sourceDetails,
			@Size(max = 200, message = "At most 200 characters") String referredBy,
			@Size(max = 100, message = "At most 100 characters") String trafficSource) {

		public static final SourceFields NONE = new SourceFields(null, null, null, null, null, null, null, null, null,
				null, null);

	}

	/**
	 * Create or (with {@code version}) update a lead. An individual needs a name, a company-only lead a company (whose
	 * personal fields are cleared). At most one of the three links, matching the source. Without a {@code leadType} a
	 * new lead is prospective and an edited one keeps its type; {@code emailEngagement} is kept for email campaign
	 * leads only.
	 */
	public record SaveLead(
			Integer version,
			LeadType leadType,
			@NotNull(message = "Record type is required") LeadRecordType recordType,
			@Size(max = 200, message = "At most 200 characters") String name,
			@Size(max = 200, message = "At most 200 characters") String designation,
			@Size(max = 200, message = "At most 200 characters") String company,
			@Email(message = "Enter a valid email address") @Size(max = 255, message = "At most 255 characters") String email,
			@Size(max = 50, message = "At most 50 characters") String phone,
			@Size(max = 500, message = "At most 500 characters") String linkedinUrl,
			@Size(max = 500, message = "At most 500 characters") String companyWebsite,
			@Size(max = 500, message = "At most 500 characters") String companyLinkedinUrl,
			@Size(max = 100, message = "At most 100 characters") String country,
			@Size(max = 200, message = "At most 200 characters") String location,
			@Size(max = 200, message = "At most 200 characters") String industry,
			@Size(max = 50, message = "At most 50 characters") String companySize,
			@Size(max = 200, message = "At most 200 characters") String companyLocation,
			@NotNull(message = "Source is required") LeadSourceType sourceType,
			@Valid SourceFields sourceFields,
			EmailEngagement emailEngagement,
			Long emailCampaignId,
			Long paidCampaignId,
			Long contentItemId,
			Long departmentId,
			@NotNull(message = "Date received is required") LocalDate leadDate,
			LocalTime receivedTime,
			LeadStatus status,
			LeadFollowUpStatus followUpStatus,
			Instant lastContactedAt,
			Long ownerId,
			@Size(max = 2000, message = "At most 2000 characters") String notes,
			@Size(max = 2000, message = "At most 2000 characters") String salesUpdate) {

	}

	public record ChangeStatus(@NotNull(message = "Version is required") Integer version,
			@NotNull(message = "Status is required") LeadStatus status) {

	}

	/** A campaign or content item a lead can be linked to. */
	public record LinkOption(LinkKind kind, Long id, String name, LocalDate date, String detail) {

	}

	/** One source in a month: its leads, the comparison month's, and its target when the viewer may see targets. */
	public record SourceCount(LeadSource source, long leads, long comparison, TargetItem target) {

	}

	public record StatusCount(LeadStatus status, long leads) {

	}

	public record LinkCount(LinkKind kind, Long id, String name, long leads) {

	}

	/**
	 * Brief section 44: the month's leads by source against their targets (the Website Leads target for the total),
	 * by status, and the campaigns and content that brought the most in. Targets are null unless the viewer has
	 * TARGET_VIEW ({@code targetsVisible}).
	 */
	public record LeadSummary(Period period, Period comparisonPeriod, long total, long comparisonTotal,
			BigDecimal convertedPct, boolean targetsVisible, TargetItem totalTarget, List<SourceCount> bySource,
			List<StatusCount> byStatus, List<LinkCount> topLinks) {

	}

	/**
	 * A whole year at once: every month from January to December, the year by source and status, what brought the most
	 * in, the year before and the total of every year. Counted leads only (prospective, not spam).
	 */
	public record AnnualLeads(int year, long total, long previousYearTotal, long allTimeTotal, BigDecimal convertedPct,
			Map<LeadSource, Long> bySource, List<StatusCount> byStatus, List<LinkCount> topLinks,
			List<MonthCounts> months) {

	}

	/** One month: all leads and leads per source (every source present, zeros included). */
	public record MonthCounts(Period period, long total, Map<LeadSource, Long> bySource) {

	}

	/**
	 * A person or company that came more than once. {@code ways} are how they came with the visits of each, most first;
	 * {@code visits} every visit, newest first.
	 */
	public record RepeatVisitor(LeadRecordType recordType, String displayName, String designation, String company,
			String email, String phone, String country, long visitCount, LocalDate firstDate, LocalDate lastDate,
			List<VisitWay> ways, List<Visit> visits) {

	}

	/** One way of coming: the source, and for email campaigns what the contact did. */
	public record VisitWay(LeadSourceType sourceType, EmailEngagement engagement, long visits) {

	}

	/** One visit; {@code leadId} opens its lead. */
	public record Visit(Long leadId, String code, LocalDate date, LocalTime time, LeadSourceType sourceType,
			EmailEngagement engagement, String campaignName, String pagesVisited) {

	}

	public record LeadTrend(List<MonthCounts> months) {

	}

}
