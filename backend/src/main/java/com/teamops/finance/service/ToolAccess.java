package com.teamops.finance.service;

import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.teamops.common.security.AccessScopeService;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.user.entity.PermissionCodes;
import com.teamops.user.entity.RoleCodes;

import lombok.RequiredArgsConstructor;

/**
 * Who sees and changes which department's tools in Tools &amp; Licences:
 * <ul>
 * <li>Super Admins and FINANCE_VIEW holders see every department's tools (and tools without a department); Super
 * Admins and FINANCE_EDIT holders change them all.</li>
 * <li>Everyone else sees, adds and edits their primary department's tools; department managers also see and change
 * the tools of the departments they manage ({@link AccessScopeService}).</li>
 * <li>Deleting a tool and revealing its saved password ({@link #canManage}) stay with the managers and all-department
 * editors.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class ToolAccess {

	private final AccessScopeService accessScope;

	public boolean seesAll(AuthenticatedUser user) {
		return user.isSuperAdmin() || user.hasPermission(PermissionCodes.FINANCE_VIEW);
	}

	public boolean editsAll(AuthenticatedUser user) {
		return user.isSuperAdmin() || user.hasPermission(PermissionCodes.FINANCE_EDIT);
	}

	/** The departments whose tools the user sees; null for every department. */
	public Set<Long> visibleDepartments(AuthenticatedUser user) {
		if (seesAll(user)) {
			return null;
		}
		Set<Long> ids = new HashSet<>();
		ids.add(user.departmentId());
		ids.addAll(managed(user));
		return ids;
	}

	/** The departments whose tools the user may add or edit (their own and the managed ones); null for every department. */
	public Set<Long> editableDepartments(AuthenticatedUser user) {
		if (editsAll(user)) {
			return null;
		}
		Set<Long> ids = new HashSet<>(managed(user));
		if (user.departmentId() != null) {
			ids.add(user.departmentId());
		}
		return ids;
	}

	/** The departments whose tools the user may delete and whose passwords they may reveal; null for every department. */
	public Set<Long> managedDepartments(AuthenticatedUser user) {
		return editsAll(user) ? null : managed(user);
	}

	public boolean canView(AuthenticatedUser user, Long departmentId) {
		Set<Long> visible = visibleDepartments(user);
		return visible == null || (departmentId != null && visible.contains(departmentId));
	}

	/** Add a tool to the department, or edit one of its tools (its password may be set or replaced, not read). */
	public boolean canEdit(AuthenticatedUser user, Long departmentId) {
		return covers(editableDepartments(user), departmentId);
	}

	/** Delete the department's tools and reveal their saved passwords. */
	public boolean canManage(AuthenticatedUser user, Long departmentId) {
		return covers(managedDepartments(user), departmentId);
	}

	private static boolean covers(Set<Long> departments, Long departmentId) {
		return departments == null || (departmentId != null && departments.contains(departmentId));
	}

	private Set<Long> managed(AuthenticatedUser user) {
		return user.hasRole(RoleCodes.DEPARTMENT_MANAGER) ? accessScope.managedDepartmentIds(user) : Set.of();
	}

}
