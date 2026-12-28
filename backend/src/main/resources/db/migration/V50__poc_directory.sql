-- V50: POC Directory: the people to call at the companies we buy tools and services from.
--
-- 1. points_of_contact: company, tool or service, category, customer / account ID, and the contact's name, designation,
--    type, emails, phones, country, address and notes. Records people delete (recycle bin).
-- 2. contact_attachments: images and files on a contact (through files / FileStorageService). They stay while the
--    contact is in the bin and are removed, file and all, with its permanent delete.
-- 3. POC_VIEW and POC_EDIT, on SUPER_ADMIN only. The Super Admin gives them to people from the page's "Manage access"
--    (direct grants in user_permissions).
-- Only adds tables and permissions.

CREATE TABLE points_of_contact (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    company_name    VARCHAR(200) NOT NULL,
    service_name    VARCHAR(200) NULL,
    category        VARCHAR(100) NULL,
    account_id      VARCHAR(100) NULL,
    full_name       VARCHAR(150) NOT NULL,
    designation     VARCHAR(150) NULL,
    -- ACCOUNT_MANAGER, RELATIONSHIP_MANAGER, SALES_CONTACT, TECHNICAL_SUPPORT, BILLING_CONTACT, RENEWAL_CONTACT,
    -- ESCALATION_CONTACT, SENIOR_MANAGER or OTHER.
    poc_type        VARCHAR(32)  NOT NULL,
    email           VARCHAR(254) NULL,
    alternate_email VARCHAR(254) NULL,
    phone           VARCHAR(50)  NULL,
    alternate_phone VARCHAR(50)  NULL,
    country         VARCHAR(100) NULL,
    address         VARCHAR(500) NULL,
    notes           TEXT         NULL,
    version         INT          NOT NULL DEFAULT 0,
    created_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by      BIGINT       NULL,
    updated_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    updated_by      BIGINT       NULL,
    deleted_at      DATETIME(6)  NULL,
    deleted_by      BIGINT       NULL,
    PRIMARY KEY (id),
    KEY idx_points_of_contact_company (company_name),
    KEY idx_points_of_contact_name (full_name),
    KEY idx_points_of_contact_category (category),
    KEY idx_points_of_contact_type (poc_type),
    KEY idx_points_of_contact_deleted (deleted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE contact_attachments (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    contact_id BIGINT      NOT NULL,
    file_id    BIGINT      NOT NULL,
    added_by   BIGINT      NULL,
    added_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by BIGINT      NULL,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    updated_by BIGINT      NULL,
    deleted_at DATETIME(6) NULL,
    deleted_by BIGINT      NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_contact_attachments_file (file_id),
    KEY idx_contact_attachments_contact (contact_id),
    KEY idx_contact_attachments_added_by (added_by),
    KEY idx_contact_attachments_deleted (deleted_at),
    CONSTRAINT fk_contact_attachments_contact FOREIGN KEY (contact_id) REFERENCES points_of_contact (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_contact_attachments_file FOREIGN KEY (file_id) REFERENCES files (id) ON DELETE CASCADE,
    CONSTRAINT fk_contact_attachments_added_by FOREIGN KEY (added_by) REFERENCES users (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO permissions (code, name, module, description) VALUES
    ('POC_VIEW', 'View POC Directory', 'POC', 'Open the POC Directory: provider contacts and their attachments'),
    ('POC_EDIT', 'Edit POC Directory', 'POC', 'Add, change and delete provider contacts and attachments (with POC_VIEW)');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
WHERE r.code = 'SUPER_ADMIN' AND p.code IN ('POC_VIEW', 'POC_EDIT');
