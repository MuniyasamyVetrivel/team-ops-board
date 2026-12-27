package com.teamops.recyclebin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.project.repository.ProjectQuery;
import com.teamops.recyclebin.service.RecycleBinService;
import com.teamops.support.IntegrationUsers;
import com.teamops.user.entity.RoleCodes;
import com.teamops.user.repository.UserRepository;
import com.teamops.user.service.UserService;

/**
 * Phase X2 against MySQL: deleting moves a record to the recycle bin (hidden everywhere, children untouched), restore
 * brings it back exactly as it was, restoring needs RECYCLE_BIN_MANAGE and permanent delete also RECYCLE_BIN_PURGE
 * (both Super Admin only by default) and is confirmed by name, a restore warns about clashes, unique values stay
 * taken until the permanent delete, a child comes back only after its parent, expired items are purged
 * automatically, and every step is in the record's history. Runs in a throwaway department.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = { "app.dev-seed.enabled=false", "app.storage.dir=target/it-uploads",
		"app.scheduling.enabled=false" })
class RecycleBinIT {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private UserService userService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private DepartmentRepository departmentRepository;

	@Autowired
	private RecycleBinService recycleBin;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private ProjectQuery projectQuery;

	private IntegrationUsers users;

	private final List<Long> tasks = new ArrayList<>();

	private Long departmentId;

	private Long managerId;

	private Long employeeId;

	private Long marketerId;

	private String adminToken;

	private String managerToken;

	private String employeeToken;

	private String outsiderManagerToken;

	private String marketerToken;

	private String nonce;

	@BeforeEach
	void setUp() throws Exception {
		users = new IntegrationUsers(userService, userRepository, departmentRepository);
		Long adminId = users.create("IT", RoleCodes.SUPER_ADMIN);
		adminToken = login(users.email(adminId));
		nonce = Long.toHexString(System.nanoTime()).toUpperCase();
		String code = "BIN_" + nonce;
		String body = as(adminToken, post("/api/departments").contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Bin %s\",\"code\":\"%s\"}".formatted(code, code)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		departmentId = ((Number) JsonPath.read(body, "$.id")).longValue();
		managerId = users.create(departmentId, RoleCodes.DEPARTMENT_MANAGER);
		employeeId = users.create(departmentId, RoleCodes.EMPLOYEE);
		marketerId = users.create(departmentId, RoleCodes.EMPLOYEE, "MARKETING_VIEW", "SEO_VIEW", "SEO_EDIT");
		Long outsiderManagerId = users.create("IT", RoleCodes.DEPARTMENT_MANAGER);
		managerToken = login(users.email(managerId));
		employeeToken = login(users.email(employeeId));
		outsiderManagerToken = login(users.email(outsiderManagerId));
		marketerToken = login(users.email(marketerId));
	}

	@AfterEach
	void cleanUp() {
		// Deleted rows are invisible to the repositories, so clean up in SQL (children cascade).
		jdbc.update("DELETE FROM recycle_bin_items WHERE department_id = ? OR deleted_by IN (?, ?, ?)", departmentId,
				managerId, employeeId, marketerId);
		tasks.forEach(id -> jdbc.update("DELETE FROM tasks WHERE id = ?", id));
		jdbc.update("DELETE FROM recycle_bin_items WHERE entity_type = 'EMPLOYEE' AND entity_id IN "
				+ "(SELECT id FROM employees WHERE employee_code LIKE ?)", "BIN-" + nonce + "%");
		jdbc.update("DELETE FROM employees WHERE employee_code LIKE ?", "BIN-" + nonce + "%");
		String pages = "SELECT id FROM marketing_pages WHERE department_id = ?";
		jdbc.update("DELETE FROM marketing_keywords WHERE page_id IN (SELECT id FROM (" + pages + ") p)", departmentId);
		jdbc.update("DELETE FROM marketing_pages WHERE department_id = ?", departmentId);
		users.deleteAll();
		departmentRepository.deleteById(departmentId);
	}

	@Test
	void aDeletedTaskIsHiddenAndComesBackWithItsChildren() throws Exception {
		Long taskId = createTask("Bin me " + nonce);
		as(employeeToken, post("/api/tasks/%d/comments".formatted(taskId)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"body\":\"Keep this comment\"}")).andExpect(status().isOk());
		as(managerToken, post("/api/tasks/%d/checklist".formatted(taskId)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"content\":\"Keep this item\"}")).andExpect(status().isOk());

		// Deleting needs TASK_DELETE: the employee's role does not have it.
		as(employeeToken, delete("/api/tasks/" + taskId)).andExpect(status().isForbidden());
		as(managerToken, delete("/api/tasks/" + taskId)).andExpect(status().isNoContent());

		// Gone from reads, lists and search; the row and its children are still there.
		as(managerToken, get("/api/tasks/" + taskId)).andExpect(status().isNotFound());
		as(managerToken, get("/api/tasks").param("search", "Bin me " + nonce)).andExpect(jsonPath("$.totalElements").value(0));
		assertThat(jdbc.queryForObject("SELECT deleted_by FROM tasks WHERE id = ?", Long.class, taskId)).isEqualTo(managerId);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task_comments WHERE task_id = ?", Long.class, taskId)).isEqualTo(1);

		// The bin is the Super Admin's only: not even the manager who deleted the task sees it.
		Long itemId = binItem(adminToken, "TASK", taskId);
		as(adminToken, get("/api/recycle-bin").param("entityType", "TASK").param("search", "TSK"))
			.andExpect(status().isOk());
		for (String token : List.of(employeeToken, managerToken, outsiderManagerToken)) {
			as(token, get("/api/recycle-bin")).andExpect(status().isForbidden());
			as(token, get("/api/recycle-bin/catalog")).andExpect(status().isForbidden());
			as(token, post("/api/recycle-bin/%d/restore".formatted(itemId))).andExpect(status().isForbidden());
		}

		// Restore: exactly as it was, children included.
		as(adminToken, post("/api/recycle-bin/%d/restore".formatted(itemId))).andExpect(status().isOk())
			.andExpect(jsonPath("$.entityType").value("TASK"))
			.andExpect(jsonPath("$.entityId").value(taskId));
		as(managerToken, get("/api/tasks/" + taskId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Bin me " + nonce))
			.andExpect(jsonPath("$.comments[0].body").value("Keep this comment"))
			.andExpect(jsonPath("$.checklist[0].content").value("Keep this item"));
		as(adminToken, post("/api/recycle-bin/%d/restore".formatted(itemId))).andExpect(status().isNotFound());

		// The history tells the story.
		List<String> actions = JsonPath.read(as(adminToken, get("/api/history/TASK/" + taskId).param("size", "100"))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.content[?(@.entityType == 'TASK')].action");
		assertThat(actions).contains("RECORD_DELETED", "RECORD_RESTORED", "TASK_DELETED", "RECORD_CREATED");
	}

	@Test
	void commentsChecklistItemsAndAttachmentsGoToTheBinOnTheirOwn() throws Exception {
		Long taskId = createTask("Children " + nonce);
		String task = "/api/tasks/" + taskId;
		String code = jdbc.queryForObject("SELECT code FROM tasks WHERE id = ?", String.class, taskId);
		Long commentId = lastId(as(employeeToken, post(task + "/comments").contentType(MediaType.APPLICATION_JSON)
			.content("{\"body\":\"Bring me back\"}")), "comments");
		Long itemId = lastId(as(managerToken, post(task + "/checklist").contentType(MediaType.APPLICATION_JSON)
			.content("{\"content\":\"Tick me\"}")), "checklist");
		String attached = as(managerToken, multipart(task + "/attachments")
			.file(new MockMultipartFile("file", "notes.txt", "text/plain", "some notes".getBytes())))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		Long attachmentId = ((Number) JsonPath.read(attached, "$.attachments[0].id")).longValue();
		Long fileId = ((Number) JsonPath.read(attached, "$.attachments[0].fileId")).longValue();

		as(employeeToken, delete(task + "/comments/" + commentId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.comments").isEmpty());
		as(managerToken, delete(task + "/checklist/" + itemId)).andExpect(jsonPath("$.checklist").isEmpty());
		as(managerToken, delete(task + "/attachments/" + fileId)).andExpect(jsonPath("$.attachments").isEmpty());
		as(managerToken, get(task + "/attachments/" + fileId)).andExpect(status().isNotFound());

		// Whoever deleted it can undo it at once, attachments with their file.
		as(employeeToken, post("/api/recycle-bin/undo").contentType(MediaType.APPLICATION_JSON)
			.content("{\"entityType\":\"TASK_COMMENT\",\"entityId\":%d}".formatted(commentId)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.label").value("Comment on " + code + ": Bring me back"));
		as(adminToken, post("/api/recycle-bin/%d/restore".formatted(binItem(adminToken, "TASK_ATTACHMENT", attachmentId))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.label").value("notes.txt (" + code + ")"));
		as(managerToken, get(task + "/attachments/" + fileId)).andExpect(status().isOk());

		// A checklist item waits for its task; the task's permanent delete takes it, and the binned file, along.
		as(managerToken, delete(task + "/attachments/" + fileId)).andExpect(status().isOk());
		as(managerToken, delete(task)).andExpect(status().isNoContent());
		Long binnedItem = binItem(adminToken, "TASK_CHECKLIST_ITEM", itemId);
		as(adminToken, post("/api/recycle-bin/%d/restore".formatted(binnedItem))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("PARENT_IN_RECYCLE_BIN"));
		purge(binItem(adminToken, "TASK", taskId));
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recycle_bin_items WHERE department_id = ?", Long.class,
				departmentId)).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM files WHERE id = ?", Long.class, fileId)).isZero();
	}

	@Test
	void ticketRepliesAndProjectMilestonesAndRisksGoToTheBin() throws Exception {
		Long projectId = id(as(managerToken, post("/api/projects").contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Bin %s\",\"departmentId\":%d}".formatted(nonce, departmentId)))
			.andExpect(status().isCreated()));
		Long ticketId = null;
		try {
			String project = "/api/projects/" + projectId;
			Long milestoneId = lastId(as(managerToken, post(project + "/milestones").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Beta\",\"dueDate\":\"2020-01-01\",\"status\":\"PLANNED\"}")), "milestones");
			Long riskId = lastId(as(managerToken, post(project + "/risks").contentType(MediaType.APPLICATION_JSON)
				.content("{\"title\":\"Late\",\"probability\":\"LOW\",\"impact\":\"LOW\",\"status\":\"OPEN\"}")), "risks");
			as(managerToken, delete(project + "/milestones/" + milestoneId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.milestones").isEmpty());
			as(managerToken, delete(project + "/risks/" + riskId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.risks").isEmpty());
			// Reports count with hand-written SQL: a deleted milestone or risk no longer counts.
			ProjectQuery.Stats stats = projectQuery.stats(List.of(projectId), LocalDate.now());
			assertThat(stats.milestonesOf(projectId).total()).isZero();
			assertThat(stats.openRisksOf(projectId)).isZero();
			for (Map.Entry<String, Long> child : Map.of("PROJECT_MILESTONE", milestoneId, "PROJECT_RISK", riskId).entrySet()) {
				as(adminToken, post("/api/recycle-bin/%d/restore".formatted(binItem(adminToken, child.getKey(), child.getValue()))))
					.andExpect(status().isOk());
			}
			as(managerToken, get(project)).andExpect(jsonPath("$.milestones[0].name").value("Beta"))
				.andExpect(jsonPath("$.risks[0].title").value("Late"));

			ticketId = id(as(employeeToken, post("/api/tickets").contentType(MediaType.APPLICATION_JSON)
				.content("{\"subject\":\"Bin %s\",\"description\":\"Help\",\"departmentId\":%d,\"priority\":\"LOW\",\"categoryId\":%d}"
					.formatted(nonce, departmentId, jdbc.queryForObject("SELECT MIN(id) FROM ticket_categories", Long.class)))).andExpect(status().isCreated()));
			String ticket = "/api/tickets/" + ticketId;
			Long noteId = lastId(as(adminToken, post(ticket + "/comments").contentType(MediaType.APPLICATION_JSON)
				.content("{\"body\":\"Private words\",\"internal\":true}")), "comments");
			as(adminToken, delete(ticket + "/comments/" + noteId)).andExpect(jsonPath("$.comments").isEmpty());
			Long noteItem = binItem(adminToken, "TICKET_COMMENT", noteId);
			assertThat(jdbc.queryForObject("SELECT label FROM recycle_bin_items WHERE id = ?", String.class, noteItem))
				.startsWith("Internal note on TKT-")
				.doesNotContain("Private");
			as(adminToken, post("/api/recycle-bin/%d/restore".formatted(noteItem))).andExpect(status().isOk());
			as(adminToken, get(ticket)).andExpect(jsonPath("$.comments[0].body").value("Private words"));
		}
		finally {
			jdbc.update("DELETE FROM projects WHERE id = ?", projectId);
			jdbc.update("DELETE FROM tickets WHERE id = ?", ticketId);
		}
	}

	@Test
	void onlyTheSuperAdminDeletesPermanentlyAndMustNameTheItem() throws Exception {
		Long taskId = createTask("Purge me " + nonce);
		as(employeeToken, post("/api/tasks/%d/comments".formatted(taskId)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"body\":\"Goes too\"}")).andExpect(status().isOk());
		as(managerToken, delete("/api/tasks/" + taskId)).andExpect(status().isNoContent());
		Long itemId = binItem(adminToken, "TASK", taskId);
		String code = jdbc.queryForObject("SELECT code FROM tasks WHERE id = ?", String.class, taskId);

		as(managerToken, post("/api/recycle-bin/%d/purge".formatted(itemId)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"confirm\":\"%s\"}".formatted(code))).andExpect(status().isForbidden());
		as(adminToken, post("/api/recycle-bin/%d/purge".formatted(itemId)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"confirm\":\"something else\"}")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("CONFIRMATION_MISMATCH"));
		as(adminToken, post("/api/recycle-bin/%d/purge".formatted(itemId)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"confirm\":\" %s \"}".formatted(code.toLowerCase()))).andExpect(status().isNoContent());

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tasks WHERE id = ?", Long.class, taskId)).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task_comments WHERE task_id = ?", Long.class, taskId)).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recycle_bin_items WHERE id = ?", Long.class, itemId)).isZero();
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM audit_logs WHERE entity_type = 'TASK' AND entity_id = ? AND action = 'RECORD_PURGED'",
				Long.class, taskId)).isEqualTo(1);
	}

	@Test
	void restoringAndPermanentDeleteArePermissionsOfTheirOwn() throws Exception {
		assertThat(jdbc.queryForList("""
				SELECT r.code FROM role_permissions rp JOIN roles r ON r.id = rp.role_id
				JOIN permissions p ON p.id = rp.permission_id
				WHERE p.code IN ('RECYCLE_BIN_MANAGE', 'RECYCLE_BIN_PURGE')""", String.class))
			.hasSize(2)
			.containsOnly(RoleCodes.SUPER_ADMIN);

		Long keeperId = users.create(departmentId, RoleCodes.EMPLOYEE, "RECYCLE_BIN_MANAGE");
		String keeperToken = login(users.email(keeperId));
		Long taskId = createTask("Keep me " + nonce);
		as(managerToken, delete("/api/tasks/" + taskId)).andExpect(status().isNoContent());
		Long itemId = binItem(keeperToken, "TASK", taskId);
		String code = jdbc.queryForObject("SELECT code FROM tasks WHERE id = ?", String.class, taskId);

		// Restore, yes; permanent delete, no.
		as(keeperToken, post("/api/recycle-bin/%d/purge".formatted(itemId)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"confirm\":\"%s\"}".formatted(code))).andExpect(status().isForbidden());
		as(keeperToken, get("/api/recycle-bin/%d/restore-check".formatted(itemId))).andExpect(status().isOk())
			.andExpect(jsonPath("$.canRestore").value(true));
		as(keeperToken, post("/api/recycle-bin/%d/restore".formatted(itemId))).andExpect(status().isOk());
		as(managerToken, get("/api/tasks/" + taskId)).andExpect(status().isOk());
	}

	@Test
	void whoeverDeletedARecordMayUndoItShortlyAfter() throws Exception {
		Long taskId = createTask("Undo me " + nonce);
		String undo = "{\"entityType\":\"TASK\",\"entityId\":%d}".formatted(taskId);
		as(managerToken, delete("/api/tasks/" + taskId)).andExpect(status().isNoContent());

		// Someone else can't, not even to find out it is in the bin.
		as(employeeToken, post("/api/recycle-bin/undo").contentType(MediaType.APPLICATION_JSON).content(undo))
			.andExpect(status().isNotFound());
		as(managerToken, post("/api/recycle-bin/undo").contentType(MediaType.APPLICATION_JSON).content(undo))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.entityId").value(taskId));
		as(managerToken, get("/api/tasks/" + taskId)).andExpect(status().isOk());

		// After the undo window it takes the Recycle Bin.
		as(managerToken, delete("/api/tasks/" + taskId)).andExpect(status().isNoContent());
		jdbc.update("UPDATE recycle_bin_items SET deleted_at = TIMESTAMPADD(MINUTE, -3, UTC_TIMESTAMP(6)) "
				+ "WHERE entity_type = 'TASK' AND entity_id = ?", taskId);
		as(managerToken, post("/api/recycle-bin/undo").contentType(MediaType.APPLICATION_JSON).content(undo))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("UNDO_EXPIRED"));
		as(adminToken, post("/api/recycle-bin/undo").contentType(MediaType.APPLICATION_JSON).content(undo))
			.andExpect(status().isOk());
	}

	@Test
	void restoringAnEmployeeWarnsWhenItsWorkEmailIsNowSomeoneElses() throws Exception {
		String email = "bin." + nonce.toLowerCase() + "@teamops.local";
		Long first = id(as(adminToken, post("/api/celebrations/employees").contentType(MediaType.APPLICATION_JSON)
			.content(employee("BIN-" + nonce + "-1", email))).andExpect(status().isCreated()));
		as(adminToken, delete("/api/celebrations/employees/" + first)).andExpect(status().isNoContent());
		Long itemId = binItem(adminToken, "EMPLOYEE", first);
		as(adminToken, get("/api/recycle-bin/%d/restore-check".formatted(itemId)))
			.andExpect(jsonPath("$.canRestore").value(true))
			.andExpect(jsonPath("$.warnings").isEmpty());

		// Someone else now has the same work email: the restore still goes ahead, with a warning.
		id(as(adminToken, post("/api/celebrations/employees").contentType(MediaType.APPLICATION_JSON)
			.content(employee("BIN-" + nonce + "-2", email))).andExpect(status().isCreated()));
		as(adminToken, get("/api/recycle-bin/%d/restore-check".formatted(itemId)))
			.andExpect(jsonPath("$.canRestore").value(true))
			.andExpect(jsonPath("$.warnings[0]").value(org.hamcrest.Matchers.containsString("BIN-" + nonce + "-2")));
		as(adminToken, post("/api/recycle-bin/%d/restore".formatted(itemId))).andExpect(status().isOk());
		as(adminToken, get("/api/celebrations/employees/" + first)).andExpect(status().isOk());
	}

	@Test
	void uniqueValuesStayTakenAndAChildComesBackOnlyAfterItsParent() throws Exception {
		String url = "/it-bin/" + nonce.toLowerCase();
		Long pageId = id(as(marketerToken, post("/api/marketing/pages").contentType(MediaType.APPLICATION_JSON)
			.content(page(url))).andExpect(status().isCreated()));
		Long keywordId = id(as(marketerToken, post("/api/marketing/keywords").contentType(MediaType.APPLICATION_JSON)
			.content("{\"pageId\":%d,\"keyword\":\"recycle bin %s\"}".formatted(pageId, nonce)))
			.andExpect(status().isCreated()));

		// The keyword goes first, then its page (a page with live keywords cannot be deleted).
		as(marketerToken, delete("/api/marketing/keywords/" + keywordId)).andExpect(status().isNoContent());
		as(marketerToken, delete("/api/marketing/pages/" + pageId)).andExpect(status().isNoContent());
		as(marketerToken, get("/api/marketing/pages/" + pageId)).andExpect(status().isNotFound());

		// The URL is still taken by the page in the bin.
		as(marketerToken, post("/api/marketing/pages").contentType(MediaType.APPLICATION_JSON).content(page(url)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("IN_RECYCLE_BIN"));

		// The keyword needs its page back first; only the Super Admin restores.
		Long keywordItem = binItem(adminToken, "SEO_KEYWORD", keywordId);
		Long pageItem = binItem(adminToken, "SEO_PAGE", pageId);
		as(marketerToken, post("/api/recycle-bin/%d/restore".formatted(pageItem))).andExpect(status().isForbidden());
		as(adminToken, post("/api/recycle-bin/%d/restore".formatted(keywordItem))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("PARENT_IN_RECYCLE_BIN"));
		as(adminToken, post("/api/recycle-bin/%d/restore".formatted(pageItem))).andExpect(status().isOk());
		as(adminToken, post("/api/recycle-bin/%d/restore".formatted(keywordItem))).andExpect(status().isOk());
		as(marketerToken, get("/api/marketing/keywords/" + keywordId)).andExpect(status().isOk());

		// Released only by the permanent delete.
		as(marketerToken, delete("/api/marketing/keywords/" + keywordId)).andExpect(status().isNoContent());
		as(marketerToken, delete("/api/marketing/pages/" + pageId)).andExpect(status().isNoContent());
		purge(binItem(adminToken, "SEO_KEYWORD", keywordId));
		purge(binItem(adminToken, "SEO_PAGE", pageId));
		as(marketerToken, post("/api/marketing/pages").contentType(MediaType.APPLICATION_JSON).content(page(url)))
			.andExpect(status().isCreated());
	}

	@Test
	void expiredItemsArePurgedAutomatically() throws Exception {
		Long oldTask = createTask("Old " + nonce);
		Long recentTask = createTask("Recent " + nonce);
		as(managerToken, delete("/api/tasks/" + oldTask)).andExpect(status().isNoContent());
		as(managerToken, delete("/api/tasks/" + recentTask)).andExpect(status().isNoContent());
		jdbc.update("UPDATE recycle_bin_items SET deleted_at = TIMESTAMPADD(DAY, -91, UTC_TIMESTAMP(6)) "
				+ "WHERE entity_type = 'TASK' AND entity_id = ?", oldTask);

		int purged = recycleBin.purgeExpired(recycleBin::purgeExpiredItem);

		assertThat(purged).isGreaterThanOrEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tasks WHERE id = ?", Long.class, oldTask)).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tasks WHERE id = ?", Long.class, recentTask)).isEqualTo(1);
		Map<String, Object> purgeEntry = jdbc.queryForMap(
				"SELECT actor_id FROM audit_logs WHERE entity_type = 'TASK' AND entity_id = ? AND action = 'RECORD_PURGED'",
				oldTask);
		assertThat(purgeEntry.get("actor_id")).as("the system").isNull();
		as(adminToken, get("/api/recycle-bin/catalog")).andExpect(jsonPath("$.retentionDays").value(90));
	}

	// --- helpers ----------------------------------------------------------------------------------------------

	private void purge(Long itemId) throws Exception {
		String item = as(adminToken, get("/api/recycle-bin").param("size", "100")).andReturn().getResponse().getContentAsString();
		List<String> confirmations = JsonPath.read(item, "$.content[?(@.id == %d)].confirmationText".formatted(itemId));
		as(adminToken, post("/api/recycle-bin/%d/purge".formatted(itemId)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"confirm\":\"%s\"}".formatted(confirmations.get(0)))).andExpect(status().isNoContent());
	}

	private Long binItem(String token, String type, Long entityId) throws Exception {
		String body = as(token, get("/api/recycle-bin").param("entityType", type).param("size", "100"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		List<Integer> ids = JsonPath.read(body, "$.content[?(@.entityId == %d)].id".formatted(entityId));
		assertThat(ids).as(type + " #" + entityId + " in the bin").hasSize(1);
		return ids.get(0).longValue();
	}

	private Long createTask(String title) throws Exception {
		Long id = id(as(managerToken, post("/api/tasks").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"%s","departmentId":%d,"assigneeId":%d,"priority":"MEDIUM"}
				""".formatted(title, departmentId, employeeId))).andExpect(status().isCreated()));
		tasks.add(id);
		return id;
	}

	private String employee(String code, String email) {
		return """
				{"employeeCode":"%s","firstName":"Bin","lastName":"Tester","dateOfBirth":"1990-04-12",
				"designation":"Engineer","reportingManager":"Rakesh","departmentId":%d,"workEmail":"%s"}
				""".formatted(code, departmentId, email);
	}

	private String page(String url) {
		return "{\"url\":\"%s\",\"title\":\"Bin page\",\"pageType\":\"SERVICE\",\"departmentId\":%d,\"ownerId\":%d}"
			.formatted(url, departmentId, marketerId);
	}

	/** The id of the last record in one of the returned detail's lists. */
	private static Long lastId(ResultActions result, String list) throws Exception {
		String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<Number> ids = JsonPath.read(body, "$.%s[*].id".formatted(list));
		return ids.get(ids.size() - 1).longValue();
	}

	private static Long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private ResultActions as(String token, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private String login(String email) throws Exception {
		String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, IntegrationUsers.PASSWORD)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(body, "$.accessToken");
	}

}
