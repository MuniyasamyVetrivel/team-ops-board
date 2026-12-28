package com.teamops.poc.dto;

import java.time.Instant;
import java.util.List;

import com.teamops.poc.entity.ContactAttachment;
import com.teamops.poc.entity.PocType;
import com.teamops.poc.entity.PointOfContact;
import com.teamops.user.dto.UserSummary;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** API records for the POC Directory. */
public final class PocDtos {

	private PocDtos() {
	}

	public record ContactDto(Long id, String companyName, String serviceName, String category, String accountId,
			String fullName, String designation, PocType pocType, String email, String alternateEmail, String phone,
			String alternatePhone, String country, String address, String notes, Integer version, Instant createdAt,
			Instant updatedAt) {

		public static ContactDto of(PointOfContact c) {
			return new ContactDto(c.getId(), c.getCompanyName(), c.getServiceName(), c.getCategory(), c.getAccountId(),
					c.getFullName(), c.getDesignation(), c.getPocType(), c.getEmail(), c.getAlternateEmail(),
					c.getPhone(), c.getAlternatePhone(), c.getCountry(), c.getAddress(), c.getNotes(), c.getVersion(),
					c.getCreatedAt(), c.getUpdatedAt());
		}

	}

	/** @param version required on an update (409 STALE_UPDATE when it is not the current one) */
	public record SaveContact(@NotBlank @Size(max = 200) String companyName, @Size(max = 200) String serviceName,
			@Size(max = 100) String category, @Size(max = 100) String accountId,
			@NotBlank @Size(max = 150) String fullName, @Size(max = 150) String designation,
			@NotNull(message = "Choose the POC type") PocType pocType, @Email @Size(max = 254) String email,
			@Email @Size(max = 254) String alternateEmail, @Size(max = 50) String phone,
			@Size(max = 50) String alternatePhone, @Size(max = 100) String country, @Size(max = 500) String address,
			@Size(max = 5000) String notes, Integer version) {
	}

	/** Companies and categories already used, to pick from (and so spell the same way). */
	public record OptionsDto(List<String> companies, List<String> categories) {
	}

	public record AttachmentDto(Long id, Long fileId, String fileName, String contentType, long sizeBytes,
			UserSummary addedBy, Instant addedAt) {

		public static AttachmentDto of(ContactAttachment a) {
			return new AttachmentDto(a.getId(), a.getFile().getId(), a.getFile().getOriginalName(),
					a.getFile().getContentType(), a.getFile().getSizeBytes(), UserSummary.of(a.getAddedBy()),
					a.getAddedAt());
		}

	}

	public enum AccessLevel {

		NONE, VIEW, EDIT

	}

	/**
	 * Who may open the directory.
	 * @param level what the person can do
	 * @param inherited the part that comes from their role or department, which a grant here cannot take away
	 * @param superAdmin always has full access
	 */
	public record AccessEntry(UserSummary user, AccessLevel level, AccessLevel inherited, boolean superAdmin) {
	}

	public record SetAccess(@NotNull AccessLevel level) {
	}

}
