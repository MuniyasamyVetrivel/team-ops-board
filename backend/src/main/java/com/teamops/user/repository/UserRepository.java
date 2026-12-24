package com.teamops.user.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.teamops.department.repository.DepartmentCount;
import com.teamops.user.entity.User;
import com.teamops.user.entity.UserStatus;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

	/** Loads the user with everything needed to resolve authorities, in a single query. */
	@EntityGraph(attributePaths = { "department", "department.permissions", "roles", "roles.permissions",
			"directPermissions" })
	Optional<User> findWithAuthoritiesById(Long id);

	@EntityGraph(attributePaths = { "department", "department.permissions", "roles", "roles.permissions",
			"directPermissions" })
	Optional<User> findWithAuthoritiesByEmailIgnoreCase(String email);

	/** Paged search. Only to-one associations are fetched here; roles are batch-loaded to keep paging in SQL. */
	@Override
	@EntityGraph(attributePaths = { "department", "reportsTo" })
	Page<User> findAll(Specification<User> spec, Pageable pageable);

	@EntityGraph(attributePaths = { "department", "reportsTo" })
	Optional<User> findWithDepartmentById(Long id);

	Optional<User> findByEmailIgnoreCase(String email);

	boolean existsByEmailIgnoreCase(String email);

	boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

	Optional<User> findByEmployeeIdIgnoreCase(String employeeId);

	boolean existsByEmployeeIdIgnoreCase(String employeeId);

	boolean existsByEmployeeIdIgnoreCaseAndIdNot(String employeeId, Long id);

	@EntityGraph(attributePaths = "department")
	List<User> findByReportsToIdOrderByFirstNameAscLastNameAsc(Long managerId);

	@EntityGraph(attributePaths = "department")
	List<User> findByDepartmentIdOrderByFirstNameAscLastNameAsc(Long departmentId);

	@Query("select count(distinct u) from User u join u.roles r where r.code = :roleCode and u.status = :status")
	long countByRoleAndStatus(@Param("roleCode") String roleCode, @Param("status") UserStatus status);

	long countByDepartmentIdAndStatus(Long departmentId, UserStatus status);

	/** Active holders of a role (e.g. everyone who may decide a ROLE approval step). */
	@Query("select distinct u from User u join u.roles r where r.code = :roleCode and u.status = :status")
	List<User> findByRoleAndStatus(@Param("roleCode") String roleCode, @Param("status") UserStatus status);

	/**
	 * Active department managers who manage the department (as in {@code AccessScopeService}): holders of the
	 * DEPARTMENT_MANAGER role whose primary department it is, who are its manager, or who are a MANAGER member.
	 */
	@Query("select distinct u from User u join u.roles r where u.status = :status and r.code = :roleCode and "
			+ "(u.department.id = :departmentId or exists (select 1 from Department d where d.id = :departmentId "
			+ "and d.manager = u) or exists (select 1 from DepartmentMember m where m.department.id = :departmentId "
			+ "and m.user = u and m.memberRole = com.teamops.department.entity.DepartmentMemberRole.MANAGER))")
	List<User> findActiveManagersOf(@Param("departmentId") Long departmentId, @Param("roleCode") String roleCode,
			@Param("status") UserStatus status);

	/** Active users holding a permission through a role, their department or a direct grant, by name. */
	@Query("select u from User u where u.status = :status and (exists (select 1 from Role r join r.permissions p "
			+ "where r member of u.roles and p.code = :permission) or exists (select 1 from Permission gp "
			+ "where gp member of u.department.permissions and gp.code = :permission) or exists (select 1 "
			+ "from Permission dp where dp member of u.directPermissions and dp.code = :permission)) "
			+ "order by u.firstName, u.lastName")
	List<User> findActiveWithPermission(@Param("permission") String permission, @Param("status") UserStatus status);

	@Query("select u.department.id as departmentId, count(u) as total from User u where u.status = :status "
			+ "group by u.department.id")
	List<DepartmentCount> countByDepartment(@Param("status") UserStatus status);

}
