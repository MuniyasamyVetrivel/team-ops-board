package com.teamops.marketing.content.entity;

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

/** A file attached to a content item (brief section 64). */
@Getter
@Setter
@Entity
@Table(name = "content_item_attachments")
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
public class ContentAttachment extends AttachedFile {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "content_item_id", nullable = false)
	private ContentItem contentItem;

	public static ContentAttachment of(ContentItem item, StoredFile file, User addedBy) {
		ContentAttachment attachment = new ContentAttachment();
		attachment.setContentItem(item);
		attachment.setFile(file);
		attachment.setAddedBy(addedBy);
		return attachment;
	}

	@Override
	public AuditRef auditParent() {
		return contentItem == null ? null : AuditRef.of(ContentItem.class, contentItem.getId());
	}

}
