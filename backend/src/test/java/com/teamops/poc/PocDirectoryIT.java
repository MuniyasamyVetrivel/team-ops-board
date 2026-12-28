package com.teamops.poc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.support.IntegrationUsers;
import com.teamops.user.entity.RoleCodes;
import com.teamops.user.repository.UserRepository;
import com.teamops.user.service.UserService;

/**
 * The POC Directory (V50) end to end against MySQL: closed to an employee until a Super Admin gives them view or edit
 * access, which works on their next request and can be taken back; contacts and attachments go through the recycle bin.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = { "app.dev-seed.enabled=false", "app.storage.dir=target/it-uploads" })
class PocDirectoryIT {

	private static final String API = "/api/poc-directory";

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

	private IntegrationUsers users;

	private String nonce;

	private Long adminId;

	private Long departmentId;

	private Long employeeId;

	private String adminToken;

	private String employeeToken;

	@BeforeEach
	void setUp() throws Exception {
		users = new IntegrationUsers(userService, userRepository, departmentRepository);
		adminId = users.create("IT", RoleCodes.SUPER_ADMIN);
		adminToken = login(adminId);
		nonce = Long.toHexString(System.nanoTime()).toUpperCase();
		departmentId = id(as(adminToken, post("/api/departments").contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Poc %s\",\"code\":\"POC_%s\"}".formatted(nonce, nonce)))
			.andExpect(status().isCreated()));
		// An unrelated direct grant, which access changes must leave alone.
		employeeId = users.create(departmentId, RoleCodes.EMPLOYEE, "WORKLOAD_VIEW");
		employeeToken = login(employeeId);
	}

	@AfterEach
	void cleanUp() {
		String contacts = "SELECT id FROM points_of_contact WHERE company_name LIKE '%" + nonce + "%'";
		jdbc.update("DELETE FROM recycle_bin_items WHERE entity_type = 'CONTACT_ATTACHMENT' AND entity_id IN "
				+ "(SELECT id FROM contact_attachments WHERE contact_id IN (" + contacts + "))");
		jdbc.update("DELETE FROM recycle_bin_items WHERE entity_type = 'POINT_OF_CONTACT' AND entity_id IN (" + contacts + ")");
		jdbc.update("DELETE FROM points_of_contact WHERE company_name LIKE ?", "%" + nonce + "%");
		users.deleteAll();
		departmentRepository.deleteById(departmentId);
	}

	@Test
	void theSuperAdminGivesAndTakesBackViewAndEditAccess() throws Exception {
		Long contact = create(adminToken);
		as(employeeToken, get(API)).andExpect(status().isForbidden());

		setAccess(employeeId, "VIEW").andExpect(status().isOk())
			.andExpect(jsonPath("$.level").value("VIEW"))
			.andExpect(jsonPath("$.inherited").value("NONE"));
		as(employeeToken, get(API).param("search", nonce).param("pocType", "BILLING_CONTACT").param("category", "software"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].email").value("asha@example.com"));
		as(employeeToken, delete(API + "/" + contact)).andExpect(status().isForbidden());
		as(adminToken, get(API + "/access")).andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.user.id == %d)].level".formatted(employeeId)).value("VIEW"))
			.andExpect(jsonPath("$[?(@.user.id == %d)].superAdmin".formatted(adminId)).value(true));

		setAccess(employeeId, "EDIT").andExpect(jsonPath("$.level").value("EDIT"));
		as(employeeToken, put(API + "/" + contact).contentType(MediaType.APPLICATION_JSON)
			.content(contact().replace("Asha Rao", "Asha R").replace("\"version\":null", "\"version\":0")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fullName").value("Asha R"));
		as(employeeToken, put(API + "/" + contact).contentType(MediaType.APPLICATION_JSON)
			.content(contact().replace("\"version\":null", "\"version\":0")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("STALE_UPDATE"));

		setAccess(employeeId, "NONE").andExpect(jsonPath("$.level").value("NONE"));
		as(employeeToken, get(API)).andExpect(status().isForbidden());
		assertThat(userService.get(employeeId).directPermissions()).containsExactly("WORKLOAD_VIEW");
		setAccess(adminId, "NONE").andExpect(status().isConflict());
	}

	@Test
	void attachmentsAndContactsGoThroughTheRecycleBin() throws Exception {
		Long contact = create(adminToken);
		String attached = body(as(adminToken, multipart(API + "/" + contact + "/attachments")
			.file(new MockMultipartFile("file", "card.png", "image/png", new byte[] { 1, 2, 3 })))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].fileName").value("card.png")));
		Number fileId = JsonPath.read(attached, "$[0].fileId");
		Number attachmentId = JsonPath.read(attached, "$[0].id");
		as(adminToken, get(API + "/" + contact + "/attachments/" + fileId)).andExpect(status().isOk());

		as(adminToken, delete(API + "/" + contact + "/attachments/" + fileId)).andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(0));
		as(adminToken, post("/api/recycle-bin/undo").contentType(MediaType.APPLICATION_JSON)
			.content("{\"entityType\":\"CONTACT_ATTACHMENT\",\"entityId\":%s}".formatted(attachmentId)))
			.andExpect(status().isOk());

		as(adminToken, delete(API + "/" + contact)).andExpect(status().isNoContent());
		as(adminToken, get(API + "/" + contact)).andExpect(status().isNotFound());
		Long item = jdbc.queryForObject("SELECT id FROM recycle_bin_items WHERE entity_type = 'POINT_OF_CONTACT' "
				+ "AND entity_id = ?", Long.class, contact);
		as(adminToken, post("/api/recycle-bin/" + item + "/restore")).andExpect(status().isOk());
		as(adminToken, get(API + "/" + contact + "/attachments")).andExpect(jsonPath("$.length()").value(1));
		as(adminToken, get("/api/history/POINT_OF_CONTACT/" + contact)).andExpect(status().isOk());
	}

	private ResultActions setAccess(Long userId, String level) throws Exception {
		return as(adminToken, put(API + "/access/" + userId).contentType(MediaType.APPLICATION_JSON)
			.content("{\"level\":\"" + level + "\"}"));
	}

	private Long create(String token) throws Exception {
		return id(as(token, post(API).contentType(MediaType.APPLICATION_JSON).content(contact()))
			.andExpect(status().isCreated()));
	}

	private String contact() {
		return """
				{"companyName":"Acme %s","serviceName":"Acme Cloud","category":"Software","accountId":"ACC-1",
				"fullName":"Asha Rao","designation":"Billing lead","pocType":"BILLING_CONTACT",
				"email":"Asha@Example.com","phone":"+61 400 000 000","country":"Australia","version":null}
				""".formatted(nonce);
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
