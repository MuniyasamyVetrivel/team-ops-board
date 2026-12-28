package com.teamops.poc.entity;

import org.hibernate.annotations.SQLRestriction;

import com.teamops.common.audit.AuditRef;
import com.teamops.common.persistence.SoftDeletableEntity;
import com.teamops.common.storage.AttachedFile;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** An image or file on a contact (a business card, a support plan). */
@Getter
@Setter
@Entity
@Table(name = "contact_attachments")
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
public class ContactAttachment extends AttachedFile {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "contact_id", nullable = false)
	private PointOfContact contact;

	@Override
	public AuditRef auditParent() {
		return contact == null ? null : AuditRef.of(PointOfContact.class, contact.getId());
	}

}
