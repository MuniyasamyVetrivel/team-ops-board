package com.teamops.marketing.lead.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.teamops.common.audit.AuditAction;
import com.teamops.common.audit.AuditService;
import com.teamops.common.csv.RowReader;
import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.MarketingLead;
import com.teamops.marketing.lead.repository.MarketingLeadRepository;
import com.teamops.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * What the lead imports share: the checks a row must pass (the same rules as a lead entered by hand, and no lead
 * already recorded), the identity that spots a repeated row, and saving. Each importer reads its own columns into a
 * {@link LeadImportRow} and names the columns to report problems on.
 */
@Component
@RequiredArgsConstructor
public class LeadImports {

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
	 * in the future, and no lead with the same external id, the same email on
	 * the same date (individuals) or the same company on the same date (company-only leads).
	 */
	public void check(RowReader row, LeadImportRow lead, Columns columns, AuthenticatedUser actor) {
		try {
			leadService.requireIdentity(lead.recordType(), lead.name(), lead.company());
		}
		catch (ApiException ex) {
			row.error(lead.recordType() == LeadRecordType.COMPANY ? columns.company() : columns.name(), ex.getMessage());
		}
		try {
			// Bulk uploads backfill history, so any past month takes new leads; only hand edits are month-locked.
			leadService.requireCountable(lead.leadDate(), false, actor);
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
		else if (lead.recordType() == LeadRecordType.INDIVIDUAL && lead.email() != null
				&& leadRepository.existsByEmailIgnoreCaseAndLeadDate(lead.email(), lead.leadDate())) {
			row.error(columns.email(), "A lead with this email is already recorded on " + lead.leadDate());
		}
		else if (lead.recordType() == LeadRecordType.COMPANY && leadRepository
			.existsByRecordTypeAndCompanyIgnoreCaseAndLeadDate(LeadRecordType.COMPANY, lead.company(), lead.leadDate())) {
			row.error(columns.company(), "This company is already recorded as a lead on " + lead.leadDate());
		}
	}

	/** A row's identity within one file: its external id, else its email, company or name on its date. */
	public static String key(LeadImportRow lead) {
		if (lead.externalId() != null) {
			return "id:" + lead.externalId();
		}
		if (lead.recordType() == LeadRecordType.COMPANY) {
			return "company:" + lead.company().toLowerCase(Locale.ROOT) + "|" + lead.leadDate();
		}
		return lead.email() != null ? "email:" + lead.email().toLowerCase(Locale.ROOT) + "|" + lead.leadDate()
				: "name:" + lead.name().toLowerCase(Locale.ROOT) + "|" + lead.leadDate();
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
