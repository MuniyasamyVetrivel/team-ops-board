package com.teamops.common.audit;

/**
 * Audited event types. The {@code RECORD_*} actions are written automatically for every entity
 * ({@link EntityChangeAuditor}); the others are business events the modules record themselves.
 */
public enum AuditAction {

	/** Any record was created; {@code changes} holds its first values. */
	RECORD_CREATED,
	/** Any record was edited; {@code changes} holds each field's {@code from} and {@code to}. */
	RECORD_UPDATED,
	/** Any record was deleted (moved to the recycle bin when it has one); {@code changes} holds its last values. */
	RECORD_DELETED,
	/** A deleted record was put back. */
	RECORD_RESTORED,
	/** A record was removed for good from the recycle bin. */
	RECORD_PURGED,

	LOGIN,
	LOGIN_FAILED,
	LOGOUT,
	REFRESH_TOKEN_REUSE,
	USER_CREATED,
	USER_UPDATED,
	USER_DISABLED,
	USER_ENABLED,
	USER_PASSWORD_RESET,
	/** A profile photo was added, replaced or removed ({@code change}; {@code self} when the owner did it). */
	USER_PHOTO_CHANGED,
	/** A user replaced their password (required after an admin set it). */
	PASSWORD_CHANGED,
	/** Users created from a CSV file (one USER_CREATED entry per person as well). */
	USERS_IMPORTED,
	/** Roles or direct permission grants changed (brief section 63: "User permission change"). */
	USER_ACCESS_CHANGED,
	DEPARTMENT_CREATED,
	DEPARTMENT_UPDATED,
	DEPARTMENT_MEMBER_ADDED,
	DEPARTMENT_MEMBER_REMOVED,
	TASK_CREATED,
	TASK_ASSIGNED,
	TASK_STATUS_CHANGED,
	/** Someone pressed Notify: the assignee was reminded about the task. */
	TASK_REMINDER_SENT,
	/** Moved to the recycle bin. */
	TASK_DELETED,
	TICKET_CREATED,
	TICKET_ASSIGNED,
	TICKET_STATUS_CHANGED,
	SLA_POLICY_UPDATED,
	PROJECT_CREATED,
	PROJECT_UPDATED,
	APPROVAL_SUBMITTED,
	APPROVAL_DECIDED,
	APPROVAL_CANCELLED,
	APPROVAL_WORKFLOW_UPDATED,
	APPROVAL_TYPE_CREATED,
	/** Name, description, amount rule or active flag changed ({@code changes} holds from/to). */
	APPROVAL_TYPE_UPDATED,
	ANNOUNCEMENT_PUBLISHED,
	ARTICLE_PUBLISHED,
	DOCUMENT_UPLOADED,
	DOCUMENT_DELETED,
	/** A validated CSV import was committed (type, file, imported and skipped counts). */
	CSV_IMPORTED,
	SEO_PAGE_CREATED,
	SEO_PAGE_UPDATED,
	SEO_PAGE_DELETED,
	SEO_KEYWORD_CREATED,
	SEO_KEYWORD_UPDATED,
	SEO_KEYWORD_DELETED,
	/** A month's position was recorded for a keyword (manual entry; CSV imports are covered by CSV_IMPORTED). */
	SEO_RANKING_RECORDED,
	/** An open month's position was corrected ({@code changes} holds from/to). */
	SEO_RANKING_CORRECTED,
	TARGET_TYPE_CREATED,
	TARGET_TYPE_UPDATED,
	TARGET_TYPE_DELETED,
	TARGET_CREATED,
	/** A month's target, actual, owner or notes changed ({@code changes} holds from/to). */
	TARGET_UPDATED,
	TARGET_DELETED,
	MARKETING_ACTIVITY_CREATED,
	MARKETING_ACTIVITY_UPDATED,
	MARKETING_ACTIVITY_DELETED,
	/** An occurrence without a task was completed, skipped or reopened by hand (task-backed ones follow the task). */
	MARKETING_ACTIVITY_OCCURRENCE_COMPLETED,
	MARKETING_ACTIVITY_OCCURRENCE_SKIPPED,
	MARKETING_ACTIVITY_OCCURRENCE_REOPENED,
	EMAIL_CAMPAIGN_CREATED,
	/** Details, status or counts changed ({@code changes} holds from/to). */
	EMAIL_CAMPAIGN_UPDATED,
	EMAIL_CAMPAIGN_DELETED,
	PAID_CAMPAIGN_CREATED,
	/** The plan (dates, budget, status, owner) changed ({@code changes} holds from/to). */
	PAID_CAMPAIGN_UPDATED,
	PAID_CAMPAIGN_DELETED,
	/** A month's results were added (by hand or CSV). */
	PAID_RESULTS_RECORDED,
	/** A recorded month was corrected; {@code closedMonth} marks a Super Admin correction of a closed month. */
	PAID_RESULTS_CORRECTED,
	/** By hand or CSV ({@code source} in the details). */
	LEAD_CREATED,
	/** Details, source, date or link changed ({@code changes} holds from/to); {@code closedMonth} for a Super Admin. */
	LEAD_UPDATED,
	LEAD_STATUS_CHANGED,
	LEAD_DELETED,
	/** By hand or CSV ({@code origin} in the details). */
	BACKLINK_CREATED,
	/** Details or stage dates changed ({@code changes} holds from/to); {@code closedMonth} for a Super Admin. */
	BACKLINK_UPDATED,
	/** Moved to another status, with the stage dates it set or cleared. */
	BACKLINK_STATUS_CHANGED,
	BACKLINK_DELETED,
	CONTENT_CREATED,
	/** Details, status or dates changed ({@code changes} holds from/to); {@code closedMonth} for a Super Admin. */
	CONTENT_UPDATED,
	/** Moved to another status, with the publication or refresh date it set or cleared. */
	CONTENT_STATUS_CHANGED,
	CONTENT_DELETED,
	/** An ended month's Digital Marketing report was frozen (kept as it stood). */
	MARKETING_REPORT_FROZEN,
	/** An admin setting changed ({@code changes} holds from/to). */
	SETTING_UPDATED,
	/** A role's permissions changed ({@code added}, {@code removed}); brief section 63: "User permission change". */
	ROLE_PERMISSIONS_CHANGED,
	EMPLOYEE_CREATED,
	/** Details, dates, status, link or photo changed ({@code changes} holds from/to). */
	EMPLOYEE_UPDATED,
	EMPLOYEE_DELETED,
	IMPORTANT_DAY_CREATED,
	/** Details or attachments changed ({@code changes} holds from/to). */
	IMPORTANT_DAY_UPDATED,
	IMPORTANT_DAY_DELETED,
	MARKETING_EVENT_CREATED,
	/** Details, status or attachments changed ({@code changes} holds from/to). */
	MARKETING_EVENT_UPDATED,
	MARKETING_EVENT_DELETED,
	/** LinkedIn post tracking of a birthday, anniversary, important day or event changed. */
	LINKEDIN_POST_UPDATED,
	/** A backup was written, verified and stored (trigger, file, size, checksum, target). */
	BACKUP_COMPLETED,
	/** The first copy was stored but the second copy (BACKUP_SECONDARY_TARGET) failed (secondaryError). */
	BACKUP_COPY_FAILED,
	/** A backup run failed: the first copy could not be stored (trigger, target, error, second copy status). */
	BACKUP_FAILED,
	/** The retention policy deleted old backup files (30 daily, 12 monthly by default). */
	BACKUP_REMOVED,
	/** A backup was restored into a database with the restore script (file, checksum, target database). */
	BACKUP_RESTORED,
	/** "Export all data" was downloaded (tables, rows, files); {@code completed} false when it broke off. */
	DATA_EXPORTED,
	/**
	 * The break-glass command-line tool was used on the server: a Super Admin was created or a Super Admin's password
	 * reset ({@code command}, {@code email}, operating system user and host).
	 */
	BREAK_GLASS_USED,
	/** A department tool was switched on for a department (module, moduleName, departmentId, department). */
	MODULE_ENABLED,
	/** A department tool was switched off for a department (module, moduleName, departmentId, department). */
	MODULE_DISABLED,
	/** A consultant was added to Bench Management (employeeId, employeeCode, name). */
	CONSULTANT_CREATED,
	/** Details, skills, certifications or employment status changed ({@code changes} holds from/to). */
	CONSULTANT_UPDATED,
	CONSULTANT_DELETED,
	CLIENT_CREATED,
	/** Name, location, status or notes changed ({@code changes} holds from/to). */
	CLIENT_UPDATED,
	CLIENT_DELETED,
	/** A client engagement was created (name, clientId, client). */
	ENGAGEMENT_CREATED,
	/** Client, name, dates, location, account manager or notes changed ({@code changes} holds from/to). */
	ENGAGEMENT_UPDATED,
	ENGAGEMENT_DELETED,
	/**
	 * A consultant was allocated to an engagement (consultantId, consultant, engagementId, engagement, client,
	 * allocationPercent; {@code overAllocated} when it takes them above 100% somewhere).
	 */
	ALLOCATION_CREATED,
	/** Consultant, engagement, role, dates, percentage, billable or notes changed ({@code changes} holds from/to). */
	ALLOCATION_UPDATED,
	ALLOCATION_DELETED,
	/** A vendor was created (name, category). */
	VENDOR_CREATED,
	/** Details, status, rating or contacts changed ({@code changes} holds from/to). */
	VENDOR_UPDATED,
	VENDOR_DELETED,
	/** A vendor contract was created (vendorId, vendor, title, value, currency, renewsOn). */
	VENDOR_CONTRACT_CREATED,
	/** Title, dates, value, renewal terms or notes changed ({@code changes} holds from/to). */
	VENDOR_CONTRACT_UPDATED,
	VENDOR_CONTRACT_DELETED,
	/** A document was added to a vendor contract (fileId, fileName). */
	VENDOR_CONTRACT_DOCUMENT_ADDED,
	/** A document was removed from a vendor contract (fileId, fileName). */
	VENDOR_CONTRACT_DOCUMENT_REMOVED,
	/** A tool or licence was added to the Finance Tracker (name, vendorId, billingCycle, cost, currency). */
	LICENCE_CREATED,
	/** Details, cost, seats, assigned users, renewal or status changed ({@code changes} holds from/to). */
	LICENCE_UPDATED,
	LICENCE_DELETED,
	/** A tool's saved login password was shown to an editor (Tools &amp; Licences). */
	LICENCE_PASSWORD_REVEALED,
	/** An exchange rate to AUD was added (currency, effectiveFrom, rateToAud). */
	EXCHANGE_RATE_CREATED,
	/** A rate, its date or its source changed ({@code changes} holds from/to). */
	EXCHANGE_RATE_UPDATED,
	EXCHANGE_RATE_DELETED,
	/** An expense was recorded (date, category, description, amount, gst, currency, audRate, amountAud). */
	EXPENSE_CREATED,
	/** Its details, amount, currency, date or links changed ({@code changes} holds from/to). */
	EXPENSE_UPDATED,
	EXPENSE_DELETED,
	/** A receipt was attached to an expense, replacing any earlier one (fileId, fileName). */
	EXPENSE_RECEIPT_ADDED,
	/** An expense's receipt was removed (fileId, fileName). */
	EXPENSE_RECEIPT_REMOVED,
	/** A department budget for a month was set (departmentId, department, year, month, amount). */
	BUDGET_CREATED,
	/** A budget's amount or notes changed ({@code changes} holds from/to). */
	BUDGET_UPDATED,
	BUDGET_DELETED,
	/** A contact was added to the POC Directory (company, name, type). */
	POINT_OF_CONTACT_CREATED,
	/** A contact's details changed ({@code changes} holds from/to). */
	POINT_OF_CONTACT_UPDATED,
	POINT_OF_CONTACT_DELETED,
	/** An image or file was added to a contact (fileId, fileName). */
	POINT_OF_CONTACT_ATTACHMENT_ADDED,
	/** An image or file was removed from a contact (fileId, fileName). */
	POINT_OF_CONTACT_ATTACHMENT_REMOVED

}
