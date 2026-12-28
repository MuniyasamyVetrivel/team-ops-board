package com.teamops.poc.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.teamops.poc.entity.ContactAttachment;

public interface ContactAttachmentRepository extends JpaRepository<ContactAttachment, Long> {

	@EntityGraph(attributePaths = { "file", "addedBy" })
	List<ContactAttachment> findByContactIdOrderByAddedAtAscIdAsc(Long contactId);

	@EntityGraph(attributePaths = "file")
	Optional<ContactAttachment> findByContactIdAndFileId(Long contactId, Long fileId);

	long countByContactId(Long contactId);

}
