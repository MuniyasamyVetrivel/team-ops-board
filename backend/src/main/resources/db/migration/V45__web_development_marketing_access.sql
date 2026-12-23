-- V45: The Web Development department (code WEBDEV) works on Digital Marketing too, so its members get the same
-- department permissions as Digital Marketing (V41): the whole marketing area and celebrations. Moving someone out of
-- the department takes them away again. Only rows are added; nothing per user.

INSERT INTO department_permissions (department_id, permission_id)
SELECT d.id, p.id
FROM departments d
JOIN permissions p ON p.code IN ('MARKETING_VIEW', 'MARKETING_EDIT', 'SEO_VIEW', 'SEO_EDIT', 'CAMPAIGN_VIEW',
                                 'CAMPAIGN_EDIT', 'TARGET_VIEW', 'TARGET_EDIT', 'LEAD_VIEW', 'LEAD_EDIT',
                                 'BACKLINK_VIEW', 'BACKLINK_EDIT', 'CONTENT_VIEW', 'CONTENT_EDIT', 'CELEBRATIONS_EDIT')
WHERE d.code = 'WEBDEV'
  AND NOT EXISTS (SELECT 1 FROM department_permissions dp WHERE dp.department_id = d.id AND dp.permission_id = p.id);
