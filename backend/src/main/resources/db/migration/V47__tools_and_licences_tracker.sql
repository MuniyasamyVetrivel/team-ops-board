-- Tools & Licences tracker: every department manages its tools in the Finance Tracker's licence records.
--   * New details: business purpose, plan, billing region, registered and billing contacts, MFA method, total users,
--     cost per licence, auto-renewal, renewal decision, admin portal URL and login email.
--   * login_password holds the tool's password encrypted with TOOLS_SECRET_KEY (AES-256-GCM, ToolSecrets); never
--     plain text.
--   * A tool's name is unique per department (two departments may both use "Microsoft 365").
--   * billing_cycle gains QUARTERLY, HALF_YEARLY, MULTI_YEAR and FREE (existing values are unchanged).
-- Only adds columns and swaps one unique key; no data is converted.

ALTER TABLE finance_licences
    ADD COLUMN business_purpose  TEXT          NULL AFTER name,
    ADD COLUMN plan_name         VARCHAR(200)  NULL AFTER business_purpose,
    ADD COLUMN billing_region    VARCHAR(16)   NULL AFTER plan_name,
    ADD COLUMN registered_email  VARCHAR(255)  NULL AFTER department_id,
    ADD COLUMN registered_phone  VARCHAR(50)   NULL AFTER registered_email,
    ADD COLUMN mfa_method        VARCHAR(32)   NULL AFTER registered_phone,
    ADD COLUMN total_users       INT           NULL AFTER seats_paid,
    ADD COLUMN cost_per_licence  DECIMAL(14,2) NULL AFTER billing_cycle,
    ADD COLUMN auto_renewal      TINYINT(1)    NOT NULL DEFAULT 0 AFTER renewal_date,
    ADD COLUMN renewal_decision  VARCHAR(16)   NOT NULL DEFAULT 'PENDING_REVIEW' AFTER auto_renewal,
    ADD COLUMN portal_url        VARCHAR(500)  NULL AFTER renewal_decision,
    ADD COLUMN login_email       VARCHAR(255)  NULL AFTER portal_url,
    ADD COLUMN login_password    VARCHAR(1024) NULL AFTER login_email,
    ADD COLUMN billing_email     VARCHAR(255)  NULL AFTER login_password;

ALTER TABLE finance_licences
    DROP INDEX uk_finance_licences_name,
    ADD UNIQUE KEY uk_finance_licences_department_name (department_id, name),
    ADD KEY idx_finance_licences_name (name),
    ADD KEY idx_finance_licences_decision (renewal_decision);
