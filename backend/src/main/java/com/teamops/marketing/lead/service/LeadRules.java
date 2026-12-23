package com.teamops.marketing.lead.service;

import java.time.LocalDate;
import java.util.Optional;

import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.repository.LeadQuery.LinkKind;

/**
 * Which campaign or content a lead of each source may name (brief sections 43–44): an email campaign lead its email
 * campaign, a LinkedIn campaign, LinkedIn lead form or paid lead its paid campaign, a website content download or blog
 * lead the content item. Other sources have no link.
 */
public final class LeadRules {

	private LeadRules() {
	}

	/** The kind of link a source takes, if any. */
	public static Optional<LinkKind> linkFor(LeadSourceType source) {
		return Optional.ofNullable(switch (source) {
			case EMAIL_CAMPAIGN -> LinkKind.EMAIL_CAMPAIGN;
			case LINKEDIN_CAMPAIGN, LINKEDIN_LEAD_FORM_SUBMISSION, PAID_CAMPAIGN -> LinkKind.PAID_CAMPAIGN;
			case WEBSITE_CONTENT_DOWNLOAD, BLOG -> LinkKind.CONTENT;
			default -> null;
		});
	}

	public static boolean accepts(LeadSourceType source, LinkKind kind) {
		return linkFor(source).filter(kind::equals).isPresent();
	}

	/** A lead cannot come in before the campaign was sent, started or the content was published. */
	public static boolean before(LocalDate leadDate, LocalDate linkDate) {
		return linkDate != null && leadDate.isBefore(linkDate);
	}

}
