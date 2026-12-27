package com.teamops.task.entity;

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
@Table(name = "task_attachments")
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
public class TaskAttachment extends AttachedFile {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "task_id", nullable = false)
	private Task task;

	public static TaskAttachment of(Task task, StoredFile file, User addedBy) {
		TaskAttachment attachment = new TaskAttachment();
		attachment.setTask(task);
		attachment.setFile(file);
		attachment.setAddedBy(addedBy);
		return attachment;
	}

	@Override
	public AuditRef auditParent() {
		return task == null ? null : AuditRef.of(Task.class, task.getId());
	}

}
