package com.teamops.common.storage;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import com.teamops.common.audit.AuditedChild;
import com.teamops.common.persistence.SoftDeletableEntity;
import com.teamops.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/**
 * A stored file attached to a record: which file, who added it and when. Subclasses add the record. Removing one moves
 * it to the recycle bin; the stored file stays until the permanent delete (see {@code ChildRecycleHandler}).
 */
@Getter
@Setter
@MappedSuperclass
public abstract class AttachedFile extends SoftDeletableEntity implements AuditedChild {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "file_id", nullable = false)
	private StoredFile file;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "added_by")
	private User addedBy;

	@CreationTimestamp
	@Column(name = "added_at", nullable = false, updatable = false)
	private Instant addedAt;

}
