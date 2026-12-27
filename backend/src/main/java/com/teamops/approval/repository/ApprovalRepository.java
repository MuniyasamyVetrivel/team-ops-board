package com.teamops.approval.repository;

import java.time.LocalDate;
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

import com.teamops.approval.entity.Approval;
import com.teamops.approval.entity.ApprovalStatus;

public interface ApprovalRepository extends JpaRepository<Approval, Long>, JpaSpecificationExecutor<Approval> {

	/** Paged search; steps are batch-loaded for the page (default_batch_fetch_size). */
	@Override
	@EntityGraph(attributePaths = { "type", "requester", "department" })
	Page<Approval> findAll(Specification<Approval> spec, Pageable pageable);

	@EntityGraph(attributePaths = { "type", "requester", "department" })
	Optional<Approval> findDetailedById(Long id);

	/** Requests in the status whose due date is on or before {@code until} (deadline reminders). */
	@Query("select a from Approval a left join fetch a.requester where a.status = :status and a.dueDate <= :until "
			+ "order by a.dueDate, a.id")
	List<Approval> findDueBy(@Param("status") ApprovalStatus status, @Param("until") LocalDate until);

	/** Bounded list (calendar due dates). */
	@EntityGraph(attributePaths = { "type", "requester", "department" })
	List<Approval> findAll(Specification<Approval> spec);

}
