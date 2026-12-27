package com.teamops.ticket.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.teamops.ticket.entity.TicketAttachment;

public interface TicketAttachmentRepository extends JpaRepository<TicketAttachment, Long> {

	@EntityGraph(attributePaths = { "file", "addedBy" })
	List<TicketAttachment> findByTicketIdOrderByAddedAtAsc(Long ticketId);

	@EntityGraph(attributePaths = "file")
	Optional<TicketAttachment> findByTicketIdAndFileId(Long ticketId, Long fileId);

}
