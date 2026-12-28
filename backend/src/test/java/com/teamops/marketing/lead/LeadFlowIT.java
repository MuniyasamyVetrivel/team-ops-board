package com.teamops.marketing.lead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hamcrest.Matchers;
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
import com.teamops.common.config.BusinessCalendar;
import com.teamops.common.csv.TestWorkbooks;
import com.teamops.department.repository.DepartmentRepository;
import com.teamops.marketing.common.LeadSource;
import com.teamops.marketing.common.MarketingPeriod;
import com.teamops.marketing.lead.entity.LeadSourceType;
import com.teamops.marketing.target.entity.TargetType;
import com.teamops.marketing.target.repository.TargetTypeRepository;
import com.teamops.marketing.target.service.TargetActuals;
import com.teamops.support.IntegrationUsers;
import com.teamops.user.entity.RoleCodes;
import com.teamops.user.repository.UserRepository;
import com.teamops.user.service.UserService;

/**
 * Phase 16 end-to-end against MySQL: leads with their link rules (source, one link, live, not before the campaign),
 * any past month, versioned and audited changes, the summary by source and status,
 * the Website and per-source lead targets computing their actuals, campaign deletion guards, CSV import (with
 * duplicate protection) and export. Leads are owned by a throwaway user and target actuals are compared before and
 * after, so seeded data never changes the checks. Run with: mvnw verify -Pit.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = { "app.dev-seed.enabled=false", "app.scheduling.enabled=false" })
class LeadFlowIT {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private UserService userService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private DepartmentRepository departmentRepository;

	@Autowired
	private BusinessCalendar calendar;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TargetActuals targetActuals;

	@Autowired
	private TargetTypeRepository typeRepository;

	private IntegrationUsers users;

	private Long editorId;

	private Long adminId;

	private String editorToken;

	private String viewerToken;

	private String adminToken;

	private String nonce;

	private LocalDate today;

	@BeforeEach
	void setUp() throws Exception {
		users = new IntegrationUsers(userService, userRepository, departmentRepository);
		// Outside Digital Marketing, so each holds only the permissions granted here (V41 gives DM members all of them).
		editorId = users.create("PRESALES", RoleCodes.EMPLOYEE, "MARKETING_VIEW", "LEAD_VIEW", "LEAD_EDIT", "TARGET_VIEW",
				"CAMPAIGN_VIEW", "CAMPAIGN_EDIT");
		Long viewerId = users.create("PRESALES", RoleCodes.EMPLOYEE, "MARKETING_VIEW", "LEAD_VIEW");
		adminId = users.create("IT", RoleCodes.SUPER_ADMIN);
		editorToken = login(users.email(editorId));
		viewerToken = login(users.email(viewerId));
		adminToken = login(users.email(adminId));
		nonce = "IT-" + Long.toHexString(System.nanoTime()).toUpperCase();
		today = calendar.today();
	}

	@AfterEach
	void cleanUp() {
		jdbc.update("DELETE FROM marketing_leads WHERE owner_id = ? OR created_by IN (?, ?)", editorId, editorId, adminId);
		// Uploaded report rows have no owner; they carry the nonce in their email or company.
		jdbc.update("DELETE FROM marketing_leads WHERE email LIKE ? OR company LIKE ?", "%" + nonce + "%",
				"%" + nonce + "%");
		jdbc.update("DELETE FROM recycle_bin_items WHERE entity_type = 'MARKETING_LEAD' AND deleted_by IN (?, ?)", editorId,
				adminId);
		jdbc.update("DELETE FROM paid_campaigns WHERE owner_id = ?", editorId);
		jdbc.update("DELETE FROM email_campaigns WHERE owner_id = ?", editorId);
		jdbc.update("DELETE FROM content_items WHERE title LIKE ?", nonce + "%");
		jdbc.update("""
				DELETE FROM audit_logs WHERE actor_id IN (?, ?) AND (action LIKE 'LEAD_%' OR action LIKE 'EMAIL_CAMPAIGN_%'
				  OR action LIKE 'PAID_CAMPAIGN_%' OR action = 'CSV_IMPORTED')
				""", editorId, adminId);
		users.deleteAll();
	}

	@Test
	void leadsFollowTheLinkAndMonthRulesAndFeedTheLeadTargets() throws Exception {
		MarketingPeriod current = MarketingPeriod.of(today);
		BigDecimal websiteBefore = actual("WEBSITE_LEADS", current);
		BigDecimal emailBefore = actual("EMAIL_LEADS", current);
		Long emailCampaignId = emailCampaign(nonce + " outreach");
		Long paidCampaignId = id(as(editorToken, post("/api/marketing/paid-campaigns").contentType(MediaType.APPLICATION_JSON)
			.content(paidPlan("ACTIVE"))).andExpect(status().isCreated()), "$.campaign.id");
		Long contentId = content(nonce + " SAP testing post", today);

		// What a lead may not be.
		create(lead("Tomorrow", "ORGANIC", today.plusDays(1), null)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("FUTURE_LEAD_DATE"));
		LocalDate closed = current.plusMonths(-3).firstDay().plusDays(9);
		create(lead("Wrong link", "EMAIL", today, "\"paidCampaignId\":" + paidCampaignId)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("LINK_NOT_ALLOWED"))
			.andExpect(jsonPath("$.message")
				.value("Only LinkedIn campaign, LinkedIn lead form and paid campaign leads can name a paid campaign"));
		create(lead("Two links", "EMAIL", today, "\"emailCampaignId\":" + emailCampaignId + ",\"contentItemId\":" + contentId))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("ONE_LINK"));
		create(lead("Too early", "EMAIL", today.minusDays(1), "\"emailCampaignId\":" + emailCampaignId))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("LEAD_BEFORE_LINK"));

		// Four leads from four sources, three of them naming what brought them in.
		Long emailLead = id(create(lead("Anita Rao", "EMAIL", today, "\"emailCampaignId\":" + emailCampaignId))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.code").value(Matchers.startsWith("LEAD-")))
			.andExpect(jsonPath("$.link.kind").value("EMAIL_CAMPAIGN"))
			.andExpect(jsonPath("$.link.id").value(emailCampaignId))
			.andExpect(jsonPath("$.status").value("NEW")), "$.id");
		Long linkedinLead = id(create(lead("Vikram Iyer", "LINKEDIN", today, "\"paidCampaignId\":" + paidCampaignId))
			.andExpect(status().isCreated()), "$.id");
		create(lead("Meera Menon", "BLOG", today, "\"contentItemId\":" + contentId)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.link.name").value(nonce + " SAP testing post"));
		Long organicLead = id(create(lead("Rahul Sharma", "ORGANIC", today, null)).andExpect(status().isCreated()), "$.id");

		// Brief section 44: the month by source, by status, and what brought leads in.
		as(editorToken, get("/api/marketing/leads/summary").param("ownerId", editorId.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(4))
			.andExpect(jsonPath("$.bySource.length()").value(8))
			.andExpect(jsonPath("$.bySource[?(@.source == 'EMAIL')].leads").value(Matchers.contains(1)))
			.andExpect(jsonPath("$.bySource[?(@.source == 'WEBSITE')].leads").value(Matchers.contains(0)))
			.andExpect(jsonPath("$.byStatus[?(@.status == 'NEW')].leads").value(Matchers.contains(4)))
			.andExpect(jsonPath("$.convertedPct").value(0.0))
			.andExpect(jsonPath("$.topLinks.length()").value(3))
			.andExpect(jsonPath("$.targetsVisible").value(true));
		as(viewerToken, get("/api/marketing/leads/summary").param("ownerId", editorId.toString()))
			.andExpect(jsonPath("$.targetsVisible").value(false))
			.andExpect(jsonPath("$.totalTarget").isEmpty());
		as(viewerToken, get("/api/marketing/leads/trend").param("ownerId", editorId.toString()).param("months", "3"))
			.andExpect(jsonPath("$.months.length()").value(3))
			.andExpect(jsonPath("$.months[2].total").value(4))
			.andExpect(jsonPath("$.months[2].bySource.LINKEDIN").value(1))
			.andExpect(jsonPath("$.months[0].total").value(0));
		// The annual overview: all twelve months at once.
		String month = "$.months[%d]".formatted(today.getMonthValue() - 1);
		as(viewerToken, get("/api/marketing/leads/annual").param("ownerId", editorId.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.year").value(today.getYear()))
			.andExpect(jsonPath("$.months.length()").value(12))
			.andExpect(jsonPath(month + ".total").value(4))
			.andExpect(jsonPath(month + ".bySource.LINKEDIN").value(1))
			.andExpect(jsonPath("$.total").value(4))
			.andExpect(jsonPath("$.bySource.EMAIL").value(1))
			.andExpect(jsonPath("$.byStatus[?(@.status == 'NEW')].leads").value(Matchers.contains(4)))
			.andExpect(jsonPath("$.topLinks.length()").value(3))
			.andExpect(jsonPath("$.previousYearTotal").value(0))
			.andExpect(jsonPath("$.allTimeTotal").value(4));
		as(viewerToken, get("/api/marketing/leads/annual").param("ownerId", editorId.toString())
			.param("year", String.valueOf(today.getYear() + 1))).andExpect(jsonPath("$.total").value(0))
			.andExpect(jsonPath("$.convertedPct").isEmpty())
			.andExpect(jsonPath("$.previousYearTotal").value(4));

		// The Website Leads and Email Leads targets now count leads.
		assertThat(actual("WEBSITE_LEADS", current)).isEqualByComparingTo(websiteBefore.add(BigDecimal.valueOf(4)));
		assertThat(actual("EMAIL_LEADS", current)).isEqualByComparingTo(emailBefore.add(BigDecimal.ONE));
		as(editorToken, get("/api/marketing/target-types"))
			.andExpect(jsonPath("$[?(@.code == 'WEBSITE_LEADS')].automatic").value(Matchers.contains(true)))
			.andExpect(jsonPath("$[?(@.code == 'LINKEDIN_LEADS')].automatic").value(Matchers.contains(true)));

		// Filters and the link picker.
		as(viewerToken, get("/api/marketing/leads").param("paidCampaignId", paidCampaignId.toString()))
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].id").value(linkedinLead));
		as(viewerToken, get("/api/marketing/leads/link-options").param("kind", "EMAIL_CAMPAIGN").param("search", nonce))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(emailCampaignId));

		// Campaigns that leads name are kept.
		as(editorToken, put("/api/marketing/email-campaigns/" + emailCampaignId).contentType(MediaType.APPLICATION_JSON)
			.content(emailCampaignJson(nonce + " outreach", "DRAFT").replace("{", "{\"version\":0,")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CAMPAIGN_HAS_LEADS"));
		as(editorToken, put("/api/marketing/paid-campaigns/" + paidCampaignId).contentType(MediaType.APPLICATION_JSON)
			.content(paidPlan("DRAFT").replace("{", "{\"version\":0,")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CAMPAIGN_HAS_LEADS"));
		as(editorToken, delete("/api/marketing/paid-campaigns/" + paidCampaignId)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CAMPAIGN_HAS_LEADS"));

		// Changes are versioned, checked and audited.
		as(editorToken, put("/api/marketing/leads/" + emailLead).contentType(MediaType.APPLICATION_JSON)
			.content(lead("Anita Rao", "ORGANIC", today, "\"emailCampaignId\":" + emailCampaignId).replace("{", "{\"version\":4,")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("STALE_UPDATE"));
		as(editorToken, put("/api/marketing/leads/" + emailLead).contentType(MediaType.APPLICATION_JSON)
			.content(lead("Anita Rao", "ORGANIC", today, "\"emailCampaignId\":" + emailCampaignId).replace("{", "{\"version\":0,")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("LINK_NOT_ALLOWED"));
		as(editorToken, put("/api/marketing/leads/" + emailLead).contentType(MediaType.APPLICATION_JSON)
			.content(lead("Anita Rao", "ORGANIC", today, null).replace("{", "{\"version\":0,")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.source").value("ORGANIC"))
			.andExpect(jsonPath("$.link").isEmpty());
		assertThat(jdbc.queryForObject("SELECT details FROM audit_logs WHERE action = 'LEAD_UPDATED' AND entity_id = ?",
				String.class, emailLead)).contains("\"sourceType\"").contains("EMAIL_CAMPAIGN:" + emailCampaignId);
		as(editorToken, put("/api/marketing/leads/" + emailLead + "/status").contentType(MediaType.APPLICATION_JSON)
			.content("{\"version\":1,\"status\":\"CONVERTED\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CONVERTED"));
		assertThat(jdbc.queryForObject("SELECT details FROM audit_logs WHERE action = 'LEAD_STATUS_CHANGED' AND entity_id = ?",
				String.class, emailLead)).contains("CONVERTED");
		as(editorToken, get("/api/marketing/leads/summary").param("ownerId", editorId.toString()))
			.andExpect(jsonPath("$.convertedPct").value(25.0))
			.andExpect(jsonPath("$.topLinks.length()").value(2));
		assertThat(actual("EMAIL_LEADS", current)).isEqualByComparingTo(emailBefore);

		as(viewerToken, delete("/api/marketing/leads/" + organicLead)).andExpect(status().isForbidden());
		as(editorToken, delete("/api/marketing/leads/" + organicLead)).andExpect(status().isNoContent());
		assertThat(actual("WEBSITE_LEADS", current)).isEqualByComparingTo(websiteBefore.add(BigDecimal.valueOf(3)));

		// Leads are not month-locked: any editor adds, moves, marks and deletes them in any past month.
		Long late = id(create(lead("Late entry", "ORGANIC", closed, null)).andExpect(status().isCreated()), "$.id");
		LocalDate older = closed.minusYears(2);
		as(editorToken, put("/api/marketing/leads/" + late).contentType(MediaType.APPLICATION_JSON)
			.content(lead("Late entry", "ORGANIC", older, null).replace("{", "{\"version\":0,"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.leadDate").value(older.toString()));
		as(editorToken, put("/api/marketing/leads/" + late + "/status").contentType(MediaType.APPLICATION_JSON)
			.content("{\"version\":1,\"status\":\"SPAM\"}")).andExpect(status().isOk());
		as(editorToken, delete("/api/marketing/leads/" + late)).andExpect(status().isNoContent());
	}

	@Test
	void companyOnlyLeadsSourceDetailsFollowUpAndSpam() throws Exception {
		MarketingPeriod current = MarketingPeriod.of(today);
		BigDecimal websiteBefore = actual("WEBSITE_LEADS", current);

		// docs/leads-feature: a company-only lead needs a company and keeps only the company fields.
		create("""
				{"recordType":"COMPANY","name":"Someone","sourceType":"WEBSITE_VISITOR","leadDate":"%s","ownerId":%d}
				""".formatted(today, editorId)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("COMPANY_REQUIRED"));
		create("""
				{"recordType":"INDIVIDUAL","company":"Acme","sourceType":"WEBSITE_VISITOR","leadDate":"%s","ownerId":%d}
				""".formatted(today, editorId)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("NAME_REQUIRED"));
		Long company = id(create("""
				{"recordType":"COMPANY","name":"Dropped","email":"dropped@acme.example","company":"%s Pty Ltd",
				 "companyWebsite":"https://acme.example","country":"Australia","sourceType":"WEBSITE_VISITOR",
				 "sourceFields":{"landingPage":"/sap-testing","pagesVisited":"/pricing","referredBy":"Not asked"},
				 "leadDate":"%s","receivedTime":"00:00","ownerId":%d}
				""".formatted(nonce, today, editorId)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.recordType").value("COMPANY"))
			.andExpect(jsonPath("$.name").isEmpty())
			.andExpect(jsonPath("$.email").isEmpty())
			.andExpect(jsonPath("$.displayName").value(nonce + " Pty Ltd"))
			.andExpect(jsonPath("$.source").value("WEBSITE"))
			.andExpect(jsonPath("$.sourceFields.landingPage").value("/sap-testing"))
			.andExpect(jsonPath("$.sourceFields.referredBy").isEmpty())
			.andExpect(jsonPath("$.receivedTime").value(Matchers.startsWith("00:00")))
			.andExpect(jsonPath("$.followUpStatus").value("NOT_STARTED")), "$.id");

		// Not contacted in the future.
		create(lead("Contacted later", "REFERRAL", today, "\"lastContactedAt\":\"2999-01-01T00:00:00Z\""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("FUTURE_LAST_CONTACTED"));

		// A referral with its follow-up and both teams' notes.
		Long referral = id(create(lead("Priya Nair", "REFERRAL", today, """
				"designation":"QA Lead","sourceFields":{"referredBy":"Rakesh"},"status":"QUALIFIED",
				"followUpStatus":"SCHEDULED","lastContactedAt":"2026-01-05T04:30:00Z","notes":"Met at the stall",
				"salesUpdate":"Demo booked"
				""".strip())).andExpect(status().isCreated())
			.andExpect(jsonPath("$.sourceFields.referredBy").value("Rakesh"))
			.andExpect(jsonPath("$.followUpStatus").value("SCHEDULED"))
			.andExpect(jsonPath("$.lastContactedAt").value("2026-01-05T04:30:00Z"))
			.andExpect(jsonPath("$.salesUpdate").value("Demo booked")), "$.id");
		as(viewerToken, get("/api/marketing/leads").param("ownerId", editorId.toString()).param("followUp", "SCHEDULED"))
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].id").value(referral));
		as(viewerToken, get("/api/marketing/leads").param("ownerId", editorId.toString())
			.param("sourceType", "WEBSITE_VISITOR")).andExpect(jsonPath("$.content[0].id").value(company));
		as(viewerToken, get("/api/marketing/leads").param("ownerId", editorId.toString()).param("source", "WEBSITE"))
			.andExpect(jsonPath("$.content[*].id").value(Matchers.hasItem(company.intValue())))
			.andExpect(jsonPath("$.content[*].id").value(Matchers.not(Matchers.hasItem(referral.intValue()))));
		long counted = JsonPath.<Integer>read(as(editorToken, get("/api/marketing/leads/summary")
			.param("ownerId", editorId.toString())).andReturn().getResponse().getContentAsString(), "$.total");

		// Spam is kept but is not a lead.
		as(editorToken, put("/api/marketing/leads/" + company + "/status").contentType(MediaType.APPLICATION_JSON)
			.content("{\"version\":0,\"status\":\"SPAM\"}")).andExpect(status().isOk());
		as(editorToken, get("/api/marketing/leads/summary").param("ownerId", editorId.toString()))
			.andExpect(jsonPath("$.total").value(counted - 1))
			.andExpect(jsonPath("$.byStatus[?(@.status == 'SPAM')].leads").value(Matchers.contains(1)));
		assertThat(actual("WEBSITE_LEADS", current)).isEqualByComparingTo(websiteBefore.add(BigDecimal.valueOf(counted - 1)));
	}

	@Test
	void csvImportAddsLeadsOnceAndExportListsThem() throws Exception {
		String campaign = nonce + " webinar";
		Long emailCampaignId = emailCampaign(campaign);
		String owner = users.email(editorId);
		String header = "name,source,lead_date,company,email,campaign,owner_email,external_id\n";

		as(editorToken, multipart("/api/marketing/imports/marketing-leads/preview").file(csv(header + """
				Anita Rao,EMAIL,%1$s,Acme,anita@%2$s.example,%3$s,%4$s,%2$s-1
				Future Lead,ORGANIC,%5$s,Acme,future@%2$s.example,,%4$s,%2$s-2
				Organic With Campaign,ORGANIC,%1$s,Acme,organic@%2$s.example,%3$s,%4$s,%2$s-3
				Unknown Campaign,EMAIL,%1$s,Acme,unknown@%2$s.example,No such campaign %2$s,%4$s,%2$s-4
				Old Lead,ORGANIC,%6$s,Acme,old@%2$s.example,,%4$s,%2$s-5
				""".formatted(today, nonce, campaign, owner, today.plusDays(1),
				MarketingPeriod.of(today).plusMonths(-3).firstDay().plusDays(9)))))
			.andExpect(status().isOk())
			// Any past month takes leads.
			.andExpect(jsonPath("$.validCount").value(2))
			.andExpect(jsonPath("$.invalidCount").value(3))
			.andExpect(jsonPath("$.invalidRows[0].errors[0].column").value("lead_date"))
			.andExpect(jsonPath("$.invalidRows[1].errors[0].column").value("campaign"))
			.andExpect(jsonPath("$.invalidRows[2].errors[0].column").value("campaign"));

		MockMultipartFile file = csv(header + "Anita Rao,EMAIL,%s,Acme,anita@%s.example,%s,%s,%s-1\n"
			.formatted(today, nonce, campaign, owner, nonce));
		String preview = as(editorToken, multipart("/api/marketing/imports/marketing-leads/preview").file(file))
			.andReturn().getResponse().getContentAsString();
		as(editorToken, multipart("/api/marketing/imports/marketing-leads/commit").file(file)
			.param("checksum", (String) JsonPath.read(preview, "$.checksum"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.imported").value(1));
		assertThat(jdbc.queryForMap("SELECT provider, email_campaign_id, status FROM marketing_leads WHERE external_id = ?",
				nonce + "-1")).containsEntry("provider", "CSV")
			.containsEntry("email_campaign_id", emailCampaignId)
			.containsEntry("status", "NEW");

		// Already imported (by external id); the same person another way on the same date is another visit.
		as(editorToken, multipart("/api/marketing/imports/marketing-leads/preview").file(csv(header + """
				Anita Rao,EMAIL,%1$s,Acme,anita@%2$s.example,%3$s,%4$s,%2$s-1
				Anita Rao,ORGANIC,%1$s,Acme,anita@%2$s.example,,%4$s,
				""".formatted(today, nonce, campaign, owner)))).andExpect(jsonPath("$.validCount").value(1))
			.andExpect(jsonPath("$.invalidCount").value(1))
			.andExpect(jsonPath("$.invalidRows[0].errors[0].message").value("This lead was already imported"));

		String csv = as(viewerToken, get("/api/marketing/leads/export").param("ownerId", editorId.toString()))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(csv).contains("INDIVIDUAL,Anita Rao,,Acme,anita@" + nonce.toLowerCase() + ".example")
			.contains("," + today + ",,EMAIL_CAMPAIGN,EMAIL,")
			.contains("," + campaign + ",NEW,Yes,NOT_STARTED,")
			.startsWith("﻿Lead ID,Lead type,Record type,");
	}

	@Test
	void uploadedLeadsOfAClosedMonthAreSelectedAndDeletedTogether() throws Exception {
		LocalDate closed = MarketingPeriod.of(today).plusMonths(-3).firstDay().plusDays(4);
		String header = "name,source,lead_date,company,email,external_id\n";
		MockMultipartFile file = csv(header + """
				Old One,ORGANIC,%1$s,%2$s Ltd,one@%2$s.example,%2$s-1
				Old Two,ORGANIC,%1$s,%2$s Ltd,two@%2$s.example,%2$s-2
				""".formatted(closed, nonce));
		String preview = as(editorToken, multipart("/api/marketing/imports/marketing-leads/preview").file(file))
			.andExpect(jsonPath("$.validCount").value(2))
			.andReturn().getResponse().getContentAsString();
		as(editorToken, multipart("/api/marketing/imports/marketing-leads/commit").file(file)
			.param("checksum", (String) JsonPath.read(preview, "$.checksum"))).andExpect(jsonPath("$.imported").value(2));
		// Entered by hand in the same old month: deleted like the rest.
		Long byHand = id(as(editorToken, post("/api/marketing/leads").contentType(MediaType.APPLICATION_JSON)
			.content(lead("Hand Entry", "ORGANIC", closed, null).replace("Acme Manufacturing", nonce + " Ltd")))
			.andExpect(status().isCreated()), "$.id");

		String ids = as(editorToken, get("/api/marketing/leads/ids").param("search", nonce))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(3))
			.andExpect(jsonPath("$.truncated").value(false))
			.andReturn().getResponse().getContentAsString();
		List<Integer> all = JsonPath.read(ids, "$.ids");
		as(editorToken, get("/api/marketing/leads").param("search", nonce).param("sort", "name,asc"))
			.andExpect(jsonPath("$.content[0].name").value("Hand Entry"));

		String body = "{\"ids\":" + all.toString().replace("]", ",999999999]") + "}";
		as(viewerToken, post("/api/marketing/leads/bulk-delete").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isForbidden());
		as(editorToken, post("/api/marketing/leads/bulk-delete").contentType(MediaType.APPLICATION_JSON)
			.content("{\"ids\":[]}")).andExpect(status().isBadRequest());
		String result = as(editorToken, post("/api/marketing/leads/bulk-delete").contentType(MediaType.APPLICATION_JSON)
			.content(body)).andExpect(status().isOk())
			.andExpect(jsonPath("$.deletedIds.length()").value(3))
			.andExpect(jsonPath("$.deletedIds").value(Matchers.hasItem(byHand.intValue())))
			.andExpect(jsonPath("$.skipped.length()").value(1))
			.andExpect(jsonPath("$.skipped[0].id").value(999999999))
			.andReturn().getResponse().getContentAsString();
		as(editorToken, get("/api/marketing/leads").param("search", nonce))
			.andExpect(jsonPath("$.totalElements").value(0));
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE actor_id = ? AND action = 'LEAD_DELETED'",
				Integer.class, editorId)).isEqualTo(3);

		// Each comes back with Undo, like a single delete.
		Integer first = JsonPath.read(result, "$.deletedIds[0]");
		as(editorToken, post("/api/recycle-bin/undo").contentType(MediaType.APPLICATION_JSON)
			.content("{\"entityType\":\"MARKETING_LEAD\",\"entityId\":" + first + "}")).andExpect(status().isOk());
		as(editorToken, get("/api/marketing/leads").param("search", nonce))
			.andExpect(jsonPath("$.totalElements").value(1));
	}

	@Test
	void everyVisitOfTheSamePersonCountsAndRepeatVisitorsAreListed() throws Exception {
		MarketingPeriod current = MarketingPeriod.of(today);
		LocalDate first = current.plusMonths(-2).firstDay().plusDays(16);
		LocalDate second = current.plusMonths(-1).firstDay().plusDays(16);
		String domain = nonce.toLowerCase() + ".example";
		DateTimeFormatter dayFirst = DateTimeFormatter.ofPattern("dd/MM/yyyy");
		String header = "First Name,Last Name,Company Name,Lead Email,Audience Action,Engagement Date\n";
		// The CSV as Excel saves it with Indian or Australian settings. Row 5 copies row 2; row 6 is the same day, clicked.
		MockMultipartFile report = csv(header + """
				Anita,Rao,%1$s Acme,anita@%2$s,Opened,%3$s
				Anita,Rao,%1$s Acme,ANITA@%2$s,Opened,%4$s
				Ben,Lee,%1$s Globex,ben@%2$s,Opened,%3$s
				Anita,Rao,%1$s Acme,anita@%2$s,Opened,%3$s
				Anita,Rao,%1$s Acme,anita@%2$s,Opened/Clicked,%4$s
				""".formatted(nonce, domain, dayFirst.format(first), dayFirst.format(second)));
		String preview = as(editorToken, multipart("/api/marketing/imports/email-campaign-leads/preview").file(report)
			.param("option.campaignName", nonce)).andExpect(status().isOk())
			.andExpect(jsonPath("$.validCount").value(4))
			.andExpect(jsonPath("$.invalidCount").value(1))
			.andExpect(jsonPath("$.invalidRows[0].errors[0].message").value("Duplicate of row 2"))
			.andReturn().getResponse().getContentAsString();
		as(editorToken, multipart("/api/marketing/imports/email-campaign-leads/commit").file(report)
			.param("checksum", (String) JsonPath.read(preview, "$.checksum"))
			.param("skipInvalid", "true")
			.param("option.campaignName", nonce)).andExpect(status().isOk())
			.andExpect(jsonPath("$.imported").value(4));
		// The same file again is not four more visits.
		as(editorToken, multipart("/api/marketing/imports/email-campaign-leads/preview").file(report)
			.param("option.campaignName", nonce)).andExpect(jsonPath("$.validCount").value(0));
		// Then a website visit, entered by hand; and a job enquiry and spam, which count nowhere.
		String visit = """
				{"leadType":"%s","recordType":"INDIVIDUAL","name":"Anita Rao","email":"anita@%s","phone":"555 0100",
				 "sourceType":"WEBSITE_VISITOR","leadDate":"%s","status":"%s"}
				""";
		create(visit.formatted("PROSPECTIVE", domain, today, "NEW")).andExpect(status().isCreated());
		create(visit.formatted("JOB_ENQUIRY", domain, today, "NEW")).andExpect(status().isCreated());
		create(visit.formatted("PROSPECTIVE", domain, today, "SPAM")).andExpect(status().isCreated());

		as(viewerToken, get("/api/marketing/leads/repeat-visitors").param("search", domain)).andExpect(status().isOk())
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].displayName").value("Anita Rao"))
			.andExpect(jsonPath("$.content[0].company").value(nonce + " Acme"))
			.andExpect(jsonPath("$.content[0].phone").value("555 0100"))
			.andExpect(jsonPath("$.content[0].visitCount").value(4))
			.andExpect(jsonPath("$.content[0].firstDate").value(first.toString()))
			.andExpect(jsonPath("$.content[0].lastDate").value(today.toString()))
			.andExpect(jsonPath("$.content[0].ways[0].sourceType").value("EMAIL_CAMPAIGN"))
			.andExpect(jsonPath("$.content[0].ways[0].engagement").value("OPENED"))
			.andExpect(jsonPath("$.content[0].ways[0].visits").value(2))
			.andExpect(jsonPath("$.content[0].ways.length()").value(3))
			.andExpect(jsonPath("$.content[0].visits[0].sourceType").value("WEBSITE_VISITOR"))
			.andExpect(jsonPath("$.content[0].visits[3].date").value(first.toString()));
		as(viewerToken, get("/api/marketing/leads/repeat-visitors").param("ownerId", editorId.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void promotionalAndJobEnquiriesAreKeptFilteredAndDownloadedButNeverCounted() throws Exception {
		MarketingPeriod current = MarketingPeriod.of(today);
		BigDecimal websiteBefore = actual("WEBSITE_LEADS", current);
		long totalBefore = summaryTotal();
		LocalDate closed = current.plusMonths(-3).firstDay().plusDays(4);

		// An enquiry of an earlier month.
		Long job = id(create(typed("JOB_ENQUIRY", "Job Seeker", closed)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.leadType").value("JOB_ENQUIRY"))
			.andExpect(jsonPath("$.counted").value(false)), "$.id");
		create(typed("JOB_ENQUIRY", "Too Early", today.plusDays(1))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("FUTURE_LEAD_DATE"));
		Long promo = id(create(typed("PROMOTIONAL_ENQUIRY", "Agency Pitch", today)).andExpect(status().isCreated()),
				"$.id");
		assertThat(actual("WEBSITE_LEADS", current)).isEqualByComparingTo(websiteBefore);
		assertThat(summaryTotal()).isEqualTo(totalBefore);

		create(typed("PROSPECTIVE", "Real Buyer", today)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.counted").value(true));
		assertThat(actual("WEBSITE_LEADS", current)).isEqualByComparingTo(websiteBefore.add(BigDecimal.ONE));
		assertThat(summaryTotal()).isEqualTo(totalBefore + 1);

		// Filters: by type, and by a date range.
		as(viewerToken, get("/api/marketing/leads").param("ownerId", editorId.toString())
			.param("leadType", "JOB_ENQUIRY", "PROMOTIONAL_ENQUIRY"))
			.andExpect(jsonPath("$.content[*].id").value(Matchers.containsInAnyOrder(job.intValue(), promo.intValue())));
		as(viewerToken, get("/api/marketing/leads").param("ownerId", editorId.toString())
			.param("from", closed.toString())
			.param("to", closed.toString())).andExpect(jsonPath("$.content[*].id").value(Matchers.contains(job.intValue())));
		as(viewerToken, get("/api/marketing/leads").param("from", today.toString()).param("to", closed.toString()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));

		// The download takes the same filters and is named after them.
		String csv = as(viewerToken, get("/api/marketing/leads/export").param("ownerId", editorId.toString())
			.param("leadType", "JOB_ENQUIRY")
			.param("from", closed.toString())
			.param("to", today.toString())).andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
					Matchers.containsString("leads-job-enquiry-from-" + closed + "-to-" + today + ".csv")))
			.andReturn()
			.getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		assertThat(csv).contains(",JOB_ENQUIRY,INDIVIDUAL,Job Seeker,")
			.contains(",No,")
			.doesNotContain("Agency Pitch")
			.doesNotContain("Real Buyer");
	}

	@Test
	void anEmailCampaignReportWorkbookImportsEveryContactWithItsEngagement() throws Exception {
		String campaign = nonce + " SAP 5";
		double serial = ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), today);
		String domain = nonce.toLowerCase() + ".example";
		String clickedPages = "https://tritusa.com.au/\nhttps://tritusa.com.au/contact-us/";
		// The report's own headers, with "Lead Clicked Source URL" and "Audience Action" holding each other's values.
		List<Object> header = List.of("First Name", "Last Name", "Company Name", "Lead Email", "Job title", "LinkedIn ",
				"Lead Clicked Source URL", "Engagement Date", "Audience Action", "Phone", "Location");
		MockMultipartFile report = workbook("Email Campaign SAP 5 Reports.xlsx", TestWorkbooks.of(List.of(header,
				List.of("Anita", "Rao", "Acme", "anita@" + domain, "Head of QA", "NA", "Opened",
						TestWorkbooks.date(serial), "NA", "NA", "Australia"),
				List.of("Ben", "Lee", "Globex", "ben@" + domain, "CIO", "https://www.linkedin.com/in/ben",
						"Opened/Clicked", TestWorkbooks.date(serial), clickedPages, "NA", "United States"),
				List.of("Anita", "Rao", "Acme", "ANITA@" + domain, "Head of QA", "NA", "Opened",
						TestWorkbooks.date(serial), "NA", "NA", "Australia"))));

		as(editorToken, multipart("/api/marketing/imports/email-campaign-leads/preview").file(report))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("IMPORT_OPTION_REQUIRED"));
		String preview = as(editorToken, multipart("/api/marketing/imports/email-campaign-leads/preview").file(report)
			.param("option.campaignName", campaign)).andExpect(status().isOk())
			.andExpect(jsonPath("$.validCount").value(2))
			.andExpect(jsonPath("$.invalidCount").value(1))
			.andExpect(jsonPath("$.invalidRows[0].errors[0].message").value("Duplicate of row 2"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		String checksum = JsonPath.read(preview, "$.checksum");

		// The options are part of what was checked: the same file as job enquiries needs its own preview.
		as(editorToken, multipart("/api/marketing/imports/email-campaign-leads/commit").file(report)
			.param("checksum", checksum)
			.param("skipInvalid", "true")
			.param("option.campaignName", campaign)
			.param("option.leadType", "JOB_ENQUIRY")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("IMPORT_FILE_CHANGED"));
		as(editorToken, multipart("/api/marketing/imports/email-campaign-leads/commit").file(report)
			.param("checksum", checksum)
			.param("skipInvalid", "true")
			.param("option.campaignName", campaign)).andExpect(status().isOk())
			.andExpect(jsonPath("$.imported").value(2));

		Map<String, Object> ben = jdbc.queryForMap("""
				SELECT lead_type, record_type, name, designation, source_type, email_engagement, campaign_name,
				       pages_visited, country, provider, lead_date, status
				FROM marketing_leads WHERE email = ?""", "ben@" + domain);
		assertThat(ben).containsEntry("lead_type", "PROSPECTIVE")
			.containsEntry("record_type", "INDIVIDUAL")
			.containsEntry("name", "Ben Lee")
			.containsEntry("designation", "CIO")
			.containsEntry("source_type", "EMAIL_CAMPAIGN")
			.containsEntry("email_engagement", "CLICKED")
			.containsEntry("campaign_name", campaign)
			.containsEntry("pages_visited", clickedPages)
			.containsEntry("country", "United States")
			.containsEntry("provider", "EMAIL_REPORT")
			.containsEntry("status", "NEW");
		assertThat(ben.get("lead_date")).hasToString(today.toString());
		assertThat(jdbc.queryForMap("SELECT email_engagement, phone, linkedin_url FROM marketing_leads WHERE email = ?",
				"anita@" + domain)).containsEntry("email_engagement", "OPENED")
			.containsEntry("phone", null)
			.containsEntry("linkedin_url", null);
		as(viewerToken, get("/api/marketing/leads").param("search", domain).param("engagement", "CLICKED")
			.param("from", today.toString())).andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].emailEngagement").value("CLICKED"));

		// Uploading the same report again adds nothing.
		as(editorToken, multipart("/api/marketing/imports/email-campaign-leads/preview").file(report)
			.param("option.campaignName", campaign)).andExpect(jsonPath("$.validCount").value(0));
	}

	@Test
	void anRb2bWorkbookImportsCompanyAndPersonalVisitorsFromBothSheets() throws Exception {
		LocalDate yesterday = today.minusDays(1);
		String visit = yesterday.format(DateTimeFormatter.ofPattern("MM/dd/yyyy")) + " 12:44 AM EDT";
		Map<String, List<List<Object>>> sheets = new LinkedHashMap<>();
		sheets.put("Company Level Vistors", List.of(
				List.of("Company Name", "Industry", "Visitor Location", "Employees count", "Company Website",
						"Company Linkedin URL", "Company Location", "Source ", "Pages Visited", "Date and Time"),
				List.of(nonce + " Northwind Learning ", "E-Learning Providers", "Riverside, OH", TestWorkbooks.number("1001"),
						"northwind.example", "https://www.linkedin.com/company/northwind-learning", "Springfield, MA", "Google",
						"https://tritusa.com.au/sap-testing/\nhttps://tritusa.com.au/contact-us/", visit)));
		sheets.put("Personal Level Vistors", List.of(
				List.of("First Name", "Last Name", "Work Email", "Phone Number", "Job Title", "Company Name", "LinkedIn",
						"Visitor Location", "Source ", "Pages Visited"),
				List.of("Sam", "Ortiz", "sam@" + nonce.toLowerCase() + ".example", "NA", "IT Director", nonce + " Contoso College",
						"https://www.linkedin.com/in/sam", "Lakeview, CA", "LinkedIn", "https://tritusa.com.au/")));
		sheets.put("Notes", List.of(List.of("Exported from RB2B")));
		MockMultipartFile report = workbook("Tritusa_RB2B_Vistors & Personal_Leads.xlsx", TestWorkbooks.of(sheets));

		String preview = as(editorToken, multipart("/api/marketing/imports/rb2b-leads/preview").file(report)
			.param("option.leadType", "PROSPECTIVE")).andExpect(status().isOk())
			.andExpect(jsonPath("$.validCount").value(2))
			.andExpect(jsonPath("$.sheets").value(Matchers.contains("Company Level Vistors", "Personal Level Vistors")))
			.andExpect(jsonPath("$.ignoredSheets").value(Matchers.contains("Notes")))
			.andExpect(jsonPath("$.validRows[0].sheet").value("Company Level Vistors"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		as(editorToken, multipart("/api/marketing/imports/rb2b-leads/commit").file(report)
			.param("checksum", (String) JsonPath.read(preview, "$.checksum"))
			.param("option.leadType", "PROSPECTIVE")).andExpect(status().isOk())
			.andExpect(jsonPath("$.imported").value(2));

		Map<String, Object> company = jdbc.queryForMap("""
				SELECT record_type, industry, company_size, location, company_location, company_website, source_type,
				       traffic_source, landing_page, provider, lead_date, id
				FROM marketing_leads WHERE company = ?""", nonce + " Northwind Learning");
		assertThat(company).containsEntry("record_type", "COMPANY")
			.containsEntry("industry", "E-Learning Providers")
			.containsEntry("company_size", "1001")
			.containsEntry("location", "Riverside, OH")
			.containsEntry("company_location", "Springfield, MA")
			.containsEntry("company_website", "https://northwind.example")
			.containsEntry("source_type", "TRACKING_TOOL")
			.containsEntry("traffic_source", "Google")
			.containsEntry("landing_page", "https://tritusa.com.au/sap-testing/")
			.containsEntry("provider", "RB2B");
		// 12:44 AM EDT (UTC-4) is 10:14 in Kolkata, the same day.
		assertThat(company.get("lead_date")).hasToString(yesterday.toString());
		as(viewerToken, get("/api/marketing/leads/" + company.get("id")))
			.andExpect(jsonPath("$.receivedTime").value(Matchers.startsWith("10:14")));
		Map<String, Object> person = jdbc.queryForMap("""
				SELECT record_type, name, designation, location, traffic_source, lead_date
				FROM marketing_leads WHERE company = ?""", nonce + " Contoso College");
		assertThat(person).containsEntry("record_type", "INDIVIDUAL")
			.containsEntry("name", "Sam Ortiz")
			.containsEntry("designation", "IT Director")
			.containsEntry("location", "Lakeview, CA")
			.containsEntry("traffic_source", "LinkedIn");
		// The personal sheet has no date: it takes the upload's date, today by default.
		assertThat(person.get("lead_date")).hasToString(today.toString());
	}

	private long summaryTotal() throws Exception {
		return JsonPath.<Integer>read(as(editorToken, get("/api/marketing/leads/summary")
			.param("ownerId", editorId.toString())).andReturn().getResponse().getContentAsString(), "$.total");
	}

	/** An individual website-form lead of the given type. */
	private String typed(String leadType, String name, LocalDate date) {
		return """
				{"leadType":"%s","recordType":"INDIVIDUAL","name":"%s","sourceType":"WEBSITE_FORM_SUBMISSION",
				 "leadDate":"%s","ownerId":%d}
				""".formatted(leadType, name, date, editorId);
	}

	private static MockMultipartFile workbook(String name, byte[] bytes) {
		return new MockMultipartFile("file", name, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
				bytes);
	}

	private BigDecimal actual(String typeCode, MarketingPeriod period) {
		TargetType type = typeRepository.findAllByOrderByPositionAscNameAsc()
			.stream()
			.filter(t -> t.getCode().equals(typeCode))
			.findFirst()
			.orElseThrow();
		return targetActuals.computed(type, period, period).get(period);
	}

	private Long emailCampaign(String name) throws Exception {
		return id(as(editorToken, post("/api/marketing/email-campaigns").contentType(MediaType.APPLICATION_JSON)
			.content(emailCampaignJson(name, "SENT"))).andExpect(status().isCreated()), "$.id");
	}

	private String emailCampaignJson(String name, String status) {
		boolean sent = status.equals("SENT");
		return """
				{"name":"%s","campaignType":"LEAD_GENERATION","campaignDate":"%s","status":"%s","ownerId":%d,
				 "emailsSent":%d,"delivered":%d,"bounced":%d,"opened":%d,"uniqueOpens":%d,"clicked":%d,
				 "uniqueClicks":%d,"unsubscribed":0,"leadsGenerated":%d}
				""".formatted(name, today, status, editorId, sent ? 100 : 0, sent ? 90 : 0, sent ? 10 : 0, sent ? 20 : 0,
				sent ? 10 : 0, sent ? 5 : 0, sent ? 3 : 0, sent ? 2 : 0);
	}

	private String paidPlan(String status) {
		return """
				{"name":"%s LinkedIn","platform":"LINKEDIN","objective":"LEAD_GENERATION","startDate":"%s","budget":50000,
				 "status":"%s","ownerId":%d}
				""".formatted(nonce, MarketingPeriod.of(today).firstDay(), status, editorId);
	}

	private Long content(String title, LocalDate published) {
		jdbc.update("INSERT INTO content_items (title, content_type, status, publication_date) VALUES (?, 'BLOG', 'PUBLISHED', ?)",
				title, published);
		return jdbc.queryForObject("SELECT id FROM content_items WHERE title = ?", Long.class, title);
	}

	/** An individual lead; {@code source} is a channel (mapped as V44 maps old leads) or a detailed source. */
	private String lead(String name, String source, LocalDate date, String link) {
		String type = switch (source) {
			case "ORGANIC", "EMAIL", "LINKEDIN", "WEBSITE", "PAID_CAMPAIGN", "BLOG", "REFERRAL", "OTHER" ->
				LeadSourceType.fromLegacy(LeadSource.valueOf(source)).name();
			default -> source;
		};
		return """
				{"recordType":"INDIVIDUAL","name":"%s","company":"Acme Manufacturing","sourceType":"%s","leadDate":"%s",
				 "ownerId":%d%s}
				""".formatted(name, type, date, editorId, link == null ? "" : "," + link);
	}

	private ResultActions create(String json) throws Exception {
		return as(editorToken, post("/api/marketing/leads").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private static MockMultipartFile csv(String text) {
		return new MockMultipartFile("file", "leads.csv", "text/csv", text.getBytes(StandardCharsets.UTF_8));
	}

	private static Long id(ResultActions result, String path) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), path)).longValue();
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
