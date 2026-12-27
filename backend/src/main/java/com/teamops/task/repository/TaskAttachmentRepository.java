package com.teamops.task.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.teamops.task.entity.TaskAttachment;

public interface TaskAttachmentRepository extends JpaRepository<TaskAttachment, Long> {

	@EntityGraph(attributePaths = { "file", "addedBy" })
	List<TaskAttachment> findByTaskIdOrderByAddedAtAsc(Long taskId);

	@EntityGraph(attributePaths = "file")
	Optional<TaskAttachment> findByTaskIdAndFileId(Long taskId, Long fileId);

}
