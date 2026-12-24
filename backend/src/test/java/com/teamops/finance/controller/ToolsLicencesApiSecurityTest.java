package com.teamops.finance.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.teamops.common.exception.ApiException;
import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.security.JwtTokenService;
import com.teamops.common.security.UserPrincipalService;
import com.teamops.common.web.PageResponse;
import com.teamops.finance.dto.FinanceDtos.RevealedPassword;
import com.teamops.finance.service.ToolsLicenceService;
import com.teamops.module.service.ModuleAccessService;
import com.teamops.support.SecuritySliceTest;
import com.teamops.support.SliceAuth;

/**
 * Tools &amp; Licences is open to every signed-in user, with no module switch; the department scoping and edit checks
 * live in the service ({@code ToolAccess}), so the controller passes the signed-in user through.
 */
@WebMvcTest(controllers = ToolsLicencesController.class)
@SecuritySliceTest
class ToolsLicencesApiSecurityTest {

	private static final String BODY = "{\"name\":\"Canva\",\"departmentId\":5,\"billingCycle\":\"YEARLY\","
			+ "\"password\":\"secret-1\",\"autoRenewal\":true,\"renewalDecision\":\"RENEW\"}";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtTokenService jwtTokenService;

	@MockitoBean
	private UserPrincipalService userPrincipalService;

	@MockitoBean
	private ModuleAccessService moduleAccess;

	@MockitoBean
	private ToolsLicenceService tools;

	private String bearer(AuthenticatedUser user) {
		return SliceAuth.bearer(jwtTokenService, userPrincipalService, user);
	}

	@Test
	void signedOutPeopleGetNothing() throws Exception {
		mvc.perform(get("/api/tools-licences")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/tools-licences/3/password")).andExpect(status().isUnauthorized());
		verifyNoInteractions(tools);
	}

	@Test
	void everyEmployeeListsTheirDepartmentsTools() throws Exception {
		when(tools.search(any(), eq(SliceAuth.NOBODY), any())).thenReturn(new PageResponse<>(List.of(), 0, 25, 0, 0));
		mvc.perform(get("/api/tools-licences").param("billingRegion", "AUSTRALIA")
			.param("renewalDecision", "RENEW")
			.param("autoRenewal", "true")
			.header(HttpHeaders.AUTHORIZATION, bearer(SliceAuth.NOBODY))).andExpect(status().isOk());
		verify(tools).search(any(), eq(SliceAuth.NOBODY), any());
	}

	@Test
	void editsTheServiceRefusesAre403AndBadInputIs400() throws Exception {
		String token = bearer(SliceAuth.EMPLOYEE);
		when(tools.update(eq(3L), any(), eq(SliceAuth.EMPLOYEE), any()))
			.thenThrow(ApiException.forbidden("TOOL_EDIT_FORBIDDEN", "Only the department's managers"));
		mvc.perform(put("/api/tools-licences/3").contentType(MediaType.APPLICATION_JSON)
			.content(BODY)
			.header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("TOOL_EDIT_FORBIDDEN"));
		mvc.perform(post("/api/tools-licences").contentType(MediaType.APPLICATION_JSON)
			.content(BODY.replace("\"YEARLY\"", "\"WEEKLY\""))
			.header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isBadRequest());
		mvc.perform(post("/api/tools-licences").contentType(MediaType.APPLICATION_JSON)
			.content(BODY.replace("\"autoRenewal\"", "\"billingEmail\":\"not-an-email\",\"autoRenewal\""))
			.header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isBadRequest());
	}

	@Test
	void aRevealedPasswordIsNeverCached() throws Exception {
		when(tools.revealPassword(eq(3L), eq(SliceAuth.SUPER_ADMIN), any())).thenReturn(new RevealedPassword("s3cret"));
		mvc.perform(post("/api/tools-licences/3/password").header(HttpHeaders.AUTHORIZATION,
				bearer(SliceAuth.SUPER_ADMIN)))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
			.andExpect(jsonPath("$.password").value("s3cret"));
	}

}
