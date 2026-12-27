package com.teamops.marketing.lead.repository;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.teamops.marketing.common.LeadSource;
import com.teamops.marketing.common.MarketingPeriod;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.LeadStatus;

import lombok.RequiredArgsConstructor;

/** Lead counts from grouped queries: per month and source, per status, and per linked campaign or content. */
@Repository
@RequiredArgsConstructor
public class LeadQuery {

	private final NamedParameterJdbcTemplate jdbc;

	/** What brought leads in: an email campaign, a paid campaign or a content item. */
	public enum LinkKind {
		EMAIL_CAMPAIGN, PAID_CAMPAIGN, CONTENT
	}

	/** Leads of one campaign or content item in a period. */
	public record LinkCount(LinkKind kind, Long id, String name, long leads) {
	}

	/**
	 * Lead counts per month and channel from {@code from} to {@code to}, optionally for one owner or one channel. The
	 * query groups by detailed source and folds each into its channel. Only counted leads (prospective, not spam).
	 */
	public Map<MarketingPeriod, Map<LeadSource, Long>> monthly(MarketingPeriod from, MarketingPeriod to, Long ownerId,
			LeadSource source) {
		MapSqlParameterSource params = range(from, to, ownerId);
		String where = filters(ownerId) + COUNTED;
		if (source != null) {
			where += " and l.source_type in (:sourceTypes)";
			params.addValue("sourceTypes", LeadSourceType.of(source).stream().map(Enum::name).toList());
		}
		Map<MarketingPeriod, Map<LeadSource, Long>> counts = new HashMap<>();
		jdbc.query("select year(l.lead_date) as y, month(l.lead_date) as m, l.source_type, count(*) as leads"
				+ " from marketing_leads l where " + where
				+ " group by year(l.lead_date), month(l.lead_date), l.source_type", params, rs -> {
					counts.computeIfAbsent(new MarketingPeriod(rs.getInt("m"), rs.getInt("y")),
							p -> new EnumMap<>(LeadSource.class))
						.merge(LeadSourceType.valueOf(rs.getString("source_type")).channel(), rs.getLong("leads"),
								Long::sum);
				});
		return counts;
	}

	/** Prospective leads per status from {@code from} to {@code to}, spam included. */
	public Map<LeadStatus, Long> byStatus(MarketingPeriod from, MarketingPeriod to, Long ownerId) {
		Map<LeadStatus, Long> counts = new EnumMap<>(LeadStatus.class);
		jdbc.query("select l.status, count(*) as leads from marketing_leads l where " + filters(ownerId) + PROSPECTIVE
				+ " group by l.status", range(from, to, ownerId), rs -> {
					counts.put(LeadStatus.valueOf(rs.getString("status")), rs.getLong("leads"));
				});
		return counts;
	}

	/** The campaigns and content that brought in the most leads from {@code from} to {@code to}, most first. */
	public List<LinkCount> topLinks(MarketingPeriod from, MarketingPeriod to, Long ownerId, int limit) {
		MapSqlParameterSource params = range(from, to, ownerId).addValue("limit", limit);
		List<LinkCount> links = new ArrayList<>();
		jdbc.query("""
				select x.kind, x.id, x.name, x.leads from (
				  select 'EMAIL_CAMPAIGN' as kind, e.id, e.name, count(*) as leads from marketing_leads l
				    join email_campaigns e on e.id = l.email_campaign_id where %1$s group by e.id, e.name
				  union all
				  select 'PAID_CAMPAIGN', p.id, p.name, count(*) from marketing_leads l
				    join paid_campaigns p on p.id = l.paid_campaign_id where %1$s group by p.id, p.name
				  union all
				  select 'CONTENT', c.id, c.title, count(*) from marketing_leads l
				    join content_items c on c.id = l.content_item_id where %1$s group by c.id, c.title
				) x order by x.leads desc, x.name limit :limit
				""".formatted(filters(ownerId) + COUNTED), params, rs -> {
			links.add(new LinkCount(LinkKind.valueOf(rs.getString("kind")), rs.getLong("id"), rs.getString("name"),
					rs.getLong("leads")));
		});
		return links;
	}

	/** Only prospective leads are sales leads; promotional and job enquiries count nowhere. */
	public static final String PROSPECTIVE = " and l.lead_type = 'PROSPECTIVE'";

	/**
	 * The leads that count ({@code MarketingLead.counted()}): prospective, and not spam. Spam records are kept but
	 * count nowhere except the per-status figures.
	 */
	public static final String COUNTED = PROSPECTIVE + " and l.status <> 'SPAM'";

	private static MapSqlParameterSource range(MarketingPeriod from, MarketingPeriod to, Long ownerId) {
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("from", from.firstDay())
			.addValue("to", to.lastDay());
		if (ownerId != null) {
			params.addValue("ownerId", ownerId);
		}
		return params;
	}

	/** By lead date (an index range scan), optionally for one owner. */
	private static String filters(Long ownerId) {
		return "l.deleted_at is null and l.lead_date between :from and :to"
				+ (ownerId == null ? "" : " and l.owner_id = :ownerId");
	}

}
