-- Task countdown timer, and the department names shown in the sidebar.
--   * tasks.timer_ends_at: when the countdown a Super Admin set on the task runs out (UTC); null = no timer.
--   * Departments are renamed by code, so their people and records stay with them. A name another department already
--     uses is left alone (names are unique).
--   * Adds Finance & Accounting and Data & Analytics.

ALTER TABLE tasks
    ADD COLUMN timer_ends_at DATETIME(6) NULL AFTER due_date,
    ADD KEY idx_tasks_timer (timer_ends_at);

UPDATE departments d
    JOIN (SELECT 'HR' AS code, 'People & Human Resources (HR)' AS name
          UNION ALL SELECT 'TA', 'Talent Acquisition & Recruitment'
          UNION ALL SELECT 'GRAPHICS', 'Brand & Creative Design'
          UNION ALL SELECT 'IT', 'IT Support & Service Desk'
          UNION ALL SELECT 'CYBERSEC', 'Cybersecurity') renamed ON renamed.code = d.code
    LEFT JOIN departments taken ON taken.name = renamed.name
SET d.name = renamed.name
WHERE taken.id IS NULL;

INSERT INTO departments (name, code, description, status)
SELECT 'Finance & Accounting', 'FINANCE', 'Accounts, budgets, invoices and financial reporting', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM departments WHERE code = 'FINANCE' OR name = 'Finance & Accounting');

INSERT INTO departments (name, code, description, status)
SELECT 'Data & Analytics', 'DATA', 'Reporting, dashboards and data platforms', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM departments WHERE code = 'DATA' OR name = 'Data & Analytics');
