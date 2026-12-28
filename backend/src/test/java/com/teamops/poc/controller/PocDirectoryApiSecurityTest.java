package com.teamops.poc.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import com.teamops.common.security.AuthenticatedUser;
import com.teamops.common.security.JwtTokenService;
import com.teamops.common.security.UserPrincipalService;
import com.teamops.poc.dto.PocDtos.AccessLevel;
import com.teamops.poc.service.PocAccessService;
import com.teamops.poc.service.PocDirectoryService;
import com.teamops.poc.service.PocDirectoryService.Download;
import com.teamops.support.SecuritySliceTest;
import com.teamops.support.SliceAuth;

/** POC_VIEW reads, POC_EDIT with POC_VIEW changes, and only a Super Admin decides who holds them. */
@WebMvcTest(PocDirectoryController.class)
@SecuritySliceTest
class PocDirectoryApiSecurityTest {

	private static final String API = "/api/poc-directory";

	private static final AuthenticatedUser VIEWER = holder(41L, "POC_VIEW");

	private static final AuthenticatedUser EDITOR = holder(42L, "POC_VIEW", "POC_EDIT");

	private static final AuthenticatedUser EDIT_ONLY = holder(43L, "POC_EDIT");

	private static final String BODY = "{\"companyName\":\"Acme\",\"fullName\":\"Asha\",\"pocType\":\"SALES_CONTACT\"}";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtTokenService jwtTokenService;

	@MockitoBean
	private UserPrincipalService userPrincipalService;

	@MockitoBean
	private PocDirectoryService directory;

	@MockitoBean
	private PocAccessService access;

	private static AuthenticatedUser holder(Long id, String... permissions) {
		return new AuthenticatedUser(id, "user" + id + "@teamops.local", "User " + id, 5L, Set.of("EMPLOYEE"),
				SliceAuth.with(SliceAuth.EMPLOYEE_PERMISSIONS, permissions));
	}

	private String bearer(AuthenticatedUser user) {
		return SliceAuth.bearer(jwtTokenService, userPrincipalService, user);
	}

	private static List<AbstractMockHttpServletRequestBuilder<?>> reads() {
		return List.of(get(API), get(API + "/options"), get(API + "/3"), get(API + "/3/attachments"));
	}

	private static List<AbstractMockHttpServletRequestBuilder<?>> changes() {
		return List.of(post(API).contentType(MediaType.APPLICATION_JSON).content(BODY),
				put(API + "/3").contentType(MediaType.APPLICATION_JSON).content(BODY), delete(API + "/3"),
				multipart(API + "/3/attachments").file(new MockMultipartFile("file", "card.png", "image/png", new byte[] { 1 })),
				delete(API + "/3/attachments/9"));
	}

	private static List<AbstractMockHttpServletRequestBuilder<?>> accessRequests() {
		return List.of(get(API + "/access"),
				put(API + "/access/41").contentType(MediaType.APPLICATION_JSON).content("{\"level\":\"EDIT\"}"));
	}

	private void expectForbidden(AuthenticatedUser user, List<AbstractMockHttpServletRequestBuilder<?>> requests)
			throws Exception {
		String token = bearer(user);
		for (var request : requests) {
			mvc.perform(request.header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isForbidden());
		}
	}

	@Test
	void nobodyGetsInWithoutPermission() throws Exception {
		mvc.perform(get(API)).andExpect(status().isUnauthorized());
		for (AuthenticatedUser user : List.of(SliceAuth.EMPLOYEE, SliceAuth.USER_ADMIN, SliceAuth.NOBODY)) {
			expectForbidden(user, reads());
			expectForbidden(user, changes());
			expectForbidden(user, accessRequests());
		}
		verifyNoInteractions(directory, access);
	}

	@Test
	void viewersReadButDoNotChangeAndEditingNeedsBothPermissions() throws Exception {
		when(directory.download(3L, 9L))
			.thenReturn(new Download("card.png", "image/png", 1, new ByteArrayResource(new byte[] { 1 })));
		String token = bearer(VIEWER);
		for (var request : reads()) {
			mvc.perform(request.header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
		}
		mvc.perform(get(API + "/3/attachments/9").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isOk())
			.andExpect(header().string("X-Content-Type-Options", "nosniff"));
		expectForbidden(VIEWER, changes());
		expectForbidden(EDIT_ONLY, reads());
		expectForbidden(EDIT_ONLY, changes());

		String editor = bearer(EDITOR);
		for (var request : changes()) {
			mvc.perform(request.header(HttpHeaders.AUTHORIZATION, editor)).andExpect(status().is2xxSuccessful());
		}
	}

	@Test
	void onlyASuperAdminManagesAccess() throws Exception {
		expectForbidden(EDITOR, accessRequests());
		verifyNoInteractions(access);
		String token = bearer(SliceAuth.SUPER_ADMIN);
		for (var request : accessRequests()) {
			mvc.perform(request.header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
		}
		verify(access).set(eq(41L), eq(AccessLevel.EDIT), eq(SliceAuth.SUPER_ADMIN), any());
	}

	@Test
	void aContactNeedsACompanyANameATypeAndValidEmails() throws Exception {
		mvc.perform(post(API).header(HttpHeaders.AUTHORIZATION, bearer(EDITOR)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"companyName\":\" \",\"email\":\"nope\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.length()").value(4));
		verifyNoInteractions(directory);
	}

}
