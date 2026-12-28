package com.teamops.poc.service;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.web.ClientInfo;
import com.teamops.poc.dto.PocDtos.AccessEntry;
import com.teamops.poc.dto.PocDtos.AccessLevel;
import com.teamops.user.dto.UpdateUserAccessRequest;
import com.teamops.user.dto.UserDetail;
import com.teamops.user.dto.UserSummary;
import com.teamops.user.entity.PermissionCodes;
import com.teamops.user.entity.RoleCodes;
import com.teamops.user.entity.User;
import com.teamops.user.entity.UserStatus;
import com.teamops.user.repository.UserRepository;
import com.teamops.user.service.UserService;

import lombok.RequiredArgsConstructor;

/**
 * Who may open and edit the POC Directory, managed by a Super Admin from the page itself. A level is the person's
 * direct grants of POC_VIEW and POC_EDIT, saved through {@link UserService#updateAccess} so its rules and its audit
 * entry apply. Permissions are resolved on every request, so a change works straight away.
 */
@Service
@RequiredArgsConstructor
public class PocAccessService {

	private static final Set<String> CODES = Set.of(PermissionCodes.POC_VIEW, PermissionCodes.POC_EDIT);

	private final UserRepository userRepository;

	private final UserService userService;

	/** Every active user who may open the directory, by name. */
	@Transactional(readOnly = true)
	public List<AccessEntry> list() {
		return userRepository.findActiveWithPermission(PermissionCodes.POC_VIEW, UserStatus.ACTIVE)
			.stream()
			.map(user -> toEntry(user, userService.get(user.getId())))
			.toList();
	}

	@Transactional
	public AccessEntry set(Long userId, AccessLevel level, AuthenticatedUser actor, ClientInfo info) {
		User user = userRepository.findById(userId)
			.orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
		UserDetail current = userService.get(userId);
		if (current.roles().contains(RoleCodes.SUPER_ADMIN)) {
			throw ApiException.conflict("SUPER_ADMIN_HAS_ACCESS", "Super Admins always have full access");
		}
		if (level != AccessLevel.NONE && !user.isActive()) {
			throw ApiException.badRequest("USER_INACTIVE", "Only active users can be given access");
		}
		Set<String> grants = new TreeSet<>(current.directPermissions());
		grants.removeAll(CODES);
		if (level != AccessLevel.NONE) {
			grants.add(PermissionCodes.POC_VIEW);
		}
		if (level == AccessLevel.EDIT) {
			grants.add(PermissionCodes.POC_EDIT);
		}
		return toEntry(user,
				userService.updateAccess(userId, new UpdateUserAccessRequest(Set.copyOf(current.roles()), grants), actor, info));
	}

	private static AccessEntry toEntry(User user, UserDetail detail) {
		Set<String> inherited = new TreeSet<>(detail.effectivePermissions());
		inherited.removeAll(detail.directPermissions());
		return new AccessEntry(UserSummary.of(user), levelOf(detail.effectivePermissions()), levelOf(inherited),
				detail.roles().contains(RoleCodes.SUPER_ADMIN));
	}

	static AccessLevel levelOf(Collection<String> permissions) {
		if (!permissions.contains(PermissionCodes.POC_VIEW)) {
			return AccessLevel.NONE;
		}
		return permissions.contains(PermissionCodes.POC_EDIT) ? AccessLevel.EDIT : AccessLevel.VIEW;
	}

}
