package com.teamops.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.teamops.common.config.BusinessCalendar;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.finance.service.FinanceReminderService;
import com.teamops.support.IntegrationUsers;
import com.teamops.user.entity.RoleCodes;
import com.teamops.user.repository.UserRepository;
import com.teamops.user.service.UserService;

/**
 * Tools &amp; Licences (V47) end to end against MySQL, in two throwaway departments: everyone sees their department's
 * tools and adds and edits them, its managers also delete them, names are unique per department, and a tool's password
 * is stored encrypted, never returned or exported, and shown only to managers with an audit entry. Renewal reminders reach the department's
 * managers.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = { "app.dev-seed.enabled=false", "app.storage.dir=target/it-uploads",
		// A test key (32 zero bytes); never a real one.
		"app.tools.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=" })
class ToolsLicencesIT {

	private static final String API = "/api/tools-licences";

	private static final String PASSWORD = "Tr1cky-pass word";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private UserService userService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private DepartmentRepository departmentRepository;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private BusinessCalendar calendar;

	@Autowired
	private FinanceReminderService reminders;

	private IntegrationUsers users;

	private String nonce;

	private Long marketingId;

	private Long salesId;

	private Long managerId;

	private String adminToken;

	private String managerToken;

	private String employeeToken;

	private String salesToken;

	@BeforeEach
	void setUp() throws Exception {
		users = new IntegrationUsers(userService, userRepository, departmentRepository);
		adminToken = login(users.create("IT", RoleCodes.SUPER_ADMIN));
		nonce = Long.toHexString(System.nanoTime()).toUpperCase();
		marketingId = department("TLM_" + nonce);
		salesId = department("TLS_" + nonce);
		managerId = users.create(marketingId, RoleCodes.DEPARTMENT_MANAGER);
		managerToken = login(managerId);
		employeeToken = login(users.create(marketingId, RoleCodes.EMPLOYEE));
		salesToken = login(users.create(salesId, RoleCodes.EMPLOYEE));
	}

	@AfterEach
	void cleanUp() {
		String tools = "SELECT id FROM finance_licences WHERE name LIKE '%" + nonce + "%'";
		jdbc.update("DELETE FROM notifications WHERE entity_type = 'FINANCE_LICENCE' AND entity_id IN (" + tools + ")");
		jdbc.update("DELETE FROM recycle_bin_items WHERE entity_type = 'FINANCE_LICENCE' AND entity_id IN (" + tools + ")");
		jdbc.update("DELETE FROM finance_licences WHERE name LIKE ?", "%" + nonce + "%");
		users.deleteAll();
		departmentRepository.deleteById(marketingId);
		departmentRepository.deleteById(salesId);
	}

	@Test
	void everyoneSeesAndAddsTheirDepartmentsToolsAndItsManagersAlsoDeleteThem() throws Exception {
		Long canva = id(as(managerToken, post(API).contentType(MediaType.APPLICATION_JSON).content(tool("Canva", marketingId)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.canEdit").value(true))
			.andExpect(jsonPath("$.canManage").value(true))
			.andExpect(jsonPath("$.hasPassword").value(true))
			.andExpect(jsonPath("$.password").doesNotExist())
			.andExpect(jsonPath("$.loginPassword").doesNotExist())
			.andExpect(jsonPath("$.totalCost").value(600.0))
			.andExpect(jsonPath("$.seatsUsed").value(4))
			.andExpect(jsonPath("$.billingRegion").value("AUSTRALIA"))
			.andExpect(jsonPath("$.renewalDecision").value("RENEW")));

		// Managers add tools only to the departments they manage; a department is required.
		as(managerToken, post(API).contentType(MediaType.APPLICATION_JSON).content(tool("Hubspot", salesId)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("TOOL_EDIT_FORBIDDEN"));
		as(managerToken, post(API).contentType(MediaType.APPLICATION_JSON).content(tool("Hubspot", null)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("DEPARTMENT_REQUIRED"));

		// The department's employees read, add and edit its tools, but don't delete them.
		as(employeeToken, get(API).param("search", nonce)).andExpect(status().isOk())
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].canEdit").value(true))
			.andExpect(jsonPath("$.content[0].canManage").value(false));
		as(employeeToken, put(API + "/" + canva).contentType(MediaType.APPLICATION_JSON)
			.content(tool("Canva", marketingId).replace("\"planName\":\"Teams\"", "\"planName\":\"Pro\"")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.planName").value("Pro"))
			.andExpect(jsonPath("$.canManage").value(false));
		as(employeeToken, post(API).contentType(MediaType.APPLICATION_JSON).content(tool("Miro", marketingId)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.canEdit").value(true));
		as(employeeToken, post(API).contentType(MediaType.APPLICATION_JSON).content(tool("Miro", salesId)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("TOOL_EDIT_FORBIDDEN"));
		as(employeeToken, delete(API + "/" + canva)).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("TOOL_MANAGE_FORBIDDEN"));
		// Other departments don't know it exists.
		as(salesToken, get(API).param("search", nonce)).andExpect(jsonPath("$.totalElements").value(0));
		as(salesToken, get(API).param("departmentId", marketingId.toString())).andExpect(jsonPath("$.totalElements").value(0));
		as(salesToken, get(API + "/" + canva)).andExpect(status().isNotFound());
		as(employeeToken, get(API + "/context")).andExpect(jsonPath("$.canCreate").value(true))
			.andExpect(jsonPath("$.departments.length()").value(1))
			.andExpect(jsonPath("$.departments[0].id").value(marketingId))
			.andExpect(jsonPath("$.passwordsAvailable").value(true));
		as(managerToken, get(API + "/context")).andExpect(jsonPath("$.canCreate").value(true))
			.andExpect(jsonPath("$.departments[0].id").value(marketingId));

		// Names are unique per department: Sales may have its own Canva, Marketing may not have two.
		as(adminToken, post(API).contentType(MediaType.APPLICATION_JSON).content(tool("Canva", salesId)))
			.andExpect(status().isCreated());
		as(managerToken, post(API).contentType(MediaType.APPLICATION_JSON).content(tool("Canva", marketingId)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("LICENCE_NAME_TAKEN"));

		// A manager edits and deletes their department's tool.
		int version = JsonPath.read(body(as(managerToken, get(API + "/" + canva))), "$.version");
		as(managerToken, put(API + "/" + canva).contentType(MediaType.APPLICATION_JSON)
			.content(tool("Canva", marketingId).replace("\"RENEW\"", "\"DOWNGRADE\"")
				.replace("\"password\":\"" + PASSWORD + "\",", "")
				.replace("\"version\":0", "\"version\":" + version)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.renewalDecision").value("DOWNGRADE"))
			.andExpect(jsonPath("$.hasPassword").value(true));
		as(managerToken, delete(API + "/" + canva)).andExpect(status().isNoContent());
		as(employeeToken, get(API).param("search", "Canva " + nonce)).andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void aPasswordIsStoredEncryptedAndShownOnlyToEditorsWithAnAuditEntry() throws Exception {
		Long canva = id(as(managerToken, post(API).contentType(MediaType.APPLICATION_JSON).content(tool("Canva", marketingId)))
			.andExpect(status().isCreated()));

		String stored = jdbc.queryForObject("SELECT login_password FROM finance_licences WHERE id = ?", String.class, canva);
		assertThat(stored).startsWith("v1:").doesNotContain(PASSWORD);
		Integer leaks = jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE details LIKE ?", Integer.class,
				"%" + PASSWORD + "%");
		assertThat(leaks).as("audit entries holding the password").isZero();

		// Employees may set or replace a password, never read it.
		as(employeeToken, post(API + "/" + canva + "/password")).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("TOOL_MANAGE_FORBIDDEN"));
		as(salesToken, post(API + "/" + canva + "/password")).andExpect(status().isNotFound());
		as(managerToken, post(API + "/" + canva + "/password")).andExpect(status().isOk())
			.andExpect(jsonPath("$.password").value(PASSWORD));
		Integer reveals = jdbc.queryForObject(
				"SELECT COUNT(*) FROM audit_logs WHERE action = 'LICENCE_PASSWORD_REVEALED' AND entity_id = ? AND actor_id = ?",
				Integer.class, canva, managerId);
		assertThat(reveals).isEqualTo(1);

		as(employeeToken, get(API + "/export").param("search", nonce)).andExpect(status().isOk())
			.andExpect(content().string(containsString("Canva " + nonce)))
			.andExpect(content().string(not(containsString(PASSWORD))))
			.andExpect(content().string(not(containsString("v1:"))));

		// Clearing the password removes it; saving without one keeps the stored one.
		int version = JsonPath.read(body(as(managerToken, get(API + "/" + canva))), "$.version");
		as(managerToken, put(API + "/" + canva).contentType(MediaType.APPLICATION_JSON)
			.content(tool("Canva", marketingId).replace("\"version\":0", "\"version\":" + version)
				.replace("\"password\":\"" + PASSWORD + "\"", "\"clearPassword\":true")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.hasPassword").value(false));
		as(managerToken, post(API + "/" + canva + "/password")).andExpect(status().isNotFound());
	}

	@Test
	void renewalRemindersReachTheDepartmentsManagers() throws Exception {
		LocalDate renewal = calendar.today().plusDays(7);
		Long canva = id(as(adminToken, post(API).contentType(MediaType.APPLICATION_JSON)
			.content(tool("Canva", marketingId).replace("\"version\":0", "\"renewalDate\":\"" + renewal + "\""))));
		reminders.sendReminders();
		Integer toManager = jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND "
				+ "entity_type = 'FINANCE_LICENCE' AND entity_id = ?", Integer.class, managerId, canva);
		assertThat(toManager).isEqualTo(1);
	}

	private String tool(String name, Long departmentId) {
		return """
				{"name":"%s %s","businessPurpose":"Design","planName":"Teams","billingRegion":"AUSTRALIA",
				"departmentId":%s,"registeredEmail":"it@example.com","mfaMethod":"GOOGLE_AUTHENTICATOR","seatsPaid":5,
				"totalUsers":4,"billingCycle":"YEARLY","costPerLicence":120,"currency":"AUD","autoRenewal":true,
				"renewalDecision":"RENEW","portalUrl":"https://www.canva.com","loginEmail":"it@example.com",
				"password":"%s","version":0}
				""".formatted(name, nonce, departmentId, PASSWORD);
	}

	private Long department(String code) throws Exception {
		return id(as(adminToken, post("/api/departments").contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Tools %s\",\"code\":\"%s\"}".formatted(code, code))).andExpect(status().isCreated()));
	}

	private static String body(ResultActions result) throws Exception {
		return result.andReturn().getResponse().getContentAsString();
	}

	private static Long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(body(result), "$.id")).longValue();
	}

	private ResultActions as(String token, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private String login(Long userId) throws Exception {
		String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(users.email(userId), IntegrationUsers.PASSWORD)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(body, "$.accessToken");
	}

}
