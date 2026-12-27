package com.teamops.marketing.lead.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.teamops.common.audit.AuditAction;
import com.teamops.common.audit.AuditChanges;
import com.teamops.common.audit.AuditService;
import com.teamops.common.config.BusinessCalendar;
import com.teamops.common.csv.CsvWriter;
import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.sequence.CodeGenerator;
import com.teamops.common.web.ClientInfo;
import com.teamops.common.web.PageResponse;
import com.teamops.department.dto.DepartmentSummary;
import com.teamops.department.entity.Department;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.marketing.common.LeadSource;
import com.teamops.marketing.common.MarketingMath;
import com.teamops.marketing.common.MarketingMonths;
import com.teamops.marketing.common.MarketingPeriod;
import com.teamops.marketing.content.entity.ContentItem;
import com.teamops.marketing.content.repository.ContentItemRepository;
import com.teamops.marketing.dto.MarketingDtos.Period;
import com.teamops.marketing.email.entity.EmailCampaign;
import com.teamops.marketing.email.entity.EmailCampaignStatus;
import com.teamops.marketing.email.repository.EmailCampaignRepository;
import com.teamops.marketing.lead.dto.LeadDtos.AnnualLeads;
import com.teamops.marketing.lead.dto.LeadDtos.BulkDelete;
import com.teamops.marketing.lead.dto.LeadDtos.BulkDeleteResult;
import com.teamops.marketing.lead.dto.LeadDtos.ChangeStatus;
import com.teamops.marketing.lead.dto.LeadDtos.LeadIds;
import com.teamops.marketing.lead.dto.LeadDtos.LeadItem;
import com.teamops.marketing.lead.dto.LeadDtos.LeadLink;
import com.teamops.marketing.lead.dto.LeadDtos.LeadSummary;
import com.teamops.marketing.lead.dto.LeadDtos.LeadTrend;
import com.teamops.marketing.lead.dto.LeadDtos.LinkCount;
import com.teamops.marketing.lead.dto.LeadDtos.LinkOption;
import com.teamops.marketing.lead.dto.LeadDtos.MonthCounts;
import com.teamops.marketing.lead.dto.LeadDtos.SaveLead;
import com.teamops.marketing.lead.dto.LeadDtos.SkippedLead;
import com.teamops.marketing.lead.dto.LeadDtos.SourceCount;
import com.teamops.marketing.lead.dto.LeadDtos.SourceFields;
import com.teamops.marketing.lead.dto.LeadDtos.StatusCount;
import com.teamops.marketing.lead.entity.EmailEngagement;
import com.teamops.marketing.lead.entity.LeadFollowUpStatus;
import com.teamops.marketing.lead.entity.LeadOrigin;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.LeadSourceField;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.LeadStatus;
import com.teamops.marketing.lead.entity.LeadType;
import com.teamops.marketing.lead.entity.MarketingLead;
import com.teamops.marketing.lead.repository.LeadQuery.LinkKind;
import com.teamops.marketing.lead.repository.LeadQuery;
import com.teamops.marketing.lead.repository.MarketingLeadRepository;
import com.teamops.marketing.paid.entity.AdPlatform;
import com.teamops.marketing.paid.entity.PaidCampaign;
import com.teamops.marketing.paid.entity.PaidCampaignStatus;
import com.teamops.marketing.paid.repository.PaidCampaignRepository;
import com.teamops.marketing.service.MarketingContextService;
import com.teamops.marketing.target.dto.TargetDtos.TargetItem;
import com.teamops.marketing.target.entity.ActualSource;
import com.teamops.marketing.target.entity.TargetType;
import com.teamops.marketing.target.repository.TargetTypeRepository;
import com.teamops.marketing.target.service.TargetService;
import com.teamops.recyclebin.service.RecycleBinService;
import com.teamops.user.dto.UserSummary;
import com.teamops.user.entity.User;
import com.teamops.user.entity.UserStatus;
import com.teamops.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Marketing leads (brief sections 43–44, docs/leads-feature): LEAD_VIEW reads, LEAD_EDIT changes. Leads are shared
 * across the Digital Marketing team. A lead is a person or a company-only record with a detailed source
 * ({@link LeadSourceType}) whose channel it counts towards, in the month of its lead date, towards the Website Leads
 * target and the channel's target. Only prospective leads count, and spam counts nowhere ({@link MarketingLead#counted()}).
 * So a counted lead's date and channel, and whether it counts (its type and spam flag), can only change (and it can
 * only be deleted) while that month is open: the current or previous business month, any past month for a Super Admin
 * ({@link MarketingMonths}). Everything else stays editable, and leads that do not count are not locked. A lead may name the campaign or content that brought it
 * in ({@link LeadRules}).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LeadService {

	public static final String LEAD_EDIT = "LEAD_EDIT";

	public static final String TARGET_VIEW = "TARGET_VIEW";

	public static final int EXPORT_LIMIT = 10_000;

	public static final int DEFAULT_TREND_MONTHS = 12;

	public static final int MAX_TREND_MONTHS = 36;

	public static final int LINK_OPTIONS = 20;

	public static final int TOP_LINKS = 10;

	static final String ENTITY = "MARKETING_LEAD";

	private final MarketingLeadRepository leadRepository;

	private final LeadQuery leadQuery;

	private final EmailCampaignRepository emailCampaignRepository;

	private final PaidCampaignRepository paidCampaignRepository;

	private final ContentItemRepository contentItemRepository;

	private final DepartmentRepository departmentRepository;

	private final UserRepository userRepository;

	private final TargetService targetService;

	private final TargetTypeRepository typeRepository;

	private final CodeGenerator codeGenerator;

	private final AuditService auditService;

	private final BusinessCalendar calendar;

	private final RecycleBinService recycleBin;

	/**
	 * List filters; every field is optional. {@code period} limits the list to leads dated in that month, {@code from}
	 * and {@code to} (inclusive) to a date range; both may apply.
	 */
	public record LeadFilter(String search, Set<LeadType> leadTypes, Set<LeadRecordType> recordTypes,
			Set<LeadSource> sources, Set<LeadSourceType> sourceTypes, Set<LeadStatus> statuses,
			Set<LeadFollowUpStatus> followUps, Set<EmailEngagement> engagements, Long ownerId, MarketingPeriod period,
			LocalDate from, LocalDate to, Long emailCampaignId, Long paidCampaignId, Long contentItemId) {

		/** Only a search text. */
		public static LeadFilter search(String search) {
			return new LeadFilter(search, Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), null, null,
					null, null, null, null, null);
		}

	}

	/** The campaign or content a lead names, resolved and checked against its source and date. */
	public record Links(EmailCampaign email, PaidCampaign paid, ContentItem content) {

		static final Links NONE = new Links(null, null, null);

	}

	public MarketingPeriod period(Integer month, Integer year) {
		return MarketingPeriod.resolve(month, year, calendar.today());
	}

	// --- reading ----------------------------------------------------------------------------------------------

	public PageResponse<LeadItem> search(LeadFilter filter, Pageable pageable, AuthenticatedUser viewer) {
		LocalDate today = calendar.today();
		return PageResponse.of(leadRepository.findAll(spec(filter), pageable).map(lead -> toItem(lead, today, viewer)));
	}

	public LeadItem get(Long id, AuthenticatedUser viewer) {
		return toItem(load(id), calendar.today(), viewer);
	}

	/**
	 * The month's leads by source against the comparison month and (for viewers with TARGET_VIEW) their targets, by
	 * status, and the campaigns and content that brought the most leads in.
	 */
	public LeadSummary summary(MarketingPeriod period, MarketingPeriod comparison, Long ownerId,
			AuthenticatedUser viewer) {
		Map<LeadSource, Long> current = leadQuery.monthly(period, period, ownerId, null).getOrDefault(period, Map.of());
		Map<LeadSource, Long> before = leadQuery.monthly(comparison, comparison, ownerId, null)
			.getOrDefault(comparison, Map.of());
		Map<LeadStatus, Long> statuses = leadQuery.byStatus(period, period, ownerId);
		long total = sum(current); // spam is not counted

		boolean targetsVisible = viewer.hasPermission(TARGET_VIEW);
		TargetItem totalTarget = null;
		Map<LeadSource, TargetItem> sourceTargets = new EnumMap<>(LeadSource.class);
		if (targetsVisible) {
			Map<Long, TargetType> types = typeRepository.findAllByOrderByPositionAscNameAsc()
				.stream()
				.collect(Collectors.toMap(TargetType::getId, Function.identity()));
			for (TargetItem item : targetService.monthly(period, null, null, viewer).targets()) {
				TargetType type = types.get(item.type().id());
				if (type == null) {
					continue;
				}
				if (type.getActualSource() == ActualSource.LEADS && totalTarget == null) {
					totalTarget = item;
				}
				else if (type.getActualSource() == ActualSource.LEADS_BY_SOURCE && type.getLeadSourceFilter() != null) {
					sourceTargets.putIfAbsent(type.getLeadSourceFilter(), item);
				}
			}
		}

		List<SourceCount> bySource = new ArrayList<>();
		for (LeadSource source : LeadSource.values()) {
			bySource.add(new SourceCount(source, current.getOrDefault(source, 0L), before.getOrDefault(source, 0L),
					sourceTargets.get(source)));
		}
		return new LeadSummary(Period.of(period), Period.of(comparison), total, sum(before),
				MarketingMath.percent(statuses.getOrDefault(LeadStatus.CONVERTED, 0L), total), targetsVisible,
				totalTarget, bySource, statusCounts(statuses), topLinks(period, period, ownerId));
	}

	private static List<StatusCount> statusCounts(Map<LeadStatus, Long> statuses) {
		return Arrays.stream(LeadStatus.values()).map(s -> new StatusCount(s, statuses.getOrDefault(s, 0L))).toList();
	}

	private List<LinkCount> topLinks(MarketingPeriod from, MarketingPeriod to, Long ownerId) {
		return leadQuery.topLinks(from, to, ownerId, TOP_LINKS)
			.stream()
			.map(l -> new LinkCount(l.kind(), l.id(), l.name(), l.leads()))
			.toList();
	}

	/** All twelve months of a year (this year when null) with their totals, the year before and every year together. */
	public AnnualLeads annual(Integer year, Long ownerId) {
		MarketingPeriod january = new MarketingPeriod(1, year == null ? calendar.today().getYear() : year);
		MarketingPeriod december = new MarketingPeriod(12, january.year());
		Map<MarketingPeriod, Map<LeadSource, Long>> counts = leadQuery.monthly(
				new MarketingPeriod(1, MarketingPeriod.MIN_YEAR), new MarketingPeriod(12, MarketingPeriod.MAX_YEAR), ownerId,
				null);
		Map<Integer, Long> perYear = counts.entrySet()
			.stream()
			.collect(Collectors.groupingBy(e -> e.getKey().year(), Collectors.summingLong(e -> sum(e.getValue()))));
		List<MonthCounts> months = months(january, december, counts);
		Map<LeadSource, Long> bySource = new EnumMap<>(LeadSource.class);
		for (LeadSource source : LeadSource.values()) {
			bySource.put(source, months.stream().mapToLong(m -> m.bySource().get(source)).sum());
		}
		long total = sum(bySource);
		Map<LeadStatus, Long> statuses = leadQuery.byStatus(january, december, ownerId);
		return new AnnualLeads(january.year(), total, perYear.getOrDefault(january.year() - 1, 0L), sum(perYear),
				MarketingMath.percent(statuses.getOrDefault(LeadStatus.CONVERTED, 0L), total), bySource,
				statusCounts(statuses), topLinks(january, december, ownerId), months);
	}

	/** Leads per month and source for {@code months} months ending with {@code end}, oldest first. */
	public LeadTrend trend(MarketingPeriod end, Integer months, Long ownerId, LeadSource source) {
		int count = months == null ? DEFAULT_TREND_MONTHS : Math.clamp(months, 1, MAX_TREND_MONTHS);
		MarketingPeriod start = end.plusMonths(-(count - 1));
		return new LeadTrend(months(start, end, leadQuery.monthly(start, end, ownerId, source)));
	}

	/** Every month from {@code start} to {@code end}, zeros included. */
	private static List<MonthCounts> months(MarketingPeriod start, MarketingPeriod end,
			Map<MarketingPeriod, Map<LeadSource, Long>> counts) {
		List<MonthCounts> points = new ArrayList<>();
		for (MarketingPeriod p = start; !p.firstDay().isAfter(end.firstDay()); p = p.next()) {
			Map<LeadSource, Long> month = counts.getOrDefault(p, Map.of());
			Map<LeadSource, Long> bySource = new EnumMap<>(LeadSource.class);
			for (LeadSource s : LeadSource.values()) {
				bySource.put(s, month.getOrDefault(s, 0L));
			}
			points.add(new MonthCounts(Period.of(p), sum(month), bySource));
		}
		return points;
	}

	/** Campaigns or content a lead of the given kind can name, newest first, matching {@code search}. */
	public List<LinkOption> linkOptions(LinkKind kind, String search) {
		String pattern = pattern(search);
		Pageable first = PageRequest.of(0, LINK_OPTIONS);
		return switch (kind) {
			case EMAIL_CAMPAIGN -> emailCampaignRepository.findLinkable(pattern, first)
				.stream()
				.map(c -> new LinkOption(kind, c.getId(), c.getName(), c.getCampaignDate(), c.getCampaignType().name()))
				.toList();
			case PAID_CAMPAIGN -> paidCampaignRepository.findLinkable(pattern, first)
				.stream()
				.map(c -> new LinkOption(kind, c.getId(), c.getName(), c.getStartDate(), c.getPlatform().name()))
				.toList();
			case CONTENT -> contentItemRepository.findLinkable(pattern, first)
				.stream()
				.map(c -> new LinkOption(kind, c.getId(), c.getTitle(), c.getPublicationDate(), c.getContentType().name()))
				.toList();
		};
	}

	/** The lead table as CSV (same filters, newest first), at most {@link #EXPORT_LIMIT} rows. */
	public byte[] export(LeadFilter filter) {
		List<MarketingLead> leads = leadRepository
			.findAll(spec(filter), PageRequest.of(0, EXPORT_LIMIT, Sort.by(Sort.Order.desc("leadDate"), Sort.Order.desc("id"))))
			.getContent();
		List<List<String>> rows = leads.stream().map(l -> {
			LeadLink link = linkOf(l);
			return List.of(l.getCode(), l.getLeadType().name(), l.getRecordType().name(), text(l.getName()),
					text(l.getDesignation()), text(l.getCompany()), text(l.getEmail()), text(l.getPhone()),
					text(l.getLinkedinUrl()), text(l.getCompanyWebsite()), text(l.getCompanyLinkedinUrl()),
					text(l.getIndustry()), text(l.getCompanySize()), text(l.getCompanyLocation()), text(l.getCountry()),
					text(l.getLocation()), l.getLeadDate().toString(),
					l.getReceivedTime() == null ? "" : TIME.format(l.getReceivedTime()), l.getSourceType().name(),
					l.channel().name(), text(l.getCampaignName()), text(l.getEventName()), text(l.getWebinarName()),
					text(l.getContentDownloaded()), text(l.getPagesVisited()), text(l.getFormName()),
					text(l.getLandingPage()), text(l.getPostUrl()), text(l.getSourceDetails()), text(l.getReferredBy()),
					text(l.getTrafficSource()), l.getEmailEngagement() == null ? "" : l.getEmailEngagement().name(),
					link == null ? "" : link.name(), l.getStatus().name(), l.counted() ? "Yes" : "No",
					l.getFollowUpStatus().name(), l.getLastContactedAt() == null ? "" : l.getLastContactedAt().toString(),
					l.getOwner() == null ? "" : l.getOwner().getFullName(),
					l.getDepartment() == null ? "" : l.getDepartment().getName(), text(l.getNotes()),
					text(l.getSalesUpdate()));
		}).toList();
		return CsvWriter.write(List.of("Lead ID", "Lead type", "Record type", "Full name", "Designation", "Company",
				"Email", "Contact number", "LinkedIn profile", "Company website", "Company LinkedIn page", "Industry",
				"Employees count", "Company location", "Country", "Location", "Date received", "Time received",
				"Lead source", "Channel", "Campaign name", "Event name", "Webinar name", "Content downloaded",
				"Pages visited", "Form name", "Landing page", "Post URL", "Source details", "Referred by",
				"Traffic source", "Email engagement", "Linked campaign / content", "Lead status", "Counts as a lead",
				"Follow-up status", "Last contacted (UTC)", "Owner", "Department", "M-Team notes", "S-Team update"), rows);
	}

	// --- changes ----------------------------------------------------------------------------------------------

	@Transactional
	public LeadItem create(SaveLead request, AuthenticatedUser actor, ClientInfo client) {
		requireIdentity(request.recordType(), request.name(), request.company());
		LeadType leadType = request.leadType() == null ? LeadType.PROSPECTIVE : request.leadType();
		LeadStatus status = request.status() == null ? LeadStatus.NEW : request.status();
		requireCountable(request.leadDate(), leadType.counted() && status.counted(), actor);
		requireReceivedNotFuture(request.leadDate(), request.receivedTime());
		requireContactedNotFuture(request.lastContactedAt());
		Links links = resolveLinks(request.sourceType(), request.emailCampaignId(), request.paidCampaignId(),
				request.contentItemId(), request.leadDate());
		MarketingLead lead = new MarketingLead();
		lead.setLeadType(leadType);
		lead.setSourceType(request.sourceType());
		lead.setLeadDate(request.leadDate());
		applyDetails(lead, request, links, resolveDepartment(request.departmentId()), resolveOwner(request.ownerId()));
		lead.setStatus(status);
		lead.setFollowUpStatus(request.followUpStatus() == null ? LeadFollowUpStatus.NOT_STARTED : request.followUpStatus());
		MarketingLead saved = insert(lead, LeadOrigin.MANUAL, null, actor);
		auditService.record(AuditAction.LEAD_CREATED, actor.id(), ENTITY, saved.getId(), createdDetails(saved), client);
		return toItem(saved, calendar.today(), actor);
	}

	@Transactional
	public LeadItem update(Long id, SaveLead request, AuthenticatedUser actor, ClientInfo client) {
		MarketingLead lead = load(id);
		if (request.version() == null || !Objects.equals(lead.getVersion(), request.version())) {
			throw ApiException.conflict("STALE_UPDATE", "Someone else changed this lead just now. Reload and try again.");
		}
		requireIdentity(request.recordType(), request.name(), request.company());
		LeadStatus status = request.status() == null ? lead.getStatus() : request.status();
		LeadType leadType = request.leadType() == null ? lead.getLeadType() : request.leadType();
		LocalDate today = calendar.today();
		// Counts are per month and channel, and only count prospective leads that are not spam: a counted lead moves
		// when its date or channel changes, and it starts or stops counting when its type or spam flag does. Each
		// month whose counts change must be open.
		boolean countedBefore = lead.counted();
		boolean countedAfter = leadType.counted() && status.counted();
		boolean moved = !lead.getLeadDate().equals(request.leadDate()) || lead.channel() != request.sourceType().channel();
		boolean leaves = countedBefore && (moved || !countedAfter);
		boolean arrives = countedAfter && (moved || !countedBefore);
		boolean recounted = leaves || arrives;
		if (leaves) {
			requireOpen(lead.getLeadDate(), actor, "This lead counts towards");
		}
		if (arrives) {
			requireCountable(request.leadDate(), true, actor);
		}
		else if (!lead.getLeadDate().equals(request.leadDate())) {
			requireCountable(request.leadDate(), false, actor);
		}
		if (!Objects.equals(lead.getLeadDate(), request.leadDate())
				|| !Objects.equals(lead.getReceivedTime(), request.receivedTime())) {
			requireReceivedNotFuture(request.leadDate(), request.receivedTime());
		}
		if (!Objects.equals(lead.getLastContactedAt(), request.lastContactedAt())) {
			requireContactedNotFuture(request.lastContactedAt());
		}
		Links links = resolveLinks(request.sourceType(), request.emailCampaignId(), request.paidCampaignId(),
				request.contentItemId(), request.leadDate());
		Department department = Objects.equals(id(lead.getDepartment()), request.departmentId()) ? lead.getDepartment()
				: resolveDepartment(request.departmentId());
		User owner = Objects.equals(id(lead.getOwner()), request.ownerId()) ? lead.getOwner()
				: resolveOwner(request.ownerId());
		LeadFollowUpStatus followUp = request.followUpStatus() == null ? lead.getFollowUpStatus()
				: request.followUpStatus();
		boolean company = request.recordType() == LeadRecordType.COMPANY;
		LeadLink before = linkOf(lead);
		AuditChanges changes = new AuditChanges().track("leadType", lead.getLeadType(), leadType)
			.track("recordType", lead.getRecordType(), request.recordType())
			.track("name", lead.getName(), company ? null : trimToNull(request.name()))
			.track("company", lead.getCompany(), trimToNull(request.company()))
			.track("email", lead.getEmail(), company ? null : trimToNull(request.email()))
			.track("phone", lead.getPhone(), company ? null : trimToNull(request.phone()))
			.track("sourceType", lead.getSourceType(), request.sourceType())
			.track("leadDate", lead.getLeadDate(), request.leadDate())
			.track("receivedTime", lead.getReceivedTime(), request.receivedTime())
			.track("status", lead.getStatus(), status)
			.track("followUpStatus", lead.getFollowUpStatus(), followUp)
			.track("lastContactedAt", lead.getLastContactedAt(), request.lastContactedAt())
			.track("link", before == null ? null : before.kind() + ":" + before.id(), linkKey(links))
			.track("departmentId", id(lead.getDepartment()), id(department))
			.track("ownerId", id(lead.getOwner()), id(owner));
		// Only a Super Admin gets past requireOpen for a closed month; mark those changes in the audit.
		boolean closedMonth = recounted && !(MarketingMonths.isOpen(lead.period(), today)
				&& MarketingMonths.isOpen(MarketingPeriod.of(request.leadDate()), today));
		lead.setLeadType(leadType);
		lead.setSourceType(request.sourceType());
		lead.setLeadDate(request.leadDate());
		applyDetails(lead, request, links, department, owner);
		lead.setStatus(status);
		lead.setFollowUpStatus(followUp);
		leadRepository.flush();
		if (!changes.isEmpty()) {
			Map<String, Object> details = new HashMap<>(changes.toDetails());
			if (closedMonth) {
				details.put("closedMonth", true);
			}
			auditService.record(AuditAction.LEAD_UPDATED, actor.id(), ENTITY, id, details, client);
		}
		return toItem(lead, today, actor);
	}

	/** A status change on its own (e.g. from the list); always allowed, audited. */
	@Transactional
	public LeadItem changeStatus(Long id, ChangeStatus request, AuthenticatedUser actor, ClientInfo client) {
		MarketingLead lead = load(id);
		if (!Objects.equals(lead.getVersion(), request.version())) {
			throw ApiException.conflict("STALE_UPDATE", "Someone else changed this lead just now. Reload and try again.");
		}
		LeadStatus from = lead.getStatus();
		if (lead.counted() != (lead.getLeadType().counted() && request.status().counted())) {
			requireOpen(lead.getLeadDate(), actor, "Marking spam changes the counts of");
		}
		if (from != request.status()) {
			lead.setStatus(request.status());
			leadRepository.flush();
			auditService.record(AuditAction.LEAD_STATUS_CHANGED, actor.id(), ENTITY, id,
					Map.of("from", from, "to", request.status()), client);
		}
		return toItem(lead, calendar.today(), actor);
	}

	/** Only while the lead's month is open: deleting it changes that month's counts. */
	@Transactional
	public void delete(Long id, AuthenticatedUser actor, ClientInfo client) {
		MarketingLead lead = load(id);
		if (deleteLocked(lead, calendar.today(), actor)) {
			requireOpen(lead.getLeadDate(), actor, "This lead counts towards");
		}
		moveToBin(lead, actor, client);
	}

	/**
	 * Deletes the leads it may (each to the recycle bin, audited like a single delete) and reports the rest: those in
	 * a closed month that were entered by hand, and ids that are not (or no longer) leads.
	 */
	@Transactional
	public BulkDeleteResult deleteAll(List<Long> ids, AuthenticatedUser actor, ClientInfo client) {
		LocalDate today = calendar.today();
		Map<Long, MarketingLead> found = new HashMap<>();
		leadRepository.findAllById(new LinkedHashSet<>(ids)).forEach(l -> found.put(l.getId(), l));
		List<Long> deleted = new ArrayList<>();
		List<SkippedLead> skipped = new ArrayList<>();
		for (Long id : new LinkedHashSet<>(ids)) {
			MarketingLead lead = found.get(id);
			if (lead == null) {
				skipped.add(new SkippedLead(id, null, null, "Not found; it may already be deleted"));
			}
			else if (deleteLocked(lead, today, actor)) {
				skipped.add(new SkippedLead(id, lead.getCode(), lead.displayName(), "Counts towards "
						+ lead.period().label() + ", which is closed. Only a Super Admin can delete it."));
			}
			else {
				moveToBin(lead, actor, client);
				deleted.add(id);
			}
		}
		return new BulkDeleteResult(deleted, skipped);
	}

	/** The ids of the leads matching the filter, newest first, up to {@link BulkDelete#MAX}. */
	public LeadIds ids(LeadFilter filter) {
		Page<MarketingLead> page = leadRepository.findAll(spec(filter),
				PageRequest.of(0, BulkDelete.MAX, Sort.by(Sort.Order.desc("leadDate"), Sort.Order.desc("id"))));
		return new LeadIds(page.map(MarketingLead::getId).getContent(), page.getTotalElements(),
				page.getTotalElements() > BulkDelete.MAX);
	}

	private void moveToBin(MarketingLead lead, AuthenticatedUser actor, ClientInfo client) {
		recycleBin.moveToBin(lead, actor);
		auditService.record(AuditAction.LEAD_DELETED, actor.id(), ENTITY, lead.getId(),
				Map.of("code", lead.getCode(), "sourceType", lead.getSourceType(), "leadDate", lead.getLeadDate().toString()),
				client);
	}

	/**
	 * A counted lead in a closed month stays where it counts, unless a Super Admin removes it. Uploaded leads are the
	 * exception: an upload may backfill any past month, so a wrong one can be cleaned up there too.
	 */
	private static boolean deleteLocked(MarketingLead lead, LocalDate today, AuthenticatedUser viewer) {
		return lead.counted() && !lead.getProvider().uploaded()
				&& !MarketingMonths.canCorrect(lead.period(), today, viewer.isSuperAdmin());
	}

	// --- shared with the CSV importer -------------------------------------------------------------------------

	/**
	 * A lead date must not be in the future, and the month of a lead that counts ({@code counted}) must be open for the
	 * actor. The CSV importer catches the ApiException to report the row, so it must not mark the import's transaction
	 * rollback-only.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public void requireCountable(LocalDate leadDate, boolean counted, AuthenticatedUser actor) {
		if (leadDate.isAfter(calendar.today())) {
			throw ApiException.badRequest("FUTURE_LEAD_DATE", "A lead cannot be dated in the future");
		}
		if (counted) {
			requireOpen(leadDate, actor, "Leads cannot be added to");
		}
	}

	/**
	 * Resolves the named campaign or content and checks it: one link at most, of the kind the source takes, live,
	 * and not after the lead date. Like {@link #requireCountable}, a rejection leaves the caller's transaction intact.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public Links resolveLinks(LeadSourceType source, Long emailCampaignId, Long paidCampaignId, Long contentItemId,
			LocalDate leadDate) {
		int named = (emailCampaignId == null ? 0 : 1) + (paidCampaignId == null ? 0 : 1) + (contentItemId == null ? 0 : 1);
		if (named == 0) {
			return Links.NONE;
		}
		if (named > 1) {
			throw ApiException.badRequest("ONE_LINK", "A lead can name one campaign or content item, not several");
		}
		if (emailCampaignId != null) {
			requireAccepted(source, LinkKind.EMAIL_CAMPAIGN);
			EmailCampaign campaign = emailCampaignRepository.findById(emailCampaignId)
				.orElseThrow(() -> invalidLink("The email campaign was not found"));
			if (campaign.getStatus() != EmailCampaignStatus.SENT) {
				throw invalidLink("Only a sent email campaign can bring in leads");
			}
			requireNotBefore(leadDate, campaign.getCampaignDate(), "the email campaign was sent");
			return new Links(campaign, null, null);
		}
		if (paidCampaignId != null) {
			requireAccepted(source, LinkKind.PAID_CAMPAIGN);
			PaidCampaign campaign = paidCampaignRepository.findById(paidCampaignId)
				.orElseThrow(() -> invalidLink("The paid campaign was not found"));
			if (campaign.getStatus() == PaidCampaignStatus.DRAFT) {
				throw invalidLink("A draft campaign has not brought in leads yet");
			}
			if (source.channel() == LeadSource.LINKEDIN && campaign.getPlatform() != AdPlatform.LINKEDIN) {
				throw invalidLink("A LinkedIn lead needs a LinkedIn campaign");
			}
			requireNotBefore(leadDate, campaign.getStartDate(), "the campaign started");
			return new Links(null, campaign, null);
		}
		requireAccepted(source, LinkKind.CONTENT);
		ContentItem content = contentItemRepository.findById(contentItemId)
			.orElseThrow(() -> invalidLink("The content item was not found"));
		if (!content.getStatus().isLive() || content.getPublicationDate() == null) {
			throw invalidLink("Only published content can bring in leads");
		}
		requireNotBefore(leadDate, content.getPublicationDate(), "the content was published");
		return new Links(null, null, content);
	}

	/** Saves a new lead with its code; the caller has checked it. */
	MarketingLead insert(MarketingLead lead, LeadOrigin provider, String externalId, AuthenticatedUser actor) {
		lead.setCode(codeGenerator.next(CodeGenerator.LEAD));
		lead.setProvider(provider);
		lead.setExternalId(externalId);
		lead.setCreatedBy(userRepository.getReferenceById(actor.id()));
		return leadRepository.save(lead);
	}

	static Map<String, Object> createdDetails(MarketingLead lead) {
		Map<String, Object> details = new HashMap<>();
		details.put("code", lead.getCode());
		details.put("leadType", lead.getLeadType());
		details.put("sourceType", lead.getSourceType());
		details.put("recordType", lead.getRecordType());
		details.put("leadDate", lead.getLeadDate().toString());
		details.put("origin", lead.getProvider());
		LeadLink link = linkOf(lead);
		if (link != null) {
			details.put("link", link.kind() + ":" + link.id());
		}
		return details;
	}

	/** Owners must be active Digital Marketing users. */
	User resolveOwner(Long ownerId) {
		if (ownerId == null) {
			return null;
		}
		return userRepository.findActiveWithPermission(MarketingContextService.MARKETING_VIEW, UserStatus.ACTIVE)
			.stream()
			.filter(user -> user.getId().equals(ownerId))
			.findFirst()
			.orElseThrow(() -> ApiException.badRequest("INVALID_OWNER",
					"The owner must be an active user with access to Digital Marketing"));
	}

	// --- helpers --------------------------------------------------------------------------------------------

	private LeadItem toItem(MarketingLead l, LocalDate today, AuthenticatedUser viewer) {
		// Only a lead that counts is fixed by its closed month.
		boolean countLocked = l.counted() && !MarketingMonths.canCorrect(l.period(), today, viewer.isSuperAdmin());
		return new LeadItem(l.getId(), l.getCode(), l.getLeadType(), l.getRecordType(), l.getName(), l.displayName(),
				l.getDesignation(), l.getCompany(), l.getEmail(), l.getPhone(), l.getLinkedinUrl(), l.getCompanyWebsite(),
				l.getCompanyLinkedinUrl(), l.getCountry(), l.getLocation(), l.getIndustry(), l.getCompanySize(),
				l.getCompanyLocation(), l.getSourceType(), l.channel(), sourceFieldsOf(l), l.getEmailEngagement(),
				l.counted(), linkOf(l),
				l.getDepartment() == null ? null : DepartmentSummary.of(l.getDepartment()), l.getLeadDate(),
				l.getReceivedTime(), l.getStatus(), l.getFollowUpStatus(), l.getLastContactedAt(),
				UserSummary.of(l.getOwner()), l.getNotes(), l.getSalesUpdate(), l.getProvider(), l.getExternalId(),
				UserSummary.of(l.getCreatedBy()), countLocked, deleteLocked(l, today, viewer), l.getVersion(),
				l.getCreatedAt(), l.getUpdatedAt());
	}

	static SourceFields sourceFieldsOf(MarketingLead l) {
		return new SourceFields(l.getCampaignName(), l.getEventName(), l.getWebinarName(), l.getContentDownloaded(),
				l.getPagesVisited(), l.getFormName(), l.getLandingPage(), l.getPostUrl(), l.getSourceDetails(),
				l.getReferredBy(), l.getTrafficSource());
	}

	static LeadLink linkOf(MarketingLead l) {
		if (l.getEmailCampaign() != null) {
			EmailCampaign c = l.getEmailCampaign();
			return new LeadLink(LinkKind.EMAIL_CAMPAIGN, c.getId(), c.getName(), c.getCampaignDate());
		}
		if (l.getPaidCampaign() != null) {
			PaidCampaign c = l.getPaidCampaign();
			return new LeadLink(LinkKind.PAID_CAMPAIGN, c.getId(), c.getName(), c.getStartDate());
		}
		if (l.getContentItem() != null) {
			ContentItem c = l.getContentItem();
			return new LeadLink(LinkKind.CONTENT, c.getId(), c.getTitle(), c.getPublicationDate());
		}
		return null;
	}

	private static void applyDetails(MarketingLead lead, SaveLead request, Links links, Department department,
			User owner) {
		applyContact(lead, request.recordType(), request.name(), request.designation(), request.company(),
				request.email(), request.phone(), request.linkedinUrl(), request.companyWebsite(),
				request.companyLinkedinUrl(), request.country());
		applyCompanyDetails(lead, request.location(), request.industry(), request.companySize(),
				request.companyLocation());
		applySourceFields(lead, request.sourceFields());
		applyEngagement(lead, request.emailEngagement());
		lead.setReceivedTime(request.receivedTime());
		lead.setLastContactedAt(request.lastContactedAt());
		lead.setEmailCampaign(links.email());
		lead.setPaidCampaign(links.paid());
		lead.setContentItem(links.content());
		lead.setDepartment(department);
		lead.setOwner(owner);
		lead.setNotes(trimToNull(request.notes()));
		lead.setSalesUpdate(trimToNull(request.salesUpdate()));
	}

	/** The contact fields; a company-only lead keeps only the company ones (docs/leads-feature). */
	static void applyContact(MarketingLead lead, LeadRecordType recordType, String name, String designation,
			String company, String email, String phone, String linkedinUrl, String companyWebsite,
			String companyLinkedinUrl, String country) {
		boolean individual = recordType == LeadRecordType.INDIVIDUAL;
		lead.setRecordType(recordType);
		lead.setName(individual ? trimToNull(name) : null);
		lead.setDesignation(individual ? trimToNull(designation) : null);
		lead.setEmail(individual ? trimToNull(email) : null);
		lead.setPhone(individual ? trimToNull(phone) : null);
		lead.setLinkedinUrl(individual ? trimToNull(linkedinUrl) : null);
		lead.setCompany(trimToNull(company));
		lead.setCompanyWebsite(trimToNull(companyWebsite));
		lead.setCompanyLinkedinUrl(trimToNull(companyLinkedinUrl));
		lead.setCountry(trimToNull(country));
	}

	/** Where the contact or visitor is, and the company's industry, size and location (any record type). */
	static void applyCompanyDetails(MarketingLead lead, String location, String industry, String companySize,
			String companyLocation) {
		lead.setLocation(trimToNull(location));
		lead.setIndustry(trimToNull(industry));
		lead.setCompanySize(trimToNull(companySize));
		lead.setCompanyLocation(trimToNull(companyLocation));
	}

	/** Email engagement belongs to email campaign leads only; set the source type first. */
	static void applyEngagement(MarketingLead lead, EmailEngagement engagement) {
		lead.setEmailEngagement(lead.getSourceType() == LeadSourceType.EMAIL_CAMPAIGN ? engagement : null);
	}

	/** Keeps the details the lead's source asks for and clears the rest; set the source type first. */
	static void applySourceFields(MarketingLead lead, SourceFields fields) {
		SourceFields f = fields == null ? SourceFields.NONE : fields;
		LeadSourceType type = lead.getSourceType();
		lead.setCampaignName(keep(type, LeadSourceField.CAMPAIGN_NAME, f.campaignName()));
		lead.setEventName(keep(type, LeadSourceField.EVENT_NAME, f.eventName()));
		lead.setWebinarName(keep(type, LeadSourceField.WEBINAR_NAME, f.webinarName()));
		lead.setContentDownloaded(keep(type, LeadSourceField.CONTENT_DOWNLOADED, f.contentDownloaded()));
		lead.setPagesVisited(keep(type, LeadSourceField.PAGES_VISITED, f.pagesVisited()));
		lead.setFormName(keep(type, LeadSourceField.FORM_NAME, f.formName()));
		lead.setLandingPage(keep(type, LeadSourceField.LANDING_PAGE, f.landingPage()));
		lead.setPostUrl(keep(type, LeadSourceField.POST_URL, f.postUrl()));
		lead.setSourceDetails(keep(type, LeadSourceField.SOURCE_DETAILS, f.sourceDetails()));
		lead.setReferredBy(keep(type, LeadSourceField.REFERRED_BY, f.referredBy()));
		lead.setTrafficSource(keep(type, LeadSourceField.TRAFFIC_SOURCE, f.trafficSource()));
	}

	private static String keep(LeadSourceType type, LeadSourceField field, String value) {
		return type.asks(field) ? trimToNull(value) : null;
	}

	/** An individual needs a name, a company-only lead a company. */
	@Transactional(noRollbackFor = ApiException.class)
	public void requireIdentity(LeadRecordType recordType, String name, String company) {
		if (recordType == LeadRecordType.COMPANY) {
			if (!StringUtils.hasText(company)) {
				throw ApiException.badRequest("COMPANY_REQUIRED", "Company name is required for a company-only lead");
			}
		}
		else if (!StringUtils.hasText(name)) {
			throw ApiException.badRequest("NAME_REQUIRED", "Full name is required for an individual contact");
		}
	}

	/** A lead received today cannot carry a time later than now (business time zone). */
	@Transactional(noRollbackFor = ApiException.class)
	public void requireReceivedNotFuture(LocalDate leadDate, LocalTime receivedTime) {
		if (receivedTime != null && leadDate.atTime(receivedTime).atZone(calendar.zone()).toInstant()
			.isAfter(calendar.now())) {
			throw ApiException.badRequest("FUTURE_RECEIVED_TIME", "The time received is in the future");
		}
	}

	@Transactional(noRollbackFor = ApiException.class)
	public void requireContactedNotFuture(Instant lastContactedAt) {
		if (lastContactedAt != null && lastContactedAt.isAfter(calendar.now())) {
			throw ApiException.badRequest("FUTURE_LAST_CONTACTED", "Last contacted cannot be in the future");
		}
	}

	private void requireOpen(LocalDate leadDate, AuthenticatedUser actor, String what) {
		MarketingPeriod period = MarketingPeriod.of(leadDate);
		if (!MarketingMonths.canCorrect(period, calendar.today(), actor.isSuperAdmin())) {
			throw ApiException.conflict("MONTH_LOCKED", what + " " + period.label()
					+ ", which is closed. Only the current and previous month can change.");
		}
	}

	private static void requireAccepted(LeadSourceType source, LinkKind kind) {
		if (!LeadRules.accepts(source, kind)) {
			throw ApiException.badRequest("LINK_NOT_ALLOWED", switch (kind) {
				case EMAIL_CAMPAIGN -> "Only email campaign leads can name an email campaign";
				case PAID_CAMPAIGN -> "Only LinkedIn campaign, LinkedIn lead form and paid campaign leads can name a paid campaign";
				case CONTENT -> "Only content download and blog leads can name a content item";
			});
		}
	}

	private static void requireNotBefore(LocalDate leadDate, LocalDate linkDate, String event) {
		if (LeadRules.before(leadDate, linkDate)) {
			throw ApiException.badRequest("LEAD_BEFORE_LINK", "The lead date is before " + event + " (" + linkDate + ")");
		}
	}

	private static ApiException invalidLink(String message) {
		return ApiException.badRequest("INVALID_LINK", message);
	}

	private Department resolveDepartment(Long departmentId) {
		return departmentId == null ? null
				: departmentRepository.findById(departmentId)
					.orElseThrow(() -> ApiException.badRequest("INVALID_DEPARTMENT", "The department was not found"));
	}

	private MarketingLead load(Long id) {
		return leadRepository.findDetailedById(id)
			.orElseThrow(() -> ApiException.notFound("LEAD_NOT_FOUND", "Lead not found"));
	}

	private static Specification<MarketingLead> spec(LeadFilter f) {
		Specification<MarketingLead> spec = (root, query, cb) -> cb.conjunction();
		if (StringUtils.hasText(f.search())) {
			String pattern = "%" + f.search().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
				.replace("_", "\\_") + "%";
			spec = spec.and((root, query, cb) -> cb.or(cb.like(cb.lower(root.get("name")), pattern, '\\'),
					cb.like(cb.lower(root.get("company")), pattern, '\\'), cb.like(cb.lower(root.get("email")), pattern, '\\'),
					cb.like(cb.lower(root.get("code")), pattern, '\\'), cb.like(cb.lower(root.get("country")), pattern, '\\'),
					cb.like(cb.lower(root.get("location")), pattern, '\\')));
		}
		if (f.leadTypes() != null && !f.leadTypes().isEmpty()) {
			spec = spec.and((root, query, cb) -> root.get("leadType").in(f.leadTypes()));
		}
		if (f.recordTypes() != null && !f.recordTypes().isEmpty()) {
			spec = spec.and((root, query, cb) -> root.get("recordType").in(f.recordTypes()));
		}
		if (f.engagements() != null && !f.engagements().isEmpty()) {
			spec = spec.and((root, query, cb) -> root.get("emailEngagement").in(f.engagements()));
		}
		if (f.from() != null) {
			spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("leadDate"), f.from()));
		}
		if (f.to() != null) {
			spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("leadDate"), f.to()));
		}
		if (f.sources() != null && !f.sources().isEmpty()) {
			spec = spec.and((root, query, cb) -> root.get("sourceType").in(LeadSourceType.of(f.sources())));
		}
		if (f.sourceTypes() != null && !f.sourceTypes().isEmpty()) {
			spec = spec.and((root, query, cb) -> root.get("sourceType").in(f.sourceTypes()));
		}
		if (f.statuses() != null && !f.statuses().isEmpty()) {
			spec = spec.and((root, query, cb) -> root.get("status").in(f.statuses()));
		}
		if (f.followUps() != null && !f.followUps().isEmpty()) {
			spec = spec.and((root, query, cb) -> root.get("followUpStatus").in(f.followUps()));
		}
		if (f.ownerId() != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("owner").get("id"), f.ownerId()));
		}
		if (f.period() != null) {
			MarketingPeriod p = f.period();
			spec = spec.and((root, query, cb) -> cb.between(root.get("leadDate"), p.firstDay(), p.lastDay()));
		}
		if (f.emailCampaignId() != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("emailCampaign").get("id"), f.emailCampaignId()));
		}
		if (f.paidCampaignId() != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("paidCampaign").get("id"), f.paidCampaignId()));
		}
		if (f.contentItemId() != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("contentItem").get("id"), f.contentItemId()));
		}
		return spec;
	}

	/** A LIKE pattern for the link pickers ({@code !} escapes), or null for no search. */
	private static String pattern(String search) {
		return StringUtils.hasText(search) ? "%" + search.trim().toLowerCase(Locale.ROOT).replace("!", "!!")
			.replace("%", "!%")
			.replace("_", "!_") + "%" : null;
	}

	private static String linkKey(Links links) {
		if (links.email() != null) {
			return LinkKind.EMAIL_CAMPAIGN + ":" + links.email().getId();
		}
		if (links.paid() != null) {
			return LinkKind.PAID_CAMPAIGN + ":" + links.paid().getId();
		}
		return links.content() == null ? null : LinkKind.CONTENT + ":" + links.content().getId();
	}

	private static long sum(Map<?, Long> counts) {
		return counts.values().stream().mapToLong(Long::longValue).sum();
	}

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

	static String trimToNull(String value) {
		return StringUtils.hasText(value) ? value.trim() : null;
	}

	private static String text(String value) {
		return value == null ? "" : value;
	}

	private static Long id(User user) {
		return user == null ? null : user.getId();
	}

	private static Long id(Department department) {
		return department == null ? null : department.getId();
	}

}
