package com.teamops.marketing.lead.controller;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.web.ClientInfo;
import com.teamops.common.web.PageRequests;
import com.teamops.common.web.PageResponse;
import com.teamops.marketing.common.LeadSource;
import com.teamops.marketing.common.MarketingPeriod;
import com.teamops.marketing.lead.dto.LeadDtos.AnnualLeads;
import com.teamops.marketing.lead.dto.LeadDtos.BulkDelete;
import com.teamops.marketing.lead.dto.LeadDtos.BulkDeleteResult;
import com.teamops.marketing.lead.dto.LeadDtos.ChangeStatus;
import com.teamops.marketing.lead.dto.LeadDtos.LeadIds;
import com.teamops.marketing.lead.dto.LeadDtos.LeadItem;
import com.teamops.marketing.lead.dto.LeadDtos.LeadSummary;
import com.teamops.marketing.lead.dto.LeadDtos.LeadTrend;
import com.teamops.marketing.lead.dto.LeadDtos.LinkOption;
import com.teamops.marketing.lead.dto.LeadDtos.RepeatVisitor;
import com.teamops.marketing.lead.dto.LeadDtos.SaveLead;
import com.teamops.marketing.lead.entity.EmailEngagement;
import com.teamops.marketing.lead.entity.LeadFollowUpStatus;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.LeadStatus;
import com.teamops.marketing.lead.entity.LeadType;
import com.teamops.marketing.lead.repository.LeadQuery.LinkKind;
import com.teamops.marketing.lead.service.LeadService;
import com.teamops.marketing.lead.service.LeadService.LeadFilter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Marketing leads: LEAD_VIEW reads (list, detail, summary, trend, link options, export), LEAD_EDIT changes. The list
 * and the export take an optional month/year and date range (by lead date) and filter by lead type, record type,
 * channel, source, status, follow-up and email engagement; the summary and trend (prospective leads only) default to
 * the current business month.
 */
@RestController
@RequestMapping("/api/marketing/leads")
@RequiredArgsConstructor
public class LeadController {

	static final Map<String, List<String>> SORTS = Map.of("date", List.of("leadDate", "receivedTime", "id"), "name",
			List.of("name", "id"), "company", List.of("company", "id"), "status", List.of("status", "leadDate"), "source",
			List.of("sourceType", "leadDate"), "followUp", List.of("followUpStatus", "leadDate"), "lastContacted",
			List.of("lastContactedAt", "id"), "code", List.of("code"), "updated", List.of("updatedAt"));

	private static final MediaType TEXT_CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

	private final LeadService leadService;

	@GetMapping
	@PreAuthorize("hasAuthority('LEAD_VIEW')")
	public PageResponse<LeadItem> search(@RequestParam(required = false) String search,
			@RequestParam(required = false) Set<LeadType> leadType,
			@RequestParam(required = false) Set<LeadRecordType> recordType,
			@RequestParam(required = false) Set<LeadSource> source,
			@RequestParam(required = false) Set<LeadSourceType> sourceType,
			@RequestParam(required = false) Set<LeadStatus> status,
			@RequestParam(required = false) Set<LeadFollowUpStatus> followUp,
			@RequestParam(required = false) Set<EmailEngagement> engagement,
			@RequestParam(required = false) Long ownerId, @RequestParam(required = false) Integer month,
			@RequestParam(required = false) Integer year,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long emailCampaignId, @RequestParam(required = false) Long paidCampaignId,
			@RequestParam(required = false) Long contentItemId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
			@RequestParam(required = false) String sort) {
		LeadFilter filter = filter(search, leadType, recordType, source, sourceType, status, followUp, engagement, ownerId,
				optionalPeriod(month, year), from, to, emailCampaignId, paidCampaignId, contentItemId);
		return leadService.search(filter, PageRequests.of(page, size, sort, SORTS, "date,desc"));
	}

	/**
	 * The month's leads by source (with their targets for TARGET_VIEW holders) against {@code compareMonth} /
	 * {@code compareYear} (the previous month when omitted), by status, and the top campaigns and content.
	 */
	@GetMapping("/summary")
	@PreAuthorize("hasAuthority('LEAD_VIEW')")
	public LeadSummary summary(@RequestParam(required = false) Integer month, @RequestParam(required = false) Integer year,
			@RequestParam(required = false) Integer compareMonth, @RequestParam(required = false) Integer compareYear,
			@RequestParam(required = false) Long ownerId, @AuthenticationPrincipal AuthenticatedUser viewer) {
		MarketingPeriod period = leadService.period(month, year);
		MarketingPeriod comparison = compareMonth == null && compareYear == null ? period.previous()
				: new MarketingPeriod(compareMonth == null ? period.month() : compareMonth,
						compareYear == null ? period.year() : compareYear);
		return leadService.summary(period, comparison, ownerId, viewer);
	}

	/** A whole year at once (this year by default): its twelve months, totals, statuses and top campaigns. */
	@GetMapping("/annual")
	@PreAuthorize("hasAuthority('LEAD_VIEW')")
	public AnnualLeads annual(@RequestParam(required = false) Integer year,
			@RequestParam(required = false) Long ownerId) {
		return leadService.annual(year, ownerId);
	}

	/** People and companies that came more than once (all dates), with how often, which ways and every visit. */
	@GetMapping("/repeat-visitors")
	@PreAuthorize("hasAuthority('LEAD_VIEW')")
	public PageResponse<RepeatVisitor> repeatVisitors(@RequestParam(required = false) String search,
			@RequestParam(required = false) Long ownerId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size) {
		return leadService.repeatVisitors(search, ownerId, page, size);
	}

	/** Leads per month and source for {@code months} months (default 12, at most 36) ending with month/year. */
	@GetMapping("/trend")
	@PreAuthorize("hasAuthority('LEAD_VIEW')")
	public LeadTrend trend(@RequestParam(required = false) Integer month, @RequestParam(required = false) Integer year,
			@RequestParam(required = false) Integer months, @RequestParam(required = false) Long ownerId,
			@RequestParam(required = false) LeadSource source) {
		return leadService.trend(leadService.period(month, year), months, ownerId, source);
	}

	/** Campaigns or content a lead can name: sent email campaigns, started paid campaigns, published content. */
	@GetMapping("/link-options")
	@PreAuthorize("hasAuthority('LEAD_VIEW')")
	public List<LinkOption> linkOptions(@RequestParam LinkKind kind, @RequestParam(required = false) String search) {
		return leadService.linkOptions(kind, search);
	}

	@GetMapping("/export")
	@PreAuthorize("hasAuthority('LEAD_VIEW')")
	public ResponseEntity<byte[]> export(@RequestParam(required = false) String search,
			@RequestParam(required = false) Set<LeadType> leadType,
			@RequestParam(required = false) Set<LeadRecordType> recordType,
			@RequestParam(required = false) Set<LeadSource> source,
			@RequestParam(required = false) Set<LeadSourceType> sourceType,
			@RequestParam(required = false) Set<LeadStatus> status,
			@RequestParam(required = false) Set<LeadFollowUpStatus> followUp,
			@RequestParam(required = false) Set<EmailEngagement> engagement,
			@RequestParam(required = false) Long ownerId, @RequestParam(required = false) Integer month,
			@RequestParam(required = false) Integer year,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long emailCampaignId, @RequestParam(required = false) Long paidCampaignId,
			@RequestParam(required = false) Long contentItemId) {
		MarketingPeriod period = optionalPeriod(month, year);
		LeadFilter filter = filter(search, leadType, recordType, source, sourceType, status, followUp, engagement, ownerId,
				period, from, to, emailCampaignId, paidCampaignId, contentItemId);
		return ResponseEntity.ok()
			.contentType(TEXT_CSV)
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(exportName(filter)).build().toString())
			.header("X-Content-Type-Options", "nosniff")
			.body(leadService.export(filter));
	}

	private static LeadFilter filter(String search, Set<LeadType> leadTypes, Set<LeadRecordType> recordTypes,
			Set<LeadSource> sources, Set<LeadSourceType> sourceTypes, Set<LeadStatus> statuses,
			Set<LeadFollowUpStatus> followUps, Set<EmailEngagement> engagements, Long ownerId, MarketingPeriod period,
			LocalDate from, LocalDate to, Long emailCampaignId, Long paidCampaignId, Long contentItemId) {
		if (from != null && to != null && from.isAfter(to)) {
			throw ApiException.badRequest("INVALID_DATE_RANGE", "The start date is after the end date");
		}
		return new LeadFilter(search, leadTypes, recordTypes, sources, sourceTypes, statuses, followUps, engagements,
				ownerId, period, from, to, emailCampaignId, paidCampaignId, contentItemId);
	}

	/**
	 * e.g. {@code leads-job-enquiry-2026-09-01-to-2026-09-30.csv}: the one lead type downloaded, if only one, then the
	 * month or the date range.
	 */
	static String exportName(LeadFilter filter) {
		StringBuilder name = new StringBuilder("leads");
		if (filter.leadTypes() != null && filter.leadTypes().size() == 1) {
			name.append('-').append(filter.leadTypes().iterator().next().name().toLowerCase(Locale.ROOT).replace('_', '-'));
		}
		MarketingPeriod period = filter.period();
		if (period != null) {
			name.append("-%d-%02d".formatted(period.year(), period.month()));
		}
		if (filter.from() != null) {
			name.append("-from-").append(filter.from());
		}
		if (filter.to() != null) {
			name.append("-to-").append(filter.to());
		}
		return name.append(".csv").toString();
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('LEAD_VIEW')")
	public LeadItem get(@PathVariable Long id) {
		return leadService.get(id);
	}

	@PostMapping
	@PreAuthorize("hasAuthority('LEAD_EDIT')")
	public ResponseEntity<LeadItem> create(@Valid @RequestBody SaveLead request,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return ResponseEntity.status(HttpStatus.CREATED).body(leadService.create(request, actor, ClientInfo.from(http)));
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasAuthority('LEAD_EDIT')")
	public LeadItem update(@PathVariable Long id, @Valid @RequestBody SaveLead request,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return leadService.update(id, request, actor, ClientInfo.from(http));
	}

	@PutMapping("/{id}/status")
	@PreAuthorize("hasAuthority('LEAD_EDIT')")
	public LeadItem changeStatus(@PathVariable Long id, @Valid @RequestBody ChangeStatus request,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return leadService.changeStatus(id, request, actor, ClientInfo.from(http));
	}

	/** The ids of the leads matching the list's filters (newest first, up to 1,000), for selecting them all. */
	@GetMapping("/ids")
	@PreAuthorize("hasAuthority('LEAD_EDIT')")
	public LeadIds ids(@RequestParam(required = false) String search,
			@RequestParam(required = false) Set<LeadType> leadType,
			@RequestParam(required = false) Set<LeadRecordType> recordType,
			@RequestParam(required = false) Set<LeadSource> source,
			@RequestParam(required = false) Set<LeadSourceType> sourceType,
			@RequestParam(required = false) Set<LeadStatus> status,
			@RequestParam(required = false) Set<LeadFollowUpStatus> followUp,
			@RequestParam(required = false) Set<EmailEngagement> engagement,
			@RequestParam(required = false) Long ownerId, @RequestParam(required = false) Integer month,
			@RequestParam(required = false) Integer year,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long emailCampaignId, @RequestParam(required = false) Long paidCampaignId,
			@RequestParam(required = false) Long contentItemId) {
		return leadService.ids(filter(search, leadType, recordType, source, sourceType, status, followUp, engagement,
				ownerId, optionalPeriod(month, year), from, to, emailCampaignId, paidCampaignId, contentItemId));
	}

	/**
	 * Deletes many leads at once (to the recycle bin); ids that are no longer leads are listed in {@code skipped}.
	 */
	@PostMapping("/bulk-delete")
	@PreAuthorize("hasAuthority('LEAD_EDIT')")
	public BulkDeleteResult deleteAll(@Valid @RequestBody BulkDelete request,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return leadService.deleteAll(request.ids(), actor, ClientInfo.from(http));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('LEAD_EDIT')")
	public ResponseEntity<Void> delete(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser actor,
			HttpServletRequest http) {
		leadService.delete(id, actor, ClientInfo.from(http));
		return ResponseEntity.noContent().build();
	}

	/** Month filter only when given (a year alone is not a month). */
	private MarketingPeriod optionalPeriod(Integer month, Integer year) {
		return month == null ? null : leadService.period(month, year);
	}

}
