-- V44: Leads with detailed sources, company-only records and follow-up (docs/leads-feature).
--
-- A lead is now about a person (INDIVIDUAL) or a company with no named contact yet (COMPANY), so the name may be
-- empty. The coarse source becomes a detailed source type; its channel (ORGANIC, EMAIL, LINKEDIN, ...) follows from
-- the type in code and is not stored. Existing leads keep their channel:
--   ORGANIC -> GOOGLE_ORGANIC_SEARCH, EMAIL -> EMAIL_CAMPAIGN, LINKEDIN -> LINKEDIN_CAMPAIGN,
--   WEBSITE -> WEBSITE_FORM_SUBMISSION; PAID_CAMPAIGN, BLOG, REFERRAL and OTHER keep their value.
-- Only columns are added and values converted: no lead is removed. notes stays (the M-Team notes).

ALTER TABLE marketing_leads
    RENAME COLUMN source TO source_type,
    MODIFY COLUMN name VARCHAR(200) NULL,
    ADD COLUMN record_type          VARCHAR(16)   NOT NULL DEFAULT 'INDIVIDUAL' AFTER code,
    ADD COLUMN designation          VARCHAR(200)  NULL AFTER name,
    ADD COLUMN linkedin_url         VARCHAR(500)  NULL AFTER phone,
    ADD COLUMN company_website      VARCHAR(500)  NULL AFTER linkedin_url,
    ADD COLUMN company_linkedin_url VARCHAR(500)  NULL AFTER company_website,
    ADD COLUMN country              VARCHAR(100)  NULL AFTER company_linkedin_url,
    ADD COLUMN received_time        TIME          NULL AFTER lead_date,
    ADD COLUMN campaign_name        VARCHAR(200)  NULL AFTER source_type,
    ADD COLUMN event_name           VARCHAR(200)  NULL AFTER campaign_name,
    ADD COLUMN webinar_name         VARCHAR(200)  NULL AFTER event_name,
    ADD COLUMN content_downloaded   VARCHAR(500)  NULL AFTER webinar_name,
    ADD COLUMN pages_visited        VARCHAR(2000) NULL AFTER content_downloaded,
    ADD COLUMN form_name            VARCHAR(200)  NULL AFTER pages_visited,
    ADD COLUMN landing_page         VARCHAR(500)  NULL AFTER form_name,
    ADD COLUMN post_url             VARCHAR(500)  NULL AFTER landing_page,
    ADD COLUMN source_details       VARCHAR(2000) NULL AFTER post_url,
    ADD COLUMN referred_by          VARCHAR(200)  NULL AFTER source_details,
    ADD COLUMN follow_up_status     VARCHAR(32)   NOT NULL DEFAULT 'NOT_STARTED' AFTER status,
    ADD COLUMN last_contacted_at    DATETIME(6)   NULL AFTER follow_up_status,
    ADD COLUMN sales_update         VARCHAR(2000) NULL AFTER notes,
    ADD KEY idx_marketing_leads_follow_up (follow_up_status, lead_date);

UPDATE marketing_leads SET source_type = CASE source_type
        WHEN 'ORGANIC'  THEN 'GOOGLE_ORGANIC_SEARCH'
        WHEN 'EMAIL'    THEN 'EMAIL_CAMPAIGN'
        WHEN 'LINKEDIN' THEN 'LINKEDIN_CAMPAIGN'
        WHEN 'WEBSITE'  THEN 'WEBSITE_FORM_SUBMISSION'
        ELSE source_type END
WHERE source_type IN ('ORGANIC', 'EMAIL', 'LINKEDIN', 'WEBSITE');

-- A person's lead keeps needing a name, a company-only lead a company.
ALTER TABLE marketing_leads
    ADD CONSTRAINT ck_marketing_leads_identity CHECK (
        (record_type = 'INDIVIDUAL' AND name IS NOT NULL) OR (record_type = 'COMPANY' AND company IS NOT NULL));
