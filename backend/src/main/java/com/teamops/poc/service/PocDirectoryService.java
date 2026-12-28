package com.teamops.poc.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.core.io.Resource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import com.teamops.common.audit.AuditAction;
import com.teamops.common.audit.AuditChanges;
import com.teamops.common.audit.AuditService;
import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.storage.FileService;
import com.teamops.common.storage.StoredFile;
import com.teamops.common.web.ClientInfo;
import com.teamops.common.web.PageResponse;
import com.teamops.poc.dto.PocDtos.AttachmentDto;
import com.teamops.poc.dto.PocDtos.ContactDto;
import com.teamops.poc.dto.PocDtos.OptionsDto;
import com.teamops.poc.dto.PocDtos.SaveContact;
import com.teamops.poc.entity.ContactAttachment;
import com.teamops.poc.entity.PocType;
import com.teamops.poc.entity.PointOfContact;
import com.teamops.poc.repository.ContactAttachmentRepository;
import com.teamops.poc.repository.PointOfContactRepository;
import com.teamops.recyclebin.service.RecycleBinService;
import com.teamops.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * The POC Directory: contacts at service providers, with images and files. POC_VIEW holders read every contact and
 * POC_EDIT holders change them (checked by the controller). Changes are audited; deletes go to the recycle bin.
 */
@Service
@RequiredArgsConstructor
public class PocDirectoryService {

	public static final String ENTITY = "POINT_OF_CONTACT";

	public static final int MAX_ATTACHMENTS = 20;

	private static final List<String> SEARCHED = List.of("companyName", "serviceName", "category", "accountId",
			"fullName", "designation", "email", "alternateEmail", "phone", "alternatePhone", "country");

	private final PointOfContactRepository repository;

	private final ContactAttachmentRepository attachments;

	private final FileService fileService;

	private final UserRepository userRepository;

	private final AuditService auditService;

	private final RecycleBinService recycleBin;

	public record ContactFilter(String search, String category, PocType pocType) {
	}

	public record Download(String fileName, String contentType, long sizeBytes, Resource content) {
	}

	@Transactional(readOnly = true)
	public PageResponse<ContactDto> search(ContactFilter filter, Pageable pageable) {
		return PageResponse.of(repository.findAll(spec(filter), pageable).map(ContactDto::of));
	}

	@Transactional(readOnly = true)
	public OptionsDto options() {
		return new OptionsDto(repository.findCompanyNames(), repository.findCategories());
	}

	@Transactional(readOnly = true)
	public ContactDto get(Long id) {
		return ContactDto.of(load(id));
	}

	@Transactional
	public ContactDto create(SaveContact request, AuthenticatedUser actor, ClientInfo info) {
		PointOfContact contact = new PointOfContact();
		apply(contact, request);
		PointOfContact saved = repository.saveAndFlush(contact);
		auditService.record(AuditAction.POINT_OF_CONTACT_CREATED, actor.id(), ENTITY, saved.getId(),
				Map.of("company", saved.getCompanyName(), "name", saved.getFullName(), "type", saved.getPocType()),
				info);
		return ContactDto.of(saved);
	}

	@Transactional
	public ContactDto update(Long id, SaveContact request, AuthenticatedUser actor, ClientInfo info) {
		PointOfContact contact = load(id);
		if (request.version() == null || !Objects.equals(contact.getVersion(), request.version())) {
			throw ApiException.conflict("STALE_UPDATE", "Someone else changed this contact just now. Reload and try again.");
		}
		Map<String, Object> before = snapshot(contact);
		apply(contact, request);
		AuditChanges changes = new AuditChanges();
		snapshot(contact).forEach((field, to) -> changes.track(field, before.get(field), to));
		repository.flush();
		if (!changes.isEmpty()) {
			auditService.record(AuditAction.POINT_OF_CONTACT_UPDATED, actor.id(), ENTITY, id, changes.toDetails(), info);
		}
		return ContactDto.of(contact);
	}

	/** Moves the contact to the recycle bin; its attachments stay with it until it is purged. */
	@Transactional
	public void delete(Long id, AuthenticatedUser actor, ClientInfo info) {
		PointOfContact contact = load(id);
		recycleBin.moveToBin(contact, actor);
		auditService.record(AuditAction.POINT_OF_CONTACT_DELETED, actor.id(), ENTITY, id,
				Map.of("company", contact.getCompanyName(), "name", contact.getFullName()), info);
	}

	// --- attachments ------------------------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public List<AttachmentDto> attachments(Long id) {
		load(id);
		return listAttachments(id);
	}

	/** 400 TOO_MANY_ATTACHMENTS beyond {@link #MAX_ATTACHMENTS}. */
	@Transactional
	public List<AttachmentDto> addAttachment(Long id, MultipartFile upload, AuthenticatedUser actor, ClientInfo info) {
		PointOfContact contact = load(id);
		if (attachments.countByContactId(id) >= MAX_ATTACHMENTS) {
			throw ApiException.badRequest("TOO_MANY_ATTACHMENTS",
					"A contact can have at most " + MAX_ATTACHMENTS + " attachments. Remove one first.");
		}
		StoredFile file = fileService.store(upload, actor.id());
		ContactAttachment attachment = new ContactAttachment();
		attachment.setContact(contact);
		attachment.setFile(file);
		attachment.setAddedBy(userRepository.getReferenceById(actor.id()));
		attachments.save(attachment);
		auditService.record(AuditAction.POINT_OF_CONTACT_ATTACHMENT_ADDED, actor.id(), ENTITY, id,
				Map.of("fileId", file.getId(), "fileName", file.getOriginalName()), info);
		return listAttachments(id);
	}

	@Transactional(readOnly = true)
	public Download download(Long id, Long fileId) {
		load(id);
		StoredFile file = loadAttachment(id, fileId).getFile();
		return new Download(file.getOriginalName(), file.getContentType(), file.getSizeBytes(), fileService.content(file));
	}

	@Transactional
	public List<AttachmentDto> removeAttachment(Long id, Long fileId, AuthenticatedUser actor, ClientInfo info) {
		load(id);
		ContactAttachment attachment = loadAttachment(id, fileId);
		recycleBin.moveToBin(attachment, actor);
		auditService.record(AuditAction.POINT_OF_CONTACT_ATTACHMENT_REMOVED, actor.id(), ENTITY, id,
				Map.of("fileId", fileId, "fileName", attachment.getFile().getOriginalName()), info);
		return listAttachments(id);
	}

	// --- helpers ----------------------------------------------------------------------------------------------

	private List<AttachmentDto> listAttachments(Long id) {
		return attachments.findByContactIdOrderByAddedAtAscIdAsc(id).stream().map(AttachmentDto::of).toList();
	}

	private static void apply(PointOfContact c, SaveContact r) {
		c.setCompanyName(r.companyName().trim());
		c.setServiceName(trimToNull(r.serviceName()));
		c.setCategory(trimToNull(r.category()));
		c.setAccountId(trimToNull(r.accountId()));
		c.setFullName(r.fullName().trim());
		c.setDesignation(trimToNull(r.designation()));
		c.setPocType(r.pocType());
		c.setEmail(email(r.email()));
		c.setAlternateEmail(email(r.alternateEmail()));
		c.setPhone(trimToNull(r.phone()));
		c.setAlternatePhone(trimToNull(r.alternatePhone()));
		c.setCountry(trimToNull(r.country()));
		c.setAddress(trimToNull(r.address()));
		c.setNotes(trimToNull(r.notes()));
	}

	private static Map<String, Object> snapshot(PointOfContact c) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("companyName", c.getCompanyName());
		values.put("serviceName", c.getServiceName());
		values.put("category", c.getCategory());
		values.put("accountId", c.getAccountId());
		values.put("fullName", c.getFullName());
		values.put("designation", c.getDesignation());
		values.put("pocType", c.getPocType());
		values.put("email", c.getEmail());
		values.put("alternateEmail", c.getAlternateEmail());
		values.put("phone", c.getPhone());
		values.put("alternatePhone", c.getAlternatePhone());
		values.put("country", c.getCountry());
		values.put("address", c.getAddress());
		values.put("notes", c.getNotes());
		return values;
	}

	private PointOfContact load(Long id) {
		return repository.findById(id)
			.orElseThrow(() -> ApiException.notFound("CONTACT_NOT_FOUND", "Contact not found"));
	}

	private ContactAttachment loadAttachment(Long id, Long fileId) {
		return attachments.findByContactIdAndFileId(id, fileId)
			.orElseThrow(() -> ApiException.notFound("ATTACHMENT_NOT_FOUND", "Attachment not found"));
	}

	private static Specification<PointOfContact> spec(ContactFilter f) {
		Specification<PointOfContact> spec = (root, query, cb) -> cb.conjunction();
		if (StringUtils.hasText(f.search())) {
			String pattern = "%" + f.search().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
				.replace("_", "\\_") + "%";
			spec = spec.and((root, query, cb) -> cb.or(SEARCHED.stream()
				.map(field -> cb.like(cb.lower(root.get(field)), pattern, '\\'))
				.toArray(jakarta.persistence.criteria.Predicate[]::new)));
		}
		if (StringUtils.hasText(f.category())) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("category"), f.category().trim()));
		}
		if (f.pocType() != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("pocType"), f.pocType()));
		}
		return spec;
	}

	private static String trimToNull(String value) {
		return StringUtils.hasText(value) ? value.trim() : null;
	}

	private static String email(String value) {
		String email = trimToNull(value);
		return email == null ? null : email.toLowerCase(Locale.ROOT);
	}

}
