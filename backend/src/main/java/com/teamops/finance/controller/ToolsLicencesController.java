package com.teamops.finance.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.RestController;

import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.web.ClientInfo;
import com.teamops.common.web.PageRequests;
import com.teamops.common.web.PageResponse;
import com.teamops.finance.dto.FinanceDtos.LicenceDto;
import com.teamops.finance.dto.FinanceDtos.RevealedPassword;
import com.teamops.finance.dto.FinanceDtos.SaveLicence;
import com.teamops.finance.entity.BillingCycle;
import com.teamops.finance.entity.BillingRegion;
import com.teamops.finance.entity.LicenceStatus;
import com.teamops.finance.entity.RenewalDecision;
import com.teamops.finance.service.LicenceService.LicenceFilter;
import com.teamops.finance.service.ToolsLicenceService;
import com.teamops.finance.service.ToolsLicenceService.ToolsContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Tools &amp; Licences for every signed-in user: the Finance Tracker's licences of the departments they may see. Everyone
 * adds and edits their own department's tools; managers also delete them and reveal saved passwords
 * ({@code ToolAccess}). Not a department tool, so no module switch applies.
 */
@RestController
@RequestMapping("/api/tools-licences")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class ToolsLicencesController {

	static final Map<String, List<String>> SORTS = Map.of("name", List.of("name", "id"), "department",
			List.of("department.name", "name", "id"), "renewal", List.of("renewalDate", "id"), "cost",
			List.of("cost", "id"), "decision", List.of("renewalDecision", "name", "id"), "updated",
			List.of("updatedAt", "id"));

	private final ToolsLicenceService tools;

	@GetMapping("/context")
	public ToolsContext context(@AuthenticationPrincipal AuthenticatedUser user) {
		return tools.context(user);
	}

	@GetMapping
	public PageResponse<LicenceDto> search(@RequestParam(required = false) String search,
			@RequestParam(required = false) Long departmentId, @RequestParam(required = false) LicenceStatus status,
			@RequestParam(required = false) BillingCycle billingCycle,
			@RequestParam(required = false) BillingRegion billingRegion,
			@RequestParam(required = false) RenewalDecision renewalDecision,
			@RequestParam(required = false) Boolean autoRenewal,
			@RequestParam(required = false) Integer renewalWithinDays, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "25") int size, @RequestParam(required = false) String sort,
			@AuthenticationPrincipal AuthenticatedUser user) {
		return tools.search(filter(search, departmentId, status, billingCycle, billingRegion, renewalDecision,
				autoRenewal, renewalWithinDays), user, PageRequests.of(page, size, sort, SORTS, "name,asc"));
	}

	/** CSV in the licence import's columns; never passwords. */
	@GetMapping("/export")
	public ResponseEntity<byte[]> export(@RequestParam(required = false) String search,
			@RequestParam(required = false) Long departmentId, @RequestParam(required = false) LicenceStatus status,
			@RequestParam(required = false) BillingCycle billingCycle,
			@RequestParam(required = false) BillingRegion billingRegion,
			@RequestParam(required = false) RenewalDecision renewalDecision,
			@RequestParam(required = false) Boolean autoRenewal,
			@RequestParam(required = false) Integer renewalWithinDays,
			@AuthenticationPrincipal AuthenticatedUser user) {
		return FinanceDownloads.csv("tools-and-licences.csv", tools.export(filter(search, departmentId, status,
				billingCycle, billingRegion, renewalDecision, autoRenewal, renewalWithinDays), user));
	}

	@GetMapping("/{id}")
	public LicenceDto get(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser user) {
		return tools.get(id, user);
	}

	@PostMapping
	public ResponseEntity<LicenceDto> create(@Valid @RequestBody SaveLicence request,
			@AuthenticationPrincipal AuthenticatedUser user, HttpServletRequest http) {
		return ResponseEntity.status(HttpStatus.CREATED).body(tools.create(request, user, ClientInfo.from(http)));
	}

	@PutMapping("/{id}")
	public LicenceDto update(@PathVariable Long id, @Valid @RequestBody SaveLicence request,
			@AuthenticationPrincipal AuthenticatedUser user, HttpServletRequest http) {
		return tools.update(id, request, user, ClientInfo.from(http));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser user,
			HttpServletRequest http) {
		tools.delete(id, user, ClientInfo.from(http));
		return ResponseEntity.noContent().build();
	}

	/** The saved login password, for the department's managers; audited and never cached. */
	@PostMapping("/{id}/password")
	public ResponseEntity<RevealedPassword> revealPassword(@PathVariable Long id,
			@AuthenticationPrincipal AuthenticatedUser user, HttpServletRequest http) {
		return ResponseEntity.ok()
			.cacheControl(CacheControl.noStore())
			.body(tools.revealPassword(id, user, ClientInfo.from(http)));
	}

	private static LicenceFilter filter(String search, Long departmentId, LicenceStatus status, BillingCycle billingCycle,
			BillingRegion billingRegion, RenewalDecision renewalDecision, Boolean autoRenewal, Integer renewalWithinDays) {
		return new LicenceFilter(search, null, departmentId, null, status, billingCycle, billingRegion, renewalDecision,
				autoRenewal, renewalWithinDays);
	}

}
