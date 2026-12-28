package com.teamops.poc.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import com.teamops.common.persistence.SoftDeletableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

/** A person to call at a service provider. A provider may have many, so nothing here is unique. */
@Getter
@Setter
@Entity
@SQLRestriction(SoftDeletableEntity.NOT_DELETED)
@Table(name = "points_of_contact")
public class PointOfContact extends SoftDeletableEntity {

	@Column(name = "company_name", nullable = false, length = 200)
	private String companyName;

	/** The tool, item or service the company provides. */
	@Column(name = "service_name", length = 200)
	private String serviceName;

	@Column(name = "category", length = 100)
	private String category;

	/** Our customer or account ID with the provider. */
	@Column(name = "account_id", length = 100)
	private String accountId;

	@Column(name = "full_name", nullable = false, length = 150)
	private String fullName;

	@Column(name = "designation", length = 150)
	private String designation;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "poc_type", nullable = false, length = 32)
	private PocType pocType;

	@Column(name = "email", length = 254)
	private String email;

	@Column(name = "alternate_email", length = 254)
	private String alternateEmail;

	@Column(name = "phone", length = 50)
	private String phone;

	@Column(name = "alternate_phone", length = 50)
	private String alternatePhone;

	@Column(name = "country", length = 100)
	private String country;

	@Column(name = "address", length = 500)
	private String address;

	@Column(name = "notes", columnDefinition = "text")
	private String notes;

	@Version
	@Column(name = "version", nullable = false)
	private Integer version;

}
