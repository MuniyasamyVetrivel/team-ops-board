package com.teamops.knowledge.entity;

import org.hibernate.annotations.SQLRestriction;

import com.teamops.common.audit.AuditRef;
import com.teamops.common.persistence.SoftDeletableEntity;
import com.teamops.common.storage.AttachedFile;
import com.teamops.common.storage.StoredFile;
import com.teamops.user.entity.User;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "article_attachments")
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
public class ArticleAttachment extends AttachedFile {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "article_id", nullable = false)
	private KnowledgeArticle article;

	public static ArticleAttachment of(KnowledgeArticle article, StoredFile file, User addedBy) {
		ArticleAttachment attachment = new ArticleAttachment();
		attachment.setArticle(article);
		attachment.setFile(file);
		attachment.setAddedBy(addedBy);
		return attachment;
	}

	@Override
	public AuditRef auditParent() {
		return article == null ? null : AuditRef.of(KnowledgeArticle.class, article.getId());
	}

}
