package com.teamops.knowledge.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.teamops.knowledge.entity.ArticleAttachment;

public interface ArticleAttachmentRepository extends JpaRepository<ArticleAttachment, Long> {

	@EntityGraph(attributePaths = { "file", "addedBy" })
	List<ArticleAttachment> findByArticleIdOrderByAddedAtAsc(Long articleId);

	@EntityGraph(attributePaths = "file")
	Optional<ArticleAttachment> findByArticleIdAndFileId(Long articleId, Long fileId);

}
