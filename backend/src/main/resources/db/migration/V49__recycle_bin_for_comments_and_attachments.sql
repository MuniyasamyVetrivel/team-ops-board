-- V49: comments, checklist items, attachments, project milestones and risks go to the recycle bin when deleted.
--
-- 1. The recycle bin finds a record by its type and one id, so attachments keyed by (parent, file) get an id of their
--    own. The old key stays as a unique key.
-- 2. deleted_at and deleted_by on each table, as V27 did for the main records.

ALTER TABLE task_attachments
    DROP PRIMARY KEY, ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, ADD PRIMARY KEY (id),
    ADD UNIQUE KEY uk_task_attachments_file (task_id, file_id);
ALTER TABLE ticket_attachments
    DROP PRIMARY KEY, ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, ADD PRIMARY KEY (id),
    ADD UNIQUE KEY uk_ticket_attachments_file (ticket_id, file_id);
ALTER TABLE article_attachments
    DROP PRIMARY KEY, ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, ADD PRIMARY KEY (id),
    ADD UNIQUE KEY uk_article_attachments_file (article_id, file_id);
ALTER TABLE content_item_attachments
    DROP PRIMARY KEY, ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, ADD PRIMARY KEY (id),
    ADD UNIQUE KEY uk_content_item_attachments_file (content_item_id, file_id);

ALTER TABLE task_attachments
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_task_attachments_deleted (deleted_at);
ALTER TABLE ticket_attachments
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_ticket_attachments_deleted (deleted_at);
ALTER TABLE article_attachments
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_article_attachments_deleted (deleted_at);
ALTER TABLE content_item_attachments
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_content_item_attachments_deleted (deleted_at);
ALTER TABLE occasion_attachments
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_occasion_attachments_deleted (deleted_at);
ALTER TABLE vendor_contract_documents
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_vendor_contract_documents_deleted (deleted_at);
ALTER TABLE task_comments
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_task_comments_deleted (deleted_at);
ALTER TABLE ticket_comments
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_ticket_comments_deleted (deleted_at);
ALTER TABLE task_checklists
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_task_checklists_deleted (deleted_at);
ALTER TABLE project_milestones
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_project_milestones_deleted (deleted_at);
ALTER TABLE project_risks
    ADD COLUMN deleted_at DATETIME(6) NULL, ADD COLUMN deleted_by BIGINT NULL, ADD KEY idx_project_risks_deleted (deleted_at);
