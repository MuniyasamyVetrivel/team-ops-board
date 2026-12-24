package com.teamops.finance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.teamops.common.security.AccessScopeService;
import com.teamops.common.security.AuthenticatedUser;

/** Who sees and changes which department's tools in Tools &amp; Licences. */
class ToolAccessTest {

	private final AccessScopeService scope = mock(AccessScopeService.class);

	private final ToolAccess access = new ToolAccess(scope);

	private static AuthenticatedUser user(String role, Long department, String... permissions) {
		return new AuthenticatedUser(7L, "someone@teamops.local", "Someone", department, Set.of(role),
				Set.of(permissions));
	}

	@Test
	void superAdminsSeeAndChangeEveryDepartmentIncludingToolsWithoutOne() {
		AuthenticatedUser admin = user("SUPER_ADMIN", 1L);
		assertThat(access.visibleDepartments(admin)).isNull();
		assertThat(access.editableDepartments(admin)).isNull();
		assertThat(access.canView(admin, null)).isTrue();
		assertThat(access.canEdit(admin, null)).isTrue();
		assertThat(access.canEdit(admin, 9L)).isTrue();
		assertThat(access.canManage(admin, 9L)).isTrue();
	}

	@Test
	void financeViewersSeeAllButOnlyFinanceEditorsChangeAll() {
		AuthenticatedUser viewer = user("EMPLOYEE", 3L, "FINANCE_VIEW");
		assertThat(access.visibleDepartments(viewer)).isNull();
		// Like every employee, their own department's tools only.
		assertThat(access.canEdit(viewer, 3L)).isTrue();
		assertThat(access.canEdit(viewer, 4L)).isFalse();
		assertThat(access.canManage(viewer, 3L)).isFalse();
		AuthenticatedUser editor = user("EMPLOYEE", 3L, "FINANCE_VIEW", "FINANCE_EDIT");
		assertThat(access.canEdit(editor, 8L)).isTrue();
	}

	@Test
	void employeesAddAndEditTheirOwnDepartmentsToolsButNeitherDeleteNorRevealPasswords() {
		AuthenticatedUser employee = user("EMPLOYEE", 5L);
		assertThat(access.visibleDepartments(employee)).containsExactly(5L);
		assertThat(access.canView(employee, 5L)).isTrue();
		assertThat(access.canView(employee, 6L)).isFalse();
		assertThat(access.canView(employee, null)).isFalse();
		assertThat(access.editableDepartments(employee)).containsExactly(5L);
		assertThat(access.canEdit(employee, 5L)).isTrue();
		assertThat(access.canEdit(employee, 6L)).isFalse();
		assertThat(access.canEdit(employee, null)).isFalse();
		assertThat(access.canManage(employee, 5L)).isFalse();
		assertThat(access.managedDepartments(employee)).isEmpty();
		// managedDepartmentIds always adds the primary department, so it is never asked for non-managers.
		verify(scope, never()).managedDepartmentIds(employee);
	}

	@Test
	void managersSeeAndChangeTheDepartmentsTheyManage() {
		AuthenticatedUser manager = user("DEPARTMENT_MANAGER", 5L);
		when(scope.managedDepartmentIds(manager)).thenReturn(Set.of(5L, 6L));
		assertThat(access.visibleDepartments(manager)).containsExactlyInAnyOrder(5L, 6L);
		assertThat(access.canEdit(manager, 6L)).isTrue();
		assertThat(access.canManage(manager, 6L)).isTrue();
		assertThat(access.canManage(manager, 5L)).isTrue();
		assertThat(access.canEdit(manager, 7L)).isFalse();
		assertThat(access.canManage(manager, 7L)).isFalse();
		assertThat(access.canEdit(manager, null)).isFalse();
		assertThat(access.canView(manager, 7L)).isFalse();
	}

}
