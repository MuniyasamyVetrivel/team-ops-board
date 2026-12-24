package com.teamops.finance.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.teamops.common.config.BusinessCalendar;
import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.web.ClientInfo;
import com.teamops.common.web.PageResponse;
import com.teamops.department.dto.DepartmentSummary;
import com.teamops.department.entity.DepartmentStatus;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.finance.FinanceModule;
import com.teamops.finance.dto.FinanceDtos.LicenceDto;
import com.teamops.finance.dto.FinanceDtos.RevealedPassword;
import com.teamops.finance.dto.FinanceDtos.SaveLicence;
import com.teamops.finance.service.LicenceService.LicenceFilter;

import lombok.RequiredArgsConstructor;

/**
 * Tools &amp; Licences for every department: the Finance Tracker's licences ({@link LicenceService}), each person
 * seeing and changing the departments {@link ToolAccess} allows. A tool here always has a department. A licence the
 * viewer may not see is 404, as if it did not exist; one they see but may not change, delete or read the password of
 * is 403.
 */
@Service
@RequiredArgsConstructor
public class ToolsLicenceService {

	private final LicenceService licences;

	private final ToolAccess access;

	private final DepartmentRepository departments;

	private final FinanceCurrencies currencies;

	private final ToolSecrets secrets;

	private final BusinessCalendar calendar;

	/**
	 * What the page and its form start from.
	 * @param departments the departments the viewer may add tools to (active ones), by name
	 * @param seesAllDepartments whether the list covers every department
	 * @param passwordsAvailable false while the server has no TOOLS_SECRET_KEY
	 */
	public record ToolsContext(String today, String baseCurrency, String defaultCurrency, List<String> currencies,
			List<DepartmentSummary> departments, boolean canCreate, boolean seesAllDepartments,
			boolean passwordsAvailable) {
	}

	@Transactional(readOnly = true)
	public ToolsContext context(AuthenticatedUser user) {
		Set<Long> editable = access.editableDepartments(user);
		List<DepartmentSummary> choices = departments.findAllByOrderByNameAsc()
			.stream()
			.filter(d -> d.getStatus() == DepartmentStatus.ACTIVE)
			.filter(d -> editable == null || editable.contains(d.getId()))
			.map(DepartmentSummary::of)
			.toList();
		return new ToolsContext(calendar.today().toString(), FinanceModule.BASE_CURRENCY, currencies.defaultCurrency(),
				currencies.options(), choices, !choices.isEmpty(), access.seesAll(user), secrets.available());
	}

	@Transactional(readOnly = true)
	public PageResponse<LicenceDto> search(LicenceFilter filter, AuthenticatedUser user, Pageable pageable) {
		PageResponse<LicenceDto> page = licences.search(scoped(filter, user), pageable);
		return new PageResponse<>(page.content().stream().map(l -> withAccess(l, user)).toList(), page.page(),
				page.size(), page.totalElements(), page.totalPages());
	}

	@Transactional(readOnly = true)
	public byte[] export(LicenceFilter filter, AuthenticatedUser user) {
		return licences.export(scoped(filter, user));
	}

	@Transactional(readOnly = true)
	public LicenceDto get(Long id, AuthenticatedUser user) {
		visibleDepartment(id, user);
		return withAccess(licences.get(id), user);
	}

	@Transactional
	public LicenceDto create(SaveLicence request, AuthenticatedUser user, ClientInfo info) {
		requireEditable(request.departmentId(), user);
		return withAccess(licences.create(request, user, info), user);
	}

	@Transactional
	public LicenceDto update(Long id, SaveLicence request, AuthenticatedUser user, ClientInfo info) {
		requireCanChange(visibleDepartment(id, user), user);
		requireEditable(request.departmentId(), user);
		return withAccess(licences.update(id, request, user, info), user);
	}

	/** The department's managers only. */
	@Transactional
	public void delete(Long id, AuthenticatedUser user, ClientInfo info) {
		requireCanManage(visibleDepartment(id, user), user);
		licences.delete(id, user, info);
	}

	/** The department's managers only (employees may set or replace a password, not read it); audited. */
	@Transactional(readOnly = true)
	public RevealedPassword revealPassword(Long id, AuthenticatedUser user, ClientInfo info) {
		requireCanManage(visibleDepartment(id, user), user);
		return licences.revealPassword(id, user, info);
	}

	/** The filter narrowed to the departments the viewer sees (an unseen department filters to nothing). */
	private LicenceFilter scoped(LicenceFilter f, AuthenticatedUser user) {
		Set<Long> visible = access.visibleDepartments(user);
		if (visible == null) {
			return f;
		}
		Set<Long> ids = new HashSet<>(visible);
		if (f.departmentId() != null) {
			ids.retainAll(Set.of(f.departmentId()));
		}
		return new LicenceFilter(f.search(), f.vendorId(), null, ids, f.status(), f.billingCycle(), f.billingRegion(),
				f.renewalDecision(), f.autoRenewal(), f.renewalWithinDays());
	}

	/** The licence's department; 404 LICENCE_NOT_FOUND when it doesn't exist or the viewer may not see it. */
	private Long visibleDepartment(Long id, AuthenticatedUser user) {
		Long departmentId = licences.departmentOf(id);
		if (!access.canView(user, departmentId)) {
			throw ApiException.notFound("LICENCE_NOT_FOUND", "Tool or licence not found");
		}
		return departmentId;
	}

	/** May edit a tool where it is now (an older tool may have no department; only all-department editors can). */
	private void requireCanChange(Long departmentId, AuthenticatedUser user) {
		if (!access.canEdit(user, departmentId)) {
			throw ApiException.forbidden("TOOL_EDIT_FORBIDDEN", "Only the department's own people can change its tools");
		}
	}

	private void requireCanManage(Long departmentId, AuthenticatedUser user) {
		if (!access.canManage(user, departmentId)) {
			throw ApiException.forbidden("TOOL_MANAGE_FORBIDDEN",
					"Only the department's managers can delete its tools and reveal saved passwords");
		}
	}

	/** May put a tool in this department, which is required. */
	private void requireEditable(Long departmentId, AuthenticatedUser user) {
		if (departmentId == null) {
			throw ApiException.badRequest("DEPARTMENT_REQUIRED", "Choose the department that uses this tool");
		}
		if (!access.canEdit(user, departmentId)) {
			throw ApiException.forbidden("TOOL_EDIT_FORBIDDEN", "You can add tools only to your own department"
					+ " or a department you manage");
		}
	}

	private LicenceDto withAccess(LicenceDto licence, AuthenticatedUser user) {
		Long departmentId = licence.department() == null ? null : licence.department().id();
		return licence.withAccess(access.canEdit(user, departmentId), access.canManage(user, departmentId));
	}

}
