package com.teamops.vendor.entity;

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

/** A file on a contract (the signed contract, an order form, a renewal quote). */
@Getter
@Setter
@Entity
@Table(name = "vendor_contract_documents")
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
public class VendorContractDocument extends AttachedFile {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "contract_id", nullable = false)
	private VendorContract contract;

	@Override
	public AuditRef auditParent() {
		return contract == null ? null : AuditRef.of(VendorContract.class, contract.getId());
	}

}
