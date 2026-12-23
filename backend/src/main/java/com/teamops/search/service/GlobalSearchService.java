package com.teamops.search.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.teamops.bench.BenchModule;
import com.teamops.bench.service.ClientService;
import com.teamops.bench.service.ClientService.ClientFilter;
import com.teamops.bench.service.ConsultantService;
import com.teamops.bench.service.ConsultantService.ConsultantFilter;
import com.teamops.bench.service.EngagementService;
import com.teamops.bench.service.EngagementService.EngagementFilter;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.web.PageResponse;
import com.teamops.finance.FinanceModule;
import com.teamops.finance.service.ExpenseService;
import com.teamops.finance.service.ExpenseService.ExpenseFilter;
import com.teamops.finance.service.LicenceService;
import com.teamops.finance.service.LicenceService.LicenceFilter;
import com.teamops.knowledge.dto.KnowledgeDtos;
import com.teamops.knowledge.service.KnowledgeService;
import com.teamops.marketing.common.MarketingPeriod;
import com.teamops.marketing.email.service.EmailCampaignService;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.service.LeadService;
import com.teamops.marketing.paid.service.PaidCampaignService;
import com.teamops.marketing.seo.service.SeoService;
import com.teamops.module.service.ModuleAccessService;
import com.teamops.project.service.ProjectService;
import com.teamops.search.dto.SearchDtos.Group;
import com.teamops.search.dto.SearchDtos.GroupResult;
import com.teamops.search.dto.SearchDtos.Hit;
import com.teamops.search.dto.SearchDtos.ResultType;
import com.teamops.search.dto.SearchDtos.SearchResults;
import com.teamops.task.dto.TaskSearchCriteria;
import com.teamops.task.dto.TaskView;
import com.teamops.task.service.TaskService;
import com.teamops.team.service.TeamService;
import com.teamops.ticket.dto.TicketRequests;
import com.teamops.ticket.dto.TicketView;
import com.teamops.ticket.service.TicketService;
import com.teamops.user.dto.UserSearchCriteria;
import com.teamops.user.entity.PermissionCodes;
import com.teamops.user.entity.UserStatus;
import com.teamops.vendor.VendorModule;
import com.teamops.vendor.service.VendorContractService;
import com.teamops.vendor.service.VendorContractService.ContractFilter;
import com.teamops.vendor.service.VendorService;
import com.teamops.vendor.service.VendorService.VendorFilter;

import lombok.RequiredArgsConstructor;

/**
 * Global search (brief section 66). Each group runs through its module's own list service, so the results obey
 * exactly the same rules as the module's list page: the module's permission decides whether the group is searched at
 * all, and the service's scope (department, own work, published articles) decides which rows match. Digital Marketing
 * groups also need MARKETING_VIEW, like the whole {@code /api/marketing} API. Department tool groups (Bench Management:
 * BENCH_VIEW; Vendors: VENDOR_VIEW; Finance Tracker: FINANCE_VIEW) also need the module switched on for the viewer ({@link ModuleAccessService#toolsFor}),
 * like their pages.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GlobalSearchService {

	public static final int MIN_QUERY_LENGTH = 2;

	public static final int MAX_QUERY_LENGTH = 100;

	public static final int DEFAULT_LIMIT = 5;

	public static final int MAX_LIMIT = 20;

	private static final Sort NEWEST = Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"));

	private final TaskService taskService;

	private final TicketService ticketService;

	private final ProjectService projectService;

	private final TeamService teamService;

	private final KnowledgeService knowledgeService;

	private final SeoService seoService;

	private final EmailCampaignService emailCampaignService;

	private final PaidCampaignService paidCampaignService;

	private final LeadService leadService;

	private final ModuleAccessService moduleAccess;

	private final ConsultantService consultantService;

	private final ClientService clientService;

	private final EngagementService engagementService;

	private final VendorService vendorService;

	private final VendorContractService contractService;

	private final LicenceService licenceService;

	private final ExpenseService expenseService;

	public SearchResults search(String rawQuery, Set<Group> only, int limit, AuthenticatedUser viewer) {
		String query = rawQuery == null ? "" : rawQuery.strip();
		if (query.length() > MAX_QUERY_LENGTH) {
			query = query.substring(0, MAX_QUERY_LENGTH);
		}
		if (query.length() < MIN_QUERY_LENGTH) {
			return new SearchResults(query, List.of());
		}
		int size = Math.clamp(limit, 1, MAX_LIMIT);
		Pageable newest = PageRequest.of(0, size, NEWEST);
		String q = query;
		List<GroupResult> groups = new ArrayList<>();
		Set<String> openModules = null;
		for (Group group : Group.values()) {
			if ((only == null || only.isEmpty() || only.contains(group)) && maySearch(group, viewer)) {
				String module = moduleOf(group);
				if (module != null) {
					if (openModules == null) {
						openModules = moduleAccess.toolsFor(viewer).stream().map(t -> t.key()).collect(Collectors.toSet());
					}
					if (!openModules.contains(module)) {
						continue;
					}
				}
				GroupResult result = run(group, q, size, newest, viewer);
				if (result.total() > 0) {
					groups.add(result);
				}
			}
		}
		return new SearchResults(query, groups);
	}

	/** The permissions each group needs (the module's list permission; marketing also needs MARKETING_VIEW). */
	static boolean maySearch(Group group, AuthenticatedUser viewer) {
		return switch (group) {
			case TASKS -> viewer.hasPermission("TASK_VIEW");
			case TICKETS -> viewer.hasPermission("TICKET_VIEW");
			case PROJECTS -> viewer.hasPermission("PROJECT_VIEW");
			case EMPLOYEES -> viewer.hasPermission("TEAM_VIEW");
			case KNOWLEDGE_BASE -> viewer.hasPermission("KB_VIEW");
			case MARKETING_PAGES, KEYWORDS -> marketing(viewer, "SEO_VIEW");
			case CAMPAIGNS -> marketing(viewer, "CAMPAIGN_VIEW");
			case LEADS -> marketing(viewer, "LEAD_VIEW");
			case CONSULTANTS, CLIENTS, ENGAGEMENTS -> viewer.hasPermission(PermissionCodes.BENCH_VIEW);
			case VENDORS, VENDOR_CONTRACTS -> viewer.hasPermission(PermissionCodes.VENDOR_VIEW);
			case LICENCES, EXPENSES -> viewer.hasPermission(PermissionCodes.FINANCE_VIEW);
		};
	}

	/** The department tool a group belongs to, which must also be switched on for the viewer; null for core groups. */
	static String moduleOf(Group group) {
		return switch (group) {
			case CONSULTANTS, CLIENTS, ENGAGEMENTS -> BenchModule.KEY;
			case VENDORS, VENDOR_CONTRACTS -> VendorModule.KEY;
			case LICENCES, EXPENSES -> FinanceModule.KEY;
			default -> null;
		};
	}

	private static boolean marketing(AuthenticatedUser viewer, String permission) {
		return viewer.hasPermission("MARKETING_VIEW") && viewer.hasPermission(permission);
	}

	private GroupResult run(Group group, String q, int size, Pageable newest, AuthenticatedUser viewer) {
		return switch (group) {
			case TASKS -> result(group,
					taskService.search(new TaskSearchCriteria(q, Set.of(), Set.of(), null, null, null, null,
							TaskView.ALL), newest, viewer),
					t -> new Hit(ResultType.TASK, t.id(), t.code(), t.title(),
							join(t.assignee() == null ? "Unassigned" : t.assignee().fullName(),
									t.project() == null ? null : t.project().name()),
							t.status().name(), null));
			case TICKETS -> result(group,
					ticketService.search(new TicketRequests.Search(q, Set.of(), Set.of(), null, null, null,
							TicketView.ALL), newest, viewer),
					t -> new Hit(ResultType.TICKET, t.id(), t.code(), t.subject(),
							join(t.category() == null ? null : t.category().name(),
									t.requester() == null ? null : t.requester().fullName()),
							t.status().name(), null));
			case PROJECTS -> result(group, projectService.search(q, Set.of(), null, newest, viewer),
					p -> new Hit(ResultType.PROJECT, p.id(), p.code(), p.name(),
							join(p.department() == null ? null : p.department().name(),
									p.owner() == null ? null : p.owner().fullName()),
							p.status().name(), null));
			case EMPLOYEES -> result(group,
					teamService.directory(new UserSearchCriteria(q, null, UserStatus.ACTIVE, null),
							PageRequest.of(0, size, Sort.by("firstName", "lastName", "id"))),
					u -> new Hit(ResultType.EMPLOYEE, u.id(), u.employeeId(), u.fullName(),
							join(u.jobTitle(), u.department() == null ? null : u.department().name()),
							u.status().name(), null));
			case KNOWLEDGE_BASE -> result(group,
					knowledgeService.search(new KnowledgeDtos.Search(q, null, Set.of(), null), newest, viewer),
					a -> new Hit(ResultType.ARTICLE, a.id(), null, a.title(),
							a.category() == null ? null : a.category().name(), a.status().name(), a.slug()));
			case MARKETING_PAGES -> result(group,
					seoService.searchPages(q, Set.of(), Set.of(), null, null, currentMonth(), newest),
					p -> new Hit(ResultType.MARKETING_PAGE, p.id(), null, p.title(), p.url(), p.status().name(),
							null));
			case KEYWORDS -> result(group,
					seoService.searchKeywords(q, null, null, Set.of(), null, currentMonth(), newest),
					k -> new Hit(ResultType.KEYWORD, k.id(), null, k.keyword(),
							k.page() == null ? null : k.page().title(), k.status().name(), null));
			case CAMPAIGNS -> campaigns(q, newest);
			case LEADS -> result(group,
					leadService.search(LeadService.LeadFilter.search(q), newest, viewer),
					l -> new Hit(ResultType.LEAD, l.id(), l.code(), l.displayName(),
							join(l.recordType() == LeadRecordType.COMPANY ? null : l.company(),
									label(l.sourceType().name())),
							l.status().name(), null));
			case CONSULTANTS -> result(group, consultantService.search(new ConsultantFilter(q, null, null), newest),
					c -> new Hit(ResultType.CONSULTANT, c.id(), c.employee() == null ? null : c.employee().employeeCode(),
							c.employee() == null ? "Consultant #" + c.id() : c.employee().fullName(),
							join(c.employee() == null ? null : c.employee().designation(),
									String.join(", ", c.skills().stream().limit(3).toList())),
							c.status().name(), null));
			case CLIENTS -> result(group, clientService.search(new ClientFilter(q, null), newest),
					c -> new Hit(ResultType.CLIENT, c.id(), null, c.name(), c.location(), c.status().name(), null));
			case ENGAGEMENTS -> result(group,
					engagementService.search(new EngagementFilter(q, null, null, null), newest),
					e -> new Hit(ResultType.CLIENT_ENGAGEMENT, e.id(), null, e.name(),
							join(e.client().name(), e.location()), e.status().name(), null));
			case VENDORS -> result(group, vendorService.search(new VendorFilter(q, null, null, null), newest),
					v -> new Hit(ResultType.VENDOR, v.id(), null, v.name(), join(label(v.category().name()), v.country()),
							v.status().name(), null));
			case VENDOR_CONTRACTS -> result(group,
					contractService.search(new ContractFilter(q, null, null, null, null), newest, viewer),
					c -> new Hit(ResultType.VENDOR_CONTRACT, c.id(), null, c.title(),
							join(c.vendor().name(), c.renewsOn() == null ? null : "Renews " + c.renewsOn()),
							c.status().name(), null));
			case LICENCES -> result(group,
					licenceService.search(new LicenceFilter(q, null, null, null, null, null), newest),
					l -> new Hit(ResultType.FINANCE_LICENCE, l.id(), null, l.name(),
							join(l.vendor() == null ? null : l.vendor().name(),
									l.seatsPaid() == null ? null : l.seatsUsed() + "/" + l.seatsPaid() + " seats"),
							l.status().name(), null));
			case EXPENSES -> result(group,
					expenseService.search(new ExpenseFilter(q, null, null, null, null, null, null), newest),
					e -> new Hit(ResultType.FINANCE_EXPENSE, e.id(), null, e.description(),
							join(e.expenseDate().toString(), e.vendor() == null ? label(e.category().name())
									: e.vendor().name() + " · " + label(e.category().name())),
							e.category().name(), null));
		};
	}

	/** Email and paid campaigns in one group, newest first within each kind. */
	private GroupResult campaigns(String q, Pageable newest) {
		var email = emailCampaignService.search(q, Set.of(), Set.of(), null, null, newest);
		var paid = paidCampaignService.search(q, Set.of(), Set.of(), null, null, newest);
		List<Hit> emailHits = email.content()
			.stream()
			.map(c -> new Hit(ResultType.EMAIL_CAMPAIGN, c.id(), null, c.name(),
					join("Email", label(c.campaignType().name())), c.status().name(), null))
			.toList();
		List<Hit> paidHits = paid.content()
			.stream()
			.map(c -> new Hit(ResultType.PAID_CAMPAIGN, c.id(), null, c.name(),
					join("Paid", label(c.platform().name())), c.status().name(), null))
			.toList();
		// Alternate the two kinds so neither hides the other.
		List<Hit> hits = new ArrayList<>();
		for (int i = 0; hits.size() < newest.getPageSize() && (i < emailHits.size() || i < paidHits.size()); i++) {
			if (i < emailHits.size()) {
				hits.add(emailHits.get(i));
			}
			if (i < paidHits.size() && hits.size() < newest.getPageSize()) {
				hits.add(paidHits.get(i));
			}
		}
		return new GroupResult(Group.CAMPAIGNS, Group.CAMPAIGNS.label(), email.totalElements() + paid.totalElements(),
				hits);
	}

	private MarketingPeriod currentMonth() {
		return seoService.period(null, null);
	}

	private static <T> GroupResult result(Group group, PageResponse<T> page, Function<T, Hit> toHit) {
		return new GroupResult(group, group.label(), page.totalElements(), page.content().stream().map(toHit).toList());
	}

	private static String join(String first, String second) {
		if (first == null || first.isBlank()) {
			return second;
		}
		return second == null || second.isBlank() ? first : first + " · " + second;
	}

	/** {@code "LINKEDIN_ADS"} → {@code "Linkedin ads"}, for subtitles. */
	private static String label(String code) {
		String words = code.replace('_', ' ').toLowerCase(Locale.ROOT);
		return Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

}
