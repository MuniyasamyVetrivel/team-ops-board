package com.teamops.marketing.lead.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.teamops.marketing.lead.entity.LeadOrigin;
import com.teamops.marketing.lead.entity.LeadRecordType;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.lead.entity.MarketingLead;

public interface MarketingLeadRepository extends JpaRepository<MarketingLead, Long>, JpaSpecificationExecutor<MarketingLead> {

	@Override
	@EntityGraph(attributePaths = { "owner", "department", "emailCampaign", "paidCampaign", "contentItem" })
	Page<MarketingLead> findAll(Specification<MarketingLead> spec, Pageable pageable);

	@EntityGraph(attributePaths = { "owner", "department", "emailCampaign", "paidCampaign", "contentItem", "createdBy" })
	Optional<MarketingLead> findDetailedById(Long id);

	boolean existsByEmailCampaignId(Long emailCampaignId);

	boolean existsByPaidCampaignId(Long paidCampaignId);

	boolean existsByPaidCampaignIdAndSourceTypeIn(Long paidCampaignId, Collection<LeadSourceType> sourceTypes);

	boolean existsByContentItemId(Long contentItemId);

	boolean existsByProviderAndExternalId(LeadOrigin provider, String externalId);

	List<MarketingLead> findByEmailIgnoreCaseAndLeadDate(String email, LocalDate leadDate);

	List<MarketingLead> findByEmailIsNullAndNameIgnoreCaseAndLeadDate(String name, LocalDate leadDate);

	List<MarketingLead> findByRecordTypeAndCompanyIgnoreCaseAndLeadDate(LeadRecordType recordType, String company,
			LocalDate leadDate);

	/** The earliest lead date naming this email campaign; null when none. */
	@Query("select min(l.leadDate) from MarketingLead l where l.emailCampaign.id = :id")
	LocalDate findFirstLeadDateForEmailCampaign(@Param("id") Long emailCampaignId);

	/** The earliest lead date naming this content item; null when none. */
	@Query("select min(l.leadDate) from MarketingLead l where l.contentItem.id = :id")
	LocalDate findFirstLeadDateForContent(@Param("id") Long contentItemId);

	/** The earliest lead date naming this paid campaign; null when none. */
	@Query("select min(l.leadDate) from MarketingLead l where l.paidCampaign.id = :id")
	LocalDate findFirstLeadDateForPaidCampaign(@Param("id") Long paidCampaignId);

}
