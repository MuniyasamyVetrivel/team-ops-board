package com.teamops.poc.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.web.ClientInfo;
import com.teamops.common.web.PageRequests;
import com.teamops.common.web.PageResponse;
import com.teamops.poc.dto.PocDtos.AccessEntry;
import com.teamops.poc.dto.PocDtos.AttachmentDto;
import com.teamops.poc.dto.PocDtos.ContactDto;
import com.teamops.poc.dto.PocDtos.OptionsDto;
import com.teamops.poc.dto.PocDtos.SaveContact;
import com.teamops.poc.dto.PocDtos.SetAccess;
import com.teamops.poc.entity.PocType;
import com.teamops.poc.service.PocAccessService;
import com.teamops.poc.service.PocDirectoryService;
import com.teamops.poc.service.PocDirectoryService.ContactFilter;
import com.teamops.poc.service.PocDirectoryService.Download;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * The POC Directory. POC_VIEW reads and downloads, POC_EDIT (with POC_VIEW) changes; both are the Super Admin's alone
 * until they give them to someone through {@code /access}.
 */
@RestController
@RequestMapping("/api/poc-directory")
@PreAuthorize("hasAuthority('POC_VIEW')")
@RequiredArgsConstructor
public class PocDirectoryController {

	private static final String EDIT = "hasAuthority('POC_VIEW') and hasAuthority('POC_EDIT')";

	private static final String ADMIN = "hasRole('SUPER_ADMIN')";

	static final Map<String, List<String>> SORTS = Map.of("company", List.of("companyName", "fullName", "id"), "name",
			List.of("fullName", "id"), "category", List.of("category", "companyName", "id"), "type",
			List.of("pocType", "companyName", "id"), "updated", List.of("updatedAt", "id"));

	private final PocDirectoryService directory;

	private final PocAccessService access;

	@GetMapping
	public PageResponse<ContactDto> search(@RequestParam(required = false) String search,
			@RequestParam(required = false) String category, @RequestParam(required = false) PocType pocType,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
			@RequestParam(required = false) String sort) {
		return directory.search(new ContactFilter(search, category, pocType),
				PageRequests.of(page, size, sort, SORTS, "company,asc"));
	}

	@GetMapping("/options")
	public OptionsDto options() {
		return directory.options();
	}

	@GetMapping("/{id}")
	public ContactDto get(@PathVariable Long id) {
		return directory.get(id);
	}

	@PostMapping
	@PreAuthorize(EDIT)
	public ResponseEntity<ContactDto> create(@Valid @RequestBody SaveContact request,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return ResponseEntity.status(HttpStatus.CREATED).body(directory.create(request, actor, ClientInfo.from(http)));
	}

	@PutMapping("/{id}")
	@PreAuthorize(EDIT)
	public ContactDto update(@PathVariable Long id, @Valid @RequestBody SaveContact request,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return directory.update(id, request, actor, ClientInfo.from(http));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize(EDIT)
	public ResponseEntity<Void> delete(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser actor,
			HttpServletRequest http) {
		directory.delete(id, actor, ClientInfo.from(http));
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/{id}/attachments")
	public List<AttachmentDto> attachments(@PathVariable Long id) {
		return directory.attachments(id);
	}

	@PostMapping(path = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize(EDIT)
	public List<AttachmentDto> addAttachment(@PathVariable Long id, @RequestPart("file") MultipartFile file,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return directory.addAttachment(id, file, actor, ClientInfo.from(http));
	}

	/** Always served as a download. */
	@GetMapping("/{id}/attachments/{fileId}")
	public ResponseEntity<Resource> download(@PathVariable Long id, @PathVariable Long fileId) {
		Download download = directory.download(id, fileId);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(download.contentType()))
			.contentLength(download.sizeBytes())
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(download.fileName(), StandardCharsets.UTF_8).build().toString())
			.header("X-Content-Type-Options", "nosniff")
			.body(download.content());
	}

	@DeleteMapping("/{id}/attachments/{fileId}")
	@PreAuthorize(EDIT)
	public List<AttachmentDto> removeAttachment(@PathVariable Long id, @PathVariable Long fileId,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return directory.removeAttachment(id, fileId, actor, ClientInfo.from(http));
	}

	// --- who may view and edit --------------------------------------------------------------------------------

	@GetMapping("/access")
	@PreAuthorize(ADMIN)
	public List<AccessEntry> access() {
		return access.list();
	}

	@PutMapping("/access/{userId}")
	@PreAuthorize(ADMIN)
	public AccessEntry setAccess(@PathVariable Long userId, @Valid @RequestBody SetAccess request,
			@AuthenticationPrincipal AuthenticatedUser actor, HttpServletRequest http) {
		return access.set(userId, request.level(), actor, ClientInfo.from(http));
	}

}
