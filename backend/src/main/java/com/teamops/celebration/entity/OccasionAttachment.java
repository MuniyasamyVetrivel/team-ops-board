package com.teamops.celebration.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import com.teamops.common.audit.AuditRef;
import com.teamops.common.persistence.SoftDeletableEntity;
import com.teamops.common.storage.AttachedFile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A creative on an important day or an attachment on an event. */
@Getter
@Setter
@Entity
@Table(name = "occasion_attachments")
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
public class OccasionAttachment extends AttachedFile {

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "subject_type", nullable = false, length = 32)
	private OccasionKind subjectType;

	@Column(name = "subject_id", nullable = false)
	private Long subjectId;

	@Override
	public AuditRef auditParent() {
		return OccasionSubjects.of(subjectType, subjectId);
	}

}
