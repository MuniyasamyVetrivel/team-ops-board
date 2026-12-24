-- V46: Lead types and the fields of the email campaign and RB2B reports (docs/lead_source).
--
-- lead_type: PROSPECTIVE, PROMOTIONAL_ENQUIRY or JOB_ENQUIRY. Every existing lead is a prospective lead, so the lead
-- figures of past months stay as they are; only prospective leads count towards targets, the dashboard and reports.
-- The report fields are free text as the reports give them; traffic_source is a source detail of tracked visitors,
-- email_engagement (OPENED or CLICKED) one of email campaign leads. Only columns and an index are added.

ALTER TABLE marketing_leads
    ADD COLUMN lead_type        VARCHAR(32)  NOT NULL DEFAULT 'PROSPECTIVE' AFTER code,
    ADD COLUMN location         VARCHAR(200) NULL AFTER country,
    ADD COLUMN industry         VARCHAR(200) NULL AFTER location,
    ADD COLUMN company_size     VARCHAR(50)  NULL AFTER industry,
    ADD COLUMN company_location VARCHAR(200) NULL AFTER company_size,
    ADD COLUMN traffic_source   VARCHAR(100) NULL AFTER referred_by,
    ADD COLUMN email_engagement VARCHAR(16)  NULL AFTER traffic_source,
    ADD KEY idx_marketing_leads_type (lead_type, lead_date);
