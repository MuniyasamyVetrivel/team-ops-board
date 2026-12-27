package com.teamops.module.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.teamops.common.security.AccessScopeService;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.department.entity.DepartmentStatus;
import com.teamops.department.repository.DepartmentMemberRepository;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.module.dto.ModuleDtos.DepartmentSpace;
import com.teamops.module.dto.ModuleDtos.Tool;
import com.teamops.module.repository.DepartmentModuleRepository;

import lombok.RequiredArgsConstructor;

/**
 * The department sections of the sidebar: every active department for the Super Admin, otherwise the user's primary
 * department, the ones they are a member of and, for a department manager, the ones they manage. A section only
 * filters the shared pages; what each page shows is still decided by that page's own access rules.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DepartmentSpaceService {

	private final DepartmentRepository departments;

	private final DepartmentMemberRepository departmentMembers;

	private final DepartmentModuleRepository departmentModules;

	private final AccessScopeService accessScopes;

	private final ModuleAccessService moduleAccess;

	public List<DepartmentSpace> spacesFor(AuthenticatedUser user) {
		Set<Long> mine = new HashSet<>();
		if (!user.isSuperAdmin()) {
			mine.add(user.departmentId());
			mine.addAll(departmentMembers.findAllDepartmentIds(user.id()));
			mine.addAll(accessScopes.scopeFor(user).departmentIds());
		}
		List<Tool> tools = moduleAccess.toolsFor(user);
		Map<String, Set<Long>> enabledFor = new HashMap<>();
		tools.forEach(tool -> enabledFor.put(tool.key(), departmentModules.findEnabledDepartmentIds(tool.key())));
		return departments.findAllByOrderByNameAsc()
			.stream()
			.filter(department -> department.getStatus() == DepartmentStatus.ACTIVE)
			.filter(department -> user.isSuperAdmin() || mine.contains(department.getId()))
			.map(department -> new DepartmentSpace(department.getId(), department.getName(), department.getCode(),
					tools.stream().filter(tool -> enabledFor.get(tool.key()).contains(department.getId())).toList()))
			.toList();
	}

}
