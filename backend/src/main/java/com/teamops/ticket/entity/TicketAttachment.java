package com.teamops.ticket.entity;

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
@Table(name = "ticket_attachments")
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
public class TicketAttachment extends AttachedFile {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "ticket_id", nullable = false)
	private Ticket ticket;

	public static TicketAttachment of(Ticket ticket, StoredFile file, User addedBy) {
		TicketAttachment attachment = new TicketAttachment();
		attachment.setTicket(ticket);
		attachment.setFile(file);
		attachment.setAddedBy(addedBy);
		return attachment;
	}

	@Override
	public AuditRef auditParent() {
		return ticket == null ? null : AuditRef.of(Ticket.class, ticket.getId());
	}

}
