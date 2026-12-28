package com.teamops.marketing.lead.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.teamops.common.audit.AuditAction;
import com.teamops.common.audit.AuditService;
import com.teamops.common.csv.CsvImporter.ImportOptions;
import com.teamops.common.csv.ImportDtos.ImportOption;
import com.teamops.common.csv.ImportDtos.ImportOption.Choice;
import com.teamops.common.csv.ImportDtos.ImportOption.Kind;
import com.teamops.common.csv.RowReader;
import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.marketing.lead.dto.LeadDtos.SourceFields;
import com.teamops.marketing.lead.entity.EmailEngagement;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.MarketingLead;
import com.teamops.marketing.lead.repository.MarketingLeadRepository;
import com.teamops.marketing.lead.service.ReportDates.DateOrder;
import com.teamops.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * What the lead imports share: the checks a row must pass (the same rules as a lead entered by hand, and no visit
 * already recorded), the identity that spots a repeated row, and saving. The same person or company may come any number
 * of times and each visit counts; only an exact copy of a recorded visit is refused, so uploading a file twice adds
 * nothing. Each importer reads its own columns into a
 * {@link LeadImportRow} and names the columns to report problems on.
 */
@Component
@RequiredArgsConstructor
public class LeadImports {

	static final String DATE_ORDER = "dateOrder";

	/** Values reports put in empty cells. */
	private static final Set<String> EMPTY = Set.of("na", "n/a", "n.a.", "-", "--", "none", "null", "nil");

	private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

	private static final Pattern URL_TOKEN = Pattern.compile("[\\s,;|]+");

	private final LeadService leadService;

	private final MarketingLeadRepository leadRepository;

	private final UserRepository userRepository;

	private final DepartmentRepository departmentRepository;

	private final AuditService auditService;

	/** The columns a row's problems are reported on; {@code null} reports on the row as a whole. */
	public record Columns(String name, String company, String date, String email) {
	}

	/**
	 * The checks every imported lead passes: a name for an individual or a company for a company-only lead, not dated
	 * in the future, and neither the same external id nor the same visit ({@link Visit}) already recorded for this person
	 * or company.
	 */
	public void check(RowReader row, LeadImportRow lead, Columns columns, AuthenticatedUser actor) {
		try {
			leadService.requireIdentity(lead.recordType(), lead.name(), lead.company());
		}
		catch (ApiException ex) {
			row.error(lead.recordType() == LeadRecordType.COMPANY ? columns.company() : columns.name(), ex.getMessage());
		}
		try {
			leadService.requireNotFuture(lead.leadDate());
			leadService.requireReceivedNotFuture(lead.leadDate(), lead.receivedTime());
		}
		catch (ApiException ex) {
			row.error(columns.date(), ex.getMessage());
		}
		if (!row.valid()) {
			return;
		}
		if (lead.externalId() != null && leadRepository.existsByProviderAndExternalId(lead.origin(), lead.externalId())) {
			row.error(null, "This lead was already imported");
		}
		else if (recorded(lead)) {
			row.error(lead.recordType() == LeadRecordType.COMPANY ? columns.company() : columns.email(),
					"This exact visit is already recorded on " + lead.leadDate());
		}
	}

	/** What tells two visits of one person or company on one day apart: when, which way, and what they did. */
	private record Visit(LeadSourceType source, LocalTime time, EmailEngagement engagement, SourceFields details) {

		static Visit of(MarketingLead lead) {
			return new Visit(lead.getSourceType(), lead.getReceivedTime(), lead.getEmailEngagement(),
					LeadService.sourceFieldsOf(lead));
		}

		/** As the row will be saved: only the details its source keeps. */
		static Visit of(LeadImportRow row) {
			MarketingLead lead = new MarketingLead();
			lead.setSourceType(row.source());
			lead.setReceivedTime(row.receivedTime());
			LeadService.applyEngagement(lead, row.engagement());
			LeadService.applySourceFields(lead, row.sourceFields());
			return of(lead);
		}

	}

	private boolean recorded(LeadImportRow row) {
		List<MarketingLead> sameDay;
		if (row.recordType() == LeadRecordType.COMPANY) {
			sameDay = leadRepository.findByRecordTypeAndCompanyIgnoreCaseAndLeadDate(LeadRecordType.COMPANY, row.company(),
					row.leadDate());
		}
		else if (row.email() != null) {
			sameDay = leadRepository.findByEmailIgnoreCaseAndLeadDate(row.email(), row.leadDate());
		}
		else {
			sameDay = leadRepository.findByEmailIsNullAndNameIgnoreCaseAndLeadDate(row.name(), row.leadDate())
				.stream()
				.filter(l -> lower(l.getCompany()).equals(lower(row.company())))
				.toList();
		}
		Visit visit = Visit.of(row);
		return sameDay.stream().map(Visit::of).anyMatch(visit::equals);
	}

	/** A row's identity within one file: its external id, else the person or company with the visit. */
	public static String key(LeadImportRow lead) {
		if (lead.externalId() != null) {
			return "id:" + lead.externalId();
		}
		String who = lead.recordType() == LeadRecordType.COMPANY ? "company:" + lower(lead.company())
				: lead.email() != null ? "email:" + lower(lead.email())
						: "name:" + lower(lead.name()) + "|" + lower(lead.company());
		return who + "|" + lead.leadDate() + "|" + Visit.of(lead);
	}

	private static String lower(String value) {
		return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
	}

	/** The upload's choice of how dates such as 05/11/2026 are written. */
	static ImportOption dateOrderOption(DateOrder defaultOrder) {
		return new ImportOption(DATE_ORDER, "Day and month order", Kind.CHOICE, true,
				"How the file writes dates such as 05/11/2026. Dates like 2026-11-05 or 5-Nov-2026 are read either way.",
				defaultOrder.name(),
				List.of(new Choice(DateOrder.DETECT.name(), "Work it out (asks if unclear)"),
						new Choice(DateOrder.DAY_FIRST.name(), "Day first (05/11 is 5 November)"),
						new Choice(DateOrder.MONTH_FIRST.name(), "Month first (05/11 is May 11)")));
	}

	static DateOrder dateOrder(ImportOptions options, DateOrder defaultOrder) {
		String chosen = options.get(DATE_ORDER);
		return chosen == null ? defaultOrder : DateOrder.valueOf(chosen);
	}

	/** Saves the checked rows (inside the import's transaction), each with its code and audit entry. */
	public int commit(List<LeadImportRow> rows, AuthenticatedUser actor) {
		for (LeadImportRow row : rows) {
			LeadService.Links links = leadService.resolveLinks(row.source(), row.emailCampaignId(), row.paidCampaignId(),
					row.contentItemId(), row.leadDate());
			MarketingLead lead = new MarketingLead();
			lead.setLeadType(row.leadType());
			lead.setSourceType(row.source());
			lead.setLeadDate(row.leadDate());
			lead.setReceivedTime(row.receivedTime());
			LeadService.applyContact(lead, row.recordType(), row.name(), row.designation(), row.company(), row.email(),
					row.phone(), row.linkedinUrl(), row.companyWebsite(), row.companyLinkedinUrl(), row.country());
			LeadService.applyCompanyDetails(lead, row.location(), row.industry(), row.companySize(),
					row.companyLocation());
			LeadService.applySourceFields(lead, row.sourceFields());
			LeadService.applyEngagement(lead, row.engagement());
			lead.setStatus(row.status());
			lead.setFollowUpStatus(row.followUpStatus());
			lead.setEmailCampaign(links.email());
			lead.setPaidCampaign(links.paid());
			lead.setContentItem(links.content());
			lead.setOwner(row.ownerId() == null ? null : userRepository.getReferenceById(row.ownerId()));
			lead.setDepartment(row.departmentId() == null ? null : departmentRepository.getReferenceById(row.departmentId()));
			lead.setNotes(LeadService.trimToNull(row.notes()));
			lead.setSalesUpdate(LeadService.trimToNull(row.salesUpdate()));
			MarketingLead saved = leadService.insert(lead, row.origin(), row.externalId(), actor);
			auditService.record(AuditAction.LEAD_CREATED, actor.id(), LeadService.ENTITY, saved.getId(),
					LeadService.createdDetails(saved), null);
		}
		return rows.size();
	}

	// --- reading report cells ----------------------------------------------------------------------------------

	/** The cell's text, or null when blank or a placeholder such as "NA"; too long is reported. */
	public static String text(RowReader row, String column, int maxLength) {
		String value = row.text(column, Integer.MAX_VALUE);
		if (value == null || EMPTY.contains(value.toLowerCase(Locale.ROOT))) {
			return null;
		}
		if (value.length() > maxLength) {
			row.error(column, "Must be at most " + maxLength + " characters");
			return null;
		}
		return value;
	}

	/** An email address, lower-cased. */
	public static String email(RowReader row, String column) {
		String value = text(row, column, 255);
		if (value != null && !EMAIL.matcher(value).matches()) {
			row.error(column, "Must be a valid email address");
			return null;
		}
		return value == null ? null : value.toLowerCase(Locale.ROOT);
	}

	/** An http(s) link; a bare domain such as {@code acme.com} gets {@code https://}. */
	public static String url(RowReader row, String column) {
		String value = text(row, column, 500);
		if (value == null) {
			return null;
		}
		String candidate = value.matches("(?i)^https?://.*") ? value : "https://" + value;
		if (!isWebUrl(candidate)) {
			row.error(column, "Must be a web address (https://…)");
			return null;
		}
		return candidate;
	}

	/** The web addresses in a cell (one per line, or separated by spaces or commas), one per line. */
	public static String urls(RowReader row, String column, int maxLength) {
		String value = text(row, column, Integer.MAX_VALUE);
		return joinUrls(value, row, column, maxLength);
	}

	static String joinUrls(String value, RowReader row, String column, int maxLength) {
		if (value == null) {
			return null;
		}
		List<String> urls = new ArrayList<>();
		for (String token : URL_TOKEN.split(value)) {
			if (!token.isBlank() && isWebUrl(token) && !urls.contains(token)) {
				urls.add(token);
			}
		}
		if (urls.isEmpty()) {
			return null;
		}
		String joined = String.join("\n", urls);
		if (joined.length() > maxLength) {
			row.error(column, "Must be at most " + maxLength + " characters");
			return null;
		}
		return joined;
	}

	/** "First" and "Last" as one name; null when both are blank. */
	public static String fullName(String first, String last) {
		String name = ((first == null ? "" : first) + " " + (last == null ? "" : last)).strip();
		return name.isEmpty() ? null : name;
	}

	static boolean isWebUrl(String value) {
		try {
			URI uri = new URI(value);
			String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
			return (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null && uri.getHost().contains(".");
		}
		catch (URISyntaxException ex) {
			return false;
		}
	}

}
