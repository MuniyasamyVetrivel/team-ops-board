# API Reference

Base path: `/api`. JSON in and out. Every endpoint except the public auth endpoints requires `Authorization: Bearer <accessToken>`.

The **Permission** column is the `@PreAuthorize` rule; services then apply data scope (Super Admin: everything; manager: their departments; everyone else: their own work) and return **404** for records outside it. Dates are ISO (`2026-10-10`), timestamps UTC ISO-8601. Business "today", due states and SLA states are computed on the server in `APP_TIME_ZONE`. CSV downloads are served as attachments with `X-Content-Type-Options: nosniff`.

**Contents:** [Errors](#errors) · [Authentication](#authentication-apiauth) · [Paging](#lists-and-paging) · [Users](#users-apiusers) · [Departments](#departments-apidepartments) · [Team](#team-directory-apiteam) · [Tasks](#tasks-apitasks) · [Workload](#workload-apiworkload) · [Dashboard](#dashboard-apidashboard) · [Notifications](#notifications-apinotifications) · [Calendar](#calendar-apicalendar) · [Tickets](#tickets-apitickets) · [SLA](#sla-apisla) · [Projects](#projects-apiprojects) · [Approvals](#approvals-apiapprovals) · [Announcements](#announcements-apiannouncements) · [Knowledge base](#knowledge-base-apiknowledge-base) · [Documents](#documents-apidocuments) · [Reports](#reports-apireports) · [Search](#global-search-apisearch) · [Administration](#administration) · [Digital Marketing](#digital-marketing)

## Errors

Every error uses the same body (`com.teamops.common.exception.ApiError`):

```json
{
  "timestamp": "2026-10-07T10:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "code": "VALIDATION_FAILED",
  "message": "Request validation failed",
  "path": "/api/auth/login",
  "fieldErrors": [{ "field": "email", "message": "Enter a valid email address" }]
}
```

| Status | Typical `code` | Meaning |
|---|---|---|
| 400 | `VALIDATION_FAILED`, `MALFORMED_REQUEST`, `INVALID_PARAMETER`, `INVALID_SORT`, `WEAK_PASSWORD` | Invalid input |
| 401 | `UNAUTHORIZED`, `INVALID_CREDENTIALS`, `SESSION_EXPIRED` | Missing, invalid or expired credentials. The client should refresh or sign in |
| 403 | `FORBIDDEN`, `ACCOUNT_DISABLED` | Authenticated but not allowed |
| 404 | `NOT_FOUND` | Unknown resource |
| 409 | e.g. `EMAIL_IN_USE`, `STALE_UPDATE` | Conflict with existing data, or the record changed since you read it (send the latest `version`) |
| 500 | `INTERNAL_ERROR` | Unexpected error. Details are logged server-side, never returned |

## Authentication: `/api/auth`

| Method | Path | Auth | Description |
|---|---|---|---|
| POST | `/api/auth/login` | public | Email + password. Returns an access token and sets the refresh cookie |
| POST | `/api/auth/refresh` | refresh cookie | Rotates the refresh cookie and returns a new access token |
| POST | `/api/auth/logout` | refresh cookie (optional) | Revokes the refresh token and clears the cookie. Always `204` |
| GET | `/api/auth/me` | bearer | Current user, department, roles, effective permissions and `mustChangePassword` |
| POST | `/api/auth/change-password` | bearer | `{ "currentPassword", "newPassword" }`. Clears `mustChangePassword`, signs out every other session, and returns a new session (like login). Errors: `WRONG_PASSWORD`, `WEAK_PASSWORD`, `PASSWORD_UNCHANGED` |

When an administrator chose the password (new user, CSV import, bootstrap or reset), `mustChangePassword` is `true`.
Until the user changes it, every other endpoint answers `403 PASSWORD_CHANGE_REQUIRED`. Passwords need at least 10
characters, with letters and numbers.

Any bearer header sent to `login`, `refresh` or `logout` is ignored, so a stale access token never blocks them.

### POST /api/auth/login

```json
{ "email": "admin@example.com", "password": "…" }
```

**200**, with header `Set-Cookie: tob_refresh=…; Path=/api/auth; HttpOnly; SameSite=Strict; Max-Age=604800`:

```json
{
  "accessToken": "eyJ…",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "expiresAt": "2026-10-07T11:00:00Z",
  "user": {
    "id": 1,
    "email": "admin@example.com",
    "firstName": "Rakesh",
    "lastName": "",
    "fullName": "Rakesh",
    "jobTitle": "Reporting Manager",
    "department": { "id": 1, "name": "IT", "code": "IT" },
    "roles": ["SUPER_ADMIN"],
    "permissions": ["APPROVAL_CONFIGURE", "…"]
  }
}
```

Errors:
- **401 `INVALID_CREDENTIALS`** is returned for both an unknown email and a wrong password, with the same message and similar timing.
- **403 `ACCOUNT_DISABLED`** is returned only when the password is correct.

### POST /api/auth/refresh

Reads the `tob_refresh` cookie. Returns the same body as login and sets a new cookie; the old one is revoked.
- **401 `SESSION_EXPIRED`** if the cookie is missing, unknown, expired or already used.
- Re-using an already-rotated token (outside a 10-second grace window for concurrent tabs) revokes **all** sessions of that user and is audited as `REFRESH_TOKEN_REUSE`.

### GET /api/auth/me

Returns the `user` object shown above. Roles and permissions are computed by the backend; SUPER_ADMIN always receives the full permission catalogue.

## Lists and paging

List endpoints return `{ content, page, size, totalElements, totalPages }` and accept these parameters:
- `page`: zero-based.
- `size`: capped at 100.
- `sort=field,asc|desc`: only the fields listed for each endpoint are accepted. Anything else returns 400 `INVALID_SORT`.

## Users: `/api/users`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/users` | `USER_MANAGE` | Search. Filters: `search` (name, email, job title or employee ID), `departmentId`, `status` (`ACTIVE`/`DISABLED`), `role`, `missingEmployeeId=true` (users from before employee IDs that still need one). Sort fields: `name`, `email`, `department`, `lastLogin`, `created`, `employeeId` |
| GET | `/api/users/{id}` | `USER_MANAGE` | Full record, including roles, direct grants and effective permissions |
| POST | `/api/users` | `USER_MANAGE` | Create. The body includes `employeeId` (required, unique ignoring case; letters, digits, `.` `-` `_` `/`, up to 40 characters), `password` (10+ characters with letters and numbers; the user must change it at first sign-in), `roles` and `permissions`. Returns `201`; 409 `EMPLOYEE_ID_IN_USE` |
| PUT | `/api/users/{id}` | `USER_MANAGE` | Edit profile fields: email, names, job title, contact details, `timeZone` (IANA, e.g. `Asia/Kolkata`), department, `reportsToId`, `weeklyCapacityHours`, and `employeeId` (omit or send the same to keep it; a different one needs the Super Admin, else 403 `EMPLOYEE_ID_SUPER_ADMIN_ONLY`) |
| PUT | `/api/users/me/photo`, `/api/users/{id}/photo` | Signed in; someone else's photo needs the Super Admin (403 `PHOTO_FORBIDDEN`) | Multipart `file`: JPG, PNG or WebP (checked by content), up to 2 MB, at least 64 × 64 pixels. Stored as a square JPEG of at most 512 pixels (EXIF removed); the previous photo is deleted. Returns the user's `UserSummary`. Errors: `PHOTO_TYPE_NOT_ALLOWED`, `PHOTO_TOO_LARGE`, `PHOTO_TOO_SMALL`, `PHOTO_TOO_MANY_PIXELS`, `PHOTO_UNREADABLE`. Audited as `USER_PHOTO_CHANGED` |
| DELETE | `/api/users/me/photo`, `/api/users/{id}/photo` | As above | Removes the photo |
| GET | `/api/users/{id}/photo` | Signed in | The photo as an attachment (`image/jpeg`, `nosniff`, private cache for a day); 404 `PHOTO_NOT_FOUND`. Fetch it with the token and cache it by `photoVersion` |
| PUT | `/api/users/{id}/access` | `PERMISSION_MANAGE` | Replace `roles` and direct `permissions`. Audited with before and after values |
| POST | `/api/users/{id}/disable` / `enable` | `USER_MANAGE` | Disabling revokes every session immediately |
| POST | `/api/users/{id}/reset-password` | `USER_MANAGE` | `{ "newPassword": "…" }`. Signs the user out everywhere; they must change it at their next sign-in. Returns `204` |
| GET | `/api/users/import` | `USER_MANAGE` | The users CSV import definition (columns) |
| GET | `/api/users/import/template` | `USER_MANAGE` | Header and example row, as a download |
| POST | `/api/users/import/preview` | `USER_MANAGE` | Multipart `file`. Validates every row and returns valid rows, invalid rows and errors. Saves nothing |
| POST | `/api/users/import/commit` | `USER_MANAGE` | Multipart `file` + `checksum` (from the preview) + `skipInvalid`. Creates the users, each with a random temporary password, and returns them once in `resultFile` (`Cache-Control: no-store`). Audited as `USERS_IMPORTED` and `CSV_IMPORTED` |
| GET | `/api/roles`, `/api/permissions` | `USER_MANAGE` or `PERMISSION_MANAGE` | Role and permission catalogue |

Every user reference (`UserSummary`: assignees, owners, members, team directory rows, `/api/auth/me`) carries `employeeId` and `photoVersion` (null without a photo; it changes with every new photo), so both are visible to everyone signed in. A user and the Employee record (`/api/celebrations/employees`) whose `employeeCode` equals the user's `employeeId` are linked automatically, from either side; an Employee without its own photo shows the linked user's photo, and an explicit `userId` with another employee ID is refused (400 `EMPLOYEE_ID_MISMATCH`). Global search matches employee IDs (the employee hit's `code`), and the task and workload report exports have an "Employee ID" column.

These rules are enforced by the service, so they apply even to someone who holds the permission:

| Code | Status | Rule |
|---|---|---|
| `CANNOT_GRANT_PERMISSIONS` | 403 | You can only grant permissions, including those that come with a role, that you hold yourself |
| `CANNOT_GRANT_SUPER_ADMIN` | 403 | Only a Super Admin can grant the Super Admin role |
| `SUPER_ADMIN_PROTECTED` | 403 | Only a Super Admin can disable, demote or reset the password of a Super Admin |
| `CANNOT_MODIFY_SELF` | 403 | You cannot disable yourself, change your own access, or reset your own password here |
| `LAST_SUPER_ADMIN` | 409 | At least one active Super Admin must remain |
| `EMAIL_IN_USE` | 409 | Emails are unique and case-insensitive |
| `INVALID_REPORTS_TO` | 400 | A user cannot report to themselves, and reporting lines cannot form a loop |
| `DEPARTMENT_INACTIVE` | 400 | Users cannot be placed in an inactive department |

## Departments: `/api/departments`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/departments` | any signed-in user | All departments, with manager, `memberCount` (active primary members) and `secondaryMemberCount` |
| GET | `/api/departments/{id}` | `TEAM_VIEW` or `DEPARTMENT_MANAGE` | Detail with primary and secondary members, plus `canEdit` and `canManageMembers` for this viewer |
| POST | `/api/departments` | `DEPARTMENT_MANAGE` | `{ name, code, description?, managerId? }`. The code is 2–40 characters (`A–Z`, `0–9`, `_`), stored in upper case and can't be changed later |
| PUT | `/api/departments/{id}` | `DEPARTMENT_MANAGE` | `{ name, description?, managerId?, status }`. Returns 409 `DEPARTMENT_HAS_ACTIVE_USERS` when deactivating a department that still has active users |
| PUT | `/api/departments/{id}/members/{userId}` | `DEPARTMENT_MANAGE`, or a manager of that department | `{ "role": "MEMBER" \| "MANAGER" }` adds or updates a secondary membership. Only `DEPARTMENT_MANAGE` can grant `MANAGER` |
| DELETE | `/api/departments/{id}/members/{userId}` | same as above | Removes a secondary membership |

`GET /api/department-spaces` (any signed-in user) lists the department sections of the sidebar: the user's own departments (primary, memberships, managed), or every active one for the Super Admin, each with the department tools they may open.

## Team directory: `/api/team`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/team` | `TEAM_VIEW` | Directory. Filters: `search`, `departmentId`, `status` (default `ACTIVE`). Sort fields: `name`, `department`, `jobTitle` |
| GET | `/api/team/{id}` | `TEAM_VIEW` | Profile with roles, manager and direct reports. `canViewWork` says whether the viewer may see this person's tasks, workload and tickets (Super Admin, their department manager, or the person themselves) |
| GET | `/api/team/{id}/tasks` | `TEAM_VIEW` + `TASK_VIEW` | Work history: tasks assigned to the person, paged. Rows: code, title, project, priority, status, start, due and completed dates, estimated and actual hours, `overdue`, `onTime` (completed on or before the due date) and `daysLate`. Sort: `due`, `completed`, `priority` (urgent first when `desc`), `updated` (default `updated,desc`) |
| GET | `/api/team/{id}/tasks/summary` | `TEAM_VIEW` + `TASK_VIEW` | Same filters: `total`, `byStatus`, `overdue`, `completed`, `completedOnTimePct`, `averageDaysToComplete` (from start, else creation), `totalActualHours`, `completedPerWeek` (weeks of the range, or the last 12), plus `today`, `from` and `to` |
| GET | `/api/team/{id}/tasks/export` | `TEAM_VIEW` + `TASK_VIEW` | The filtered list as CSV (at most 10,000 rows), with "Yes", "Late by N days" or "Overdue by N days" |
| GET | `/api/team/{id}/tickets`, `/tickets/summary`, `/tickets/export` | `TEAM_VIEW` + `TICKET_VIEW` | The same for tickets assigned to the person; `onTime` is the resolution SLA, `categoryId` replaces `projectId`, and there are no hours |

Work history filters (all optional): `status` (several; task or ticket statuses plus `OVERDUE`: open and past the due date, or for tickets the SLA clock running past its pause-adjusted due time), `dateField` (`COMPLETED` by default, `DUE`, `START`, `CREATED`; for tickets resolved, resolution due, created) with `from` and `to` (inclusive business dates) or a `preset` resolved against the business today (`THIS_WEEK`, `LAST_WEEK`, `THIS_MONTH`, `LAST_MONTH`, `LAST_3_MONTHS`, `LAST_30_DAYS`; the summary returns the resolved `from`/`to` and `today`), `projectId` / `categoryId`, `priority` (several) and `search`. A Super Admin sees everyone's history, a department manager the people in the departments they manage, an employee only their own (403 `WORK_NOT_VISIBLE` otherwise); each task and ticket still follows its module's visibility.

## Tasks: `/api/tasks`

All task endpoints need `TASK_VIEW`. Scope is enforced on every call:
- **Super Admin:** every task.
- **Department manager:** tasks in their departments.
- **Everyone:** tasks they are assigned to, created or watch.

A task you can't see returns **404**, not 403, so its existence is not revealed. `dueState` (`OVERDUE`, `DUE_TODAY`, `DUE_SOON` within 3 days, `SCHEDULED`, or `NONE` for closed or undated tasks) is computed in the business time zone (`APP_TIME_ZONE`).

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/tasks` | `TASK_VIEW` | Search. Filters: `search` (title or code), `status` (repeatable), `priority` (repeatable), `assigneeId`, `departmentId`, `projectId`, `due` (`OVERDUE` / `TODAY` / `UPCOMING` = next 7 days / `NO_DUE_DATE`, open tasks only), `view` (`ALL` / `ASSIGNED_TO_ME` / `CREATED_BY_ME` / `WATCHING`). Sort fields: `due`, `priority`, `updated`, `created`, `code`, `title`, `status`. Empty values sort last |
| GET | `/api/tasks/my/summary` | `TASK_VIEW` | Counts of my open, overdue, due-today, upcoming (7 days), in-progress and blocked tasks, and tasks completed this week |
| GET | `/api/tasks/{id}` | `TASK_VIEW` | Full detail: checklist, comments, attachments, dependencies, watchers, history, `version`, and the viewer's `permissions` |
| POST | `/api/tasks` | `TASK_CREATE` | Create. The department defaults to yours; you can create in your own department or one you manage. Assigning anyone but yourself needs `TASK_ASSIGN` and someone within your scope. Returns `201` with a code such as `TSK-000042` |
| PUT | `/api/tasks/{id}` | `TASK_EDIT` | Replace editable fields. **Send `version`**: a stale version returns 409 `STALE_UPDATE`. Once a task has been assigned, only a Super Admin can change its start and due date (403 `TASK_DATES_LOCKED`) |
| PUT | `/api/tasks/{id}/timer` | Super Admin | `{ "endsAt": "2026-10-08T12:30:00Z" }` or `null` to remove it. Must be in the future (`TIMER_IN_PAST`) and the task open (409 `TASK_CLOSED`). `timerEndsAt` can also be sent on create |
| POST | `/api/tasks/{id}/notify` | `TASK_EDIT`, and `TASK_ASSIGN` or the creator | Reminds the assignee now: `{ "message": "..." }` (optional, 300 characters). 204; 409 `ALREADY_NOTIFIED` within a minute of the last one |
| PUT | `/api/tasks/{id}/assignee` | `TASK_EDIT` | `{ "assigneeId": 4 }` or `null`. You can take or drop a task yourself; assigning others needs `TASK_ASSIGN` within scope (403 `CANNOT_ASSIGN`) |
| PUT | `/api/tasks/{id}/status` | `TASK_EDIT` | `COMPLETED` stamps `completedAt`. Moving a completed or cancelled task back to an open status reopens it. `CANCELLED` needs `TASK_DELETE` |
| POST / PUT / DELETE | `/api/tasks/{id}/comments[/{commentId}]` | `TASK_VIEW` | Anyone who can see the task can comment. Only the author can edit; the author or an editor can delete |
| POST / PUT / DELETE | `/api/tasks/{id}/checklist[/{itemId}]` | `TASK_EDIT` | Add an item, toggle `{ "done": true }`, or remove it |
| POST / DELETE | `/api/tasks/{id}/watchers[/{userId}]` | `TASK_VIEW` | Anyone can watch or unwatch themselves; adding or removing others needs edit rights. Returns 204 if you unwatch and lose access |
| POST / DELETE | `/api/tasks/{id}/dependencies[/{dependsOnTaskId}]` | `TASK_EDIT` | Rejects self-references (`INVALID_DEPENDENCY`) and loops (`DEPENDENCY_CYCLE`) |
| POST | `/api/tasks/{id}/attachments` | `TASK_EDIT` | Multipart field `file`. Allowed types: PDF, Office, CSV/TXT/MD, PNG/JPG/GIF/WEBP and ZIP, up to `FILE_MAX_SIZE_MB`. The filename is sanitised and the content type comes from the extension |
| GET | `/api/tasks/{id}/attachments/{fileId}` | `TASK_VIEW` | Always served as a download (`Content-Disposition: attachment`, `X-Content-Type-Options: nosniff`) |
| DELETE | `/api/tasks/{id}/attachments/{fileId}` | `TASK_VIEW` | Allowed for the uploader or an editor |

Task changes are written to `task_history`. Creating, assigning and changing the status of a task are also written to `audit_logs`.

## Workload: `/api/workload`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/workload` | `WORKLOAD_VIEW`, or `userId` = yourself | One row per active person in your scope, including people with no tasks (at 0%). Filters: `departmentId`, `userId`, `search`, `status`, `priority` (both repeatable), `from` + `to` (ISO dates, both or neither). Sort: `HIGHEST`, `LOWEST`, `MOST_OVERDUE`, `MOST_COMPLETED`, `MOST_ACTIVE`, `NAME` |

- **Workload %** = remaining hours of open tasks that are overdue, undated or due within `workload.windowDays` (default 14) ÷ (weekly capacity × window weeks) × 100. Remaining hours are max(estimate − logged, 0); an unestimated task counts as `workload.defaultTaskHours` (default 4).
- **Levels:** 0–40 `LOW`, 41–70 `NORMAL`, 71–100 `HIGH`, 101+ `OVERLOADED`.
- **What the filters change:** status, priority and the date range narrow the count columns only. Workload % always uses every open task, so people stay comparable.
- **Completed column:** with a date range, it counts tasks completed in that range; without one, the last 30 days.

## Dashboard: `/api/dashboard`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/dashboard` | `DASHBOARD_VIEW` | One role-aware payload, scoped on the server. It has KPIs (open, due today, overdue, completed this week, open tickets, SLA breaches, pending approvals, team members), the task status mix, 8 weeks of completions with the on-time rate, department workload and performance, the busiest people, overdue and upcoming tasks, recent activity and upcoming events. For a viewer with `MARKETING_VIEW` and company-wide scope, it also carries the Digital Marketing summary. Employees get their own work only |

## Notifications: `/api/notifications`

Any signed-in user, always their own notifications.

| Method | Path | Description |
|---|---|---|
| GET | `/api/notifications` | Newest first. `unread=true` filters to unread |
| GET | `/api/notifications/unread-count` | Count for the bell (polled every minute) |
| POST | `/api/notifications/{id}/read`, `/api/notifications/read-all` | Mark one or all as read |

Notifications are created for task and ticket assignment, the Notify button on a task, a task's timer running out, task, project, milestone and approval deadlines (daily, deduplicated), tickets past their SLA, approvals waiting for you or decided, announcements, and recurring marketing activities without a task.

## Calendar: `/api/calendar`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/calendar?from&to&mine` | `CALENDAR_VIEW` | At most 100 days. Merges stored events with the task deadlines, open project milestones and pending approval due dates the viewer can see, plus birthdays, work anniversaries, important days and marketing events (everyone) and scheduled email campaigns (`CAMPAIGN_VIEW`). Those items carry an `occasion` (category, detail, region, event status, LinkedIn post status) |
| GET | `/api/calendar/events/{id}` | `CALENDAR_VIEW` | One event |
| POST / PUT / DELETE | `/api/calendar/events[/{id}]` | `CALENDAR_EDIT` | Company-wide events need a Super Admin, and department events need department management |

Leave is managed in Zoho People and is not part of the calendar.

## Celebrations, important days and events: `/api/celebrations`

Every signed-in user can read these: names, and the day and month of birthdays and anniversaries. Changes need
`CELEBRATIONS_EDIT`, a Digital Marketing permission granted to people (with `MARKETING_VIEW`). A Super Admin holds it
too. Only those users see birth years (`dateOfBirth`) and people who have left. Every change is audited.

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/celebrations/employees?search&status&departmentId` | signed in | Paged (`sort` = `name`, `code`, `joined`, `updated`). Non-editors get active employees only and no `dateOfBirth` |
| GET | `/api/celebrations/employees/{id}` | signed in | One employee, with next birthday, next anniversary and its years |
| GET | `/api/celebrations/employees/export` | `CELEBRATIONS_EDIT` | CSV in the import's columns (holds full birth dates) |
| POST / PUT / DELETE | `/api/celebrations/employees[/{id}]` | `CELEBRATIONS_EDIT` | Linking `userId` fills blank names, designation, reporting manager, department and work email. 409 `EMPLOYEE_CODE_TAKEN`, `EMPLOYEE_USER_TAKEN` |
| GET / PUT / DELETE | `/api/celebrations/employees/{id}/photo` | read: signed in; change: `CELEBRATIONS_EDIT` | PNG, JPG, GIF or WebP; served as a download |
| GET | `/api/celebrations/important-days?search&category&region&recurrence&year` | signed in | Paged (`sort` = `date`, `name`, `updated`), with next occurrence and its LinkedIn post |
| GET | `/api/celebrations/important-days/export` | signed in | CSV in the import's columns |
| POST / PUT / DELETE | `/api/celebrations/important-days[/{id}]` | `CELEBRATIONS_EDIT` | `YEARLY` repeats on the same date, `ONE_OFF` is entered per year. 409 `IMPORTANT_DAY_EXISTS` for the same name, date and region |
| GET / POST / DELETE | `/api/celebrations/important-days/{id}/attachments[/{fileId}]` | read: signed in; change: `CELEBRATIONS_EDIT` | Creatives |
| GET | `/api/celebrations/events?search&type&status&from&to&ownerId` | signed in | Paged (`sort` = `start`, `title`, `updated`). The linked email campaign's details only for `CAMPAIGN_VIEW` |
| POST / PUT / DELETE | `/api/celebrations/events[/{id}]` | `CELEBRATIONS_EDIT` | Types `UPCOMING_EVENT`, `WEBINAR`, `EVENT_MARKETING`, `EMAIL_MARKETING`; links must be http(s) (400 `INVALID_LINK`) |
| GET / POST / DELETE | `/api/celebrations/events/{id}/attachments[/{fileId}]` | read: signed in; change: `CELEBRATIONS_EDIT` | Event files |
| GET | `/api/celebrations/upcoming?days` | signed in | "Coming up": birthdays, anniversaries, important days and events from today through the next `days` (14, at most 90) |
| GET | `/api/celebrations/linkedin-posts?from&to&status&needed&kind` | signed in | Every occurrence in the range (today + 60 days by default, at most 366) with its post status |
| PUT | `/api/celebrations/linkedin-posts` | `CELEBRATIONS_EDIT` | `{ subjectType, subjectId, occurrenceDate, postNeeded, ownerId, status, postDate, postLink, version }`. 404 `OCCURRENCE_NOT_FOUND` when nothing falls on that date |

CSV imports: `employees` and `important-days` through `/api/marketing/imports` (with `CELEBRATIONS_EDIT`).

Reminders: a daily job (`CELEBRATION_REMINDER_CRON`, run and dated in `APP_TIME_ZONE` like the rest of the app)
notifies every active Super Admin and `CELEBRATIONS_EDIT` holder "Reminder days before" days ahead
(setting, default 2) and on the day. Each reminder is sent once (`OCCASION_REMINDER`, deduplicated per occurrence,
lead time and recipient). It is in-app only, because no email sender is configured.

## Tickets: `/api/tickets`

All ticket endpoints need `TICKET_VIEW`. Everyone sees the tickets they raised or are assigned. Agents (`TICKET_EDIT`) see their department's tickets, managers see their departments' tickets, and a Super Admin sees all. Codes look like `TKT-000001`.

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/tickets` | `TICKET_VIEW` | Filters: `search`, `status`, `priority` (repeatable), `categoryId`, `departmentId`, `assigneeId`, `view`. Sort: `created`, `updated`, `priority`, `status`, `due`, `code`, `subject` |
| GET | `/api/tickets/my/summary` | `TICKET_VIEW` | Counts for My Tickets |
| GET | `/api/tickets/categories` | `TICKET_VIEW` | Categories and their handling departments |
| GET | `/api/tickets/{id}` | `TICKET_VIEW` | Detail with SLA clocks (state, remaining, paused), comments (internal notes only for agents), attachments and history |
| POST | `/api/tickets` | `TICKET_CREATE` | Raise a ticket. SLA due times are snapshotted from the priority's policy |
| PUT | `/api/tickets/{id}` | `TICKET_EDIT` | Priority, category, team. Send `version` |
| PUT | `/api/tickets/{id}/assignee` | `TICKET_EDIT` | Assigning others needs `TICKET_ASSIGN` within the department |
| PUT | `/api/tickets/{id}/status` | `TICKET_VIEW` | Agents move a ticket through the workflow. Requesters confirm (close) or reopen a resolved ticket, and managers reopen closed tickets. `WAITING_FOR_REQUESTER` pauses the SLA clock |
| POST / PUT / DELETE | `/api/tickets/{id}/comments[/{commentId}]` | `TICKET_VIEW` | Public replies, or internal notes from agents. The first public reply from anyone but the requester is the first response |
| POST / GET / DELETE | `/api/tickets/{id}/attachments[/{fileId}]` | `TICKET_VIEW` | Same upload rules as task attachments |

## SLA: `/api/sla`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/sla/policies` | `TICKET_VIEW` | First response and resolution targets per priority (defaults: URGENT 1h/4h, HIGH 2h/8h, MEDIUM 4h/24h, LOW 8h/48h) |
| PUT | `/api/sla/policies/{id}` | `SLA_MANAGE` | Edit a target (versioned, audited). Only new tickets use it |
| GET | `/api/sla/summary?days` | `TICKET_VIEW` | Compliance % (met ÷ decided; `null` when nothing is decided), open tickets by state (`ON_TRACK`, `WARNING` from `sla.warningThresholdPct`, `BREACHED`) and the tickets at risk |

## Projects: `/api/projects`

Visible to the project's department, its managers, the owner and the members. Managers of the department and the owner can edit.

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/projects/options` | `PROJECT_VIEW` or `TASK_CREATE` | Open projects (planning, active, on hold) for task pickers |
| GET | `/api/projects` | `PROJECT_VIEW` | Filters: `search`, `status`, `departmentId`. Sort: `name`, `code`, `start`, `end`, `updated`, `status` |
| GET | `/api/projects/{id}` | `PROJECT_VIEW` | Detail: progress (completed ÷ non-cancelled tasks unless overridden; `null` without tasks), members, milestones, risks (severity = probability × impact), dependencies, tasks and documents |
| POST / PUT | `/api/projects[/{id}]` | `PROJECT_EDIT` | Create (`PRJ-` code) or edit. Send `version` |
| POST / DELETE | `/api/projects/{id}/members[/{userId}]` | `PROJECT_EDIT` | Members |
| POST / PUT / DELETE | `/api/projects/{id}/milestones[/{milestoneId}]` | `PROJECT_EDIT` | Milestones (overdue when open and past due) |
| POST / PUT / DELETE | `/api/projects/{id}/risks[/{riskId}]` | `PROJECT_EDIT` | Risks |
| POST / DELETE | `/api/projects/{id}/dependencies[/{dependsOnId}]` | `PROJECT_EDIT` | Dependencies on other projects, with a loop check |

## Approvals: `/api/approvals`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/approvals/types` | `APPROVAL_VIEW` | Request types and their workflow steps |
| POST / PUT | `/api/approvals/types[/{id}]` | `APPROVAL_CONFIGURE` | Create a type (code, name, description, amount rule, steps), or edit or retire one |
| PUT | `/api/approvals/types/{id}/steps` | `APPROVAL_CONFIGURE` | Replace a workflow's steps. A step is decided by the requester's department manager, by a role, or by a named person |
| GET | `/api/approvals` | `APPROVAL_VIEW` | Filters: `search`, `status`, `typeId`. Sort: `created`, `due`, `updated`, `code` |
| GET | `/api/approvals/{id}` | `APPROVAL_VIEW` | Detail with its own copy of the steps and each decision |
| POST | `/api/approvals` | `APPROVAL_VIEW` | Submit (`APR-` code). Nobody approves their own request. A manager's own request, or one from a department without a manager, escalates to a Super Admin |
| POST | `/api/approvals/{id}/decision` | `APPROVAL_DECIDE` | Approve or reject the current step (a reason is needed to reject). Steps run in order |
| POST | `/api/approvals/{id}/cancel` | `APPROVAL_VIEW` | The requester cancels while the request is pending |

## Announcements: `/api/announcements`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/announcements?state` | `DASHBOARD_VIEW` | Announcements addressed to you (everyone, or your department), with read and acknowledgement state. Managers see read counts. Sort: `published` |
| GET | `/api/announcements/unread-count` | `DASHBOARD_VIEW` | Unread count |
| POST / PUT / DELETE | `/api/announcements[/{id}]` | `ANNOUNCEMENT_MANAGE` | Company-wide announcements need a Super Admin. Optional publish time, expiry and "acknowledgement required" |
| POST | `/api/announcements/{id}/read`, `/acknowledge` | `DASHBOARD_VIEW` | Record your read or acknowledgement receipt |

## Knowledge base: `/api/knowledge-base`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/knowledge-base/categories` | `KB_VIEW` | The brief's categories with article counts |
| GET | `/api/knowledge-base/articles` | `KB_VIEW` | Filters: `search` (FULLTEXT with prefix matching, plus a title match), `categoryId`, `status`, `tag`. Sort: `updated`, `published`, `title`, `views`. Drafts and archived articles are visible to editors only |
| GET | `/api/knowledge-base/articles/{slug}` | `KB_VIEW` | Article (Markdown; raw HTML is never rendered) |
| POST / PUT | `/api/knowledge-base/articles[/{id}]` | `KB_EDIT` | Create or edit |
| POST / GET / DELETE | `/api/knowledge-base/articles/{id}/attachments[/{fileId}]` | `KB_EDIT` (download: `KB_VIEW`) | Attachments |

## Documents: `/api/documents`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/documents` | `DOCUMENT_VIEW` | Filters: `search`, `departmentId`, `projectId`. Sort: `updated`, `name`, `created`. Visible company-wide, within the owning department, or to the uploader |
| GET | `/api/documents/{id}` | `DOCUMENT_VIEW` | Detail with every version |
| POST | `/api/documents` | `DOCUMENT_EDIT` | Upload (multipart) as version 1 |
| POST | `/api/documents/{id}/versions` | `DOCUMENT_EDIT` | Upload a new numbered version. Older versions stay downloadable |
| PUT / DELETE | `/api/documents/{id}` | `DOCUMENT_EDIT` | Edit details or delete |
| GET | `/api/documents/{id}/versions/{versionNo}/download` | `DOCUMENT_VIEW` | Download a version |

## Reports: `/api/reports`

Each report needs `REPORT_VIEW` plus the module's view permission; each `/export` needs `REPORT_EXPORT` plus the module's view permission. Reports cover the viewer's scope only. Exports take `format=CSV` (default). `format=PDF` answers 400 `FORMAT_NOT_AVAILABLE` until a PDF exporter is added.

| Method | Path | Module permission | Description |
|---|---|---|---|
| GET | `/api/reports/tasks[/export]` | `TASK_VIEW` | `from`, `to`, `departmentId`, `userId`, `projectId`, `status`. Created, completed, on-time %, open, overdue %, hours logged; by status, department and employee; weekly trend |
| GET | `/api/reports/workload[/export]` | `WORKLOAD_VIEW` | `departmentId`, `userId`. Employee rows from the workload service rolled up per department |
| GET | `/api/reports/tickets[/export]` | `TICKET_VIEW` | `from`, `to`, `departmentId`, `assigneeId`. Created, resolved, open, open breached, SLA compliance, average resolution; by priority and department; ageing and status of open tickets |
| GET | `/api/reports/projects[/export]` | `PROJECT_VIEW` | `departmentId`, `status`. Progress, tasks, milestones, risks, past end date |

## Global search: `/api/search`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/search?q&group&limit` | any signed-in user | Grouped results across tasks, tickets, projects, employees, knowledge base, marketing pages, keywords, email and paid campaigns, and leads. Each group appears only with its module's view permission (marketing groups also need `MARKETING_VIEW`), and is searched through the module's own list service and scope. 5 hits per group by default; `limit` (up to 20) and `group` narrow it for a "see all" view |

## Administration

### Settings: `/api/admin/settings` (`SETTINGS_MANAGE`)

| Method | Path | Description |
|---|---|---|
| GET | `/api/admin/settings` | Every setting with its value, range, unit and who last changed it |
| PUT | `/api/admin/settings/{key}` | `{ value, version }`. Out-of-range values answer 400 `INVALID_SETTING`, stale versions 409 `STALE_UPDATE`. Applied on the next read and audited |

| Key | Range | Default |
|---|---|---|
| `workload.windowDays` | 1–90 days | 14 |
| `workload.defaultTaskHours` | 0–40 hours | 4 |
| `users.defaultWeeklyCapacityHours` | 1–80 hours | 40 |
| `sla.warningThresholdPct` | 1–99 % | 75 |
| `marketing.target.behindThresholdPct` | 0–100 % | 60 |
| `upload.maxSizeMb` | 1 MB up to the server's multipart limit (`FILE_MAX_SIZE_MB`) | 20 |
| `celebrations.reminderDaysBefore` | 0–30 days (0 = only on the day) | 2 |

### Roles and permissions

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/roles`, `/api/permissions` | `USER_MANAGE` or `PERMISSION_MANAGE` | Role and permission catalogue |
| PUT | `/api/roles/{code}/permissions` | `PERMISSION_MANAGE` and Super Admin | Replace a role's permissions. The Super Admin role is locked (409 `ROLE_LOCKED`). Digital Marketing permissions can't be put on a role. Only held permissions can be granted, and each action permission needs its view permission. Audited with what was added and removed |

### Audit logs: `/api/admin/audit-logs` (`AUDIT_VIEW`)

| Method | Path | Description |
|---|---|---|
| GET | `/api/admin/audit-logs` | Newest first. Filters: `action` (repeatable), `module` (also matches the record changes of the module's record types), `event`, `actorId`, `entityType`, `entityId` (with `entityType`, also the record's children), `from`, `to` (business days), `search` (details, record name, actor name or email, IP) |
| GET | `/api/admin/audit-logs/catalog` | Actions grouped by module, the 13 brief section 63 events, the entity types in the log and every `recordTypes` entry (type, label, module), for the filters |
| GET | `/api/admin/audit-logs/export` | Same filters, CSV, up to 5,000 rows |

Entries are read-only: no endpoint edits or deletes them. Each item has `action`, `actionLabel` ("Task edited"), `module`, `actor` (null = the system), `entityType`, `entityTypeLabel`, `entityId`, `entityLabel` (the record's code, title or name when logged), `parentType`/`parentId` (the record it belongs to), `details`, `ipAddress`, `userAgent`, `createdAt`.

Record changes (`RECORD_CREATED`, `RECORD_UPDATED`, `RECORD_DELETED`, `RECORD_RESTORED`, `RECORD_PURGED`) are written automatically for every entity. Their `details.changes` is `{field: {from, to}}`; a reference field adds `ref` (the record type, e.g. `USER`) and, for users and departments, `fromLabel`/`toLabel`. Secrets show only `{redacted: true}`. Money fields carry `finance: true`; without `FINANCE_VIEW` (Super Admins have it) their values are replaced by `hidden: true`, money inside business events is blanked and listed in `details.hiddenFields`, and the free-text search skips entries holding amounts.

### Recycle bin: `/api/recycle-bin`

Deleting a task, announcement, calendar event, employee, important day, marketing event, document, marketing activity, backlink, content item, email or paid campaign, lead, SEO page or keyword, target or target type moves it to the recycle bin: it disappears from every list, search, dashboard and report, and its children (comments, checklist, attachments, versions) stay untouched. Unique values (an employee ID, a page URL, a target type code) stay taken until the permanent delete: reusing one answers 409 `IN_RECYCLE_BIN`. Whoever a module lets delete an item can still delete it, but only holders of `RECYCLE_BIN_MANAGE` (Super Admin only by default) can see the bin (every department) and restore; deleting permanently also needs `RECYCLE_BIN_PURGE` (Super Admin only by default). The one exception is `/undo`: whoever deleted a record may bring it back within two minutes (the "Undo" toast).

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/recycle-bin` | `RECYCLE_BIN_MANAGE` (Super Admin only by default; sees every item); 403 otherwise | Newest first. Filters: `module`, `entityType`, `deletedById`, `from`, `to` (business days of the deletion), `search` (name). Sorts: `deleted`, `name`, `type`. Each item: `entityType`, `entityTypeLabel`, `entityId`, `label`, `module`, `moduleLabel`, `department`, `deletedAt`, `deletedBy`, `purgeOn` (automatic permanent delete), `daysUntilPurge` (business days from today; 0 is tonight), `confirmationText` |
| GET | `/api/recycle-bin/catalog` | Same | Modules, record types and people for the filters, and `retentionDays` |
| GET | `/api/recycle-bin/{id}/restore-check` | `RECYCLE_BIN_MANAGE` | Changes nothing. `{canRestore, blockCode, blockMessage, warnings}`: a clash that would stop the restore (e.g. another employee now has its employee ID) and warnings it survives (e.g. its work email now belongs to another employee or user) |
| POST | `/api/recycle-bin/{id}/restore` | `RECYCLE_BIN_MANAGE` | Puts the record back exactly as it was and answers `{entityType, entityId, label}`. 409 `PARENT_IN_RECYCLE_BIN` (restore the page or target type first) or `RESTORE_CONFLICT` (a live record took its URL, link or employee ID) |
| POST | `/api/recycle-bin/undo` | Signed in | `{entityType, entityId}`. Restores a record the caller deleted in the last two minutes (any time with `RECYCLE_BIN_MANAGE`); answers like restore. 404 when the caller did not delete it, 409 `UNDO_EXPIRED` after two minutes |
| POST | `/api/recycle-bin/{id}/purge` | `RECYCLE_BIN_MANAGE` and `RECYCLE_BIN_PURGE` | `{confirm}` must equal the item's `confirmationText` (case and surrounding spaces ignored), else 400 `CONFIRMATION_MISMATCH`. Deletes the record and its children for good, with their stored files. 409 `PURGE_BLOCKED` while other records still point to it |

Comments and replies, checklist items, attachments (tasks, tickets, articles, content, celebrations, vendor contracts), project milestones and risks go to the bin on their own too (V49), with their stored file. They are named after their record ("notes.txt (TSK-000012)"; an internal note without its text), a restore answers 409 `PARENT_IN_RECYCLE_BIN` while that record is itself in the bin, and the record's permanent delete takes them along. Attachment lists carry the attachment's `id` (for `/undo`) next to its `fileId` (for downloads and removals). A name over 60 characters is confirmed as "Task comment #7".

Items older than the `recycleBin.retentionDays` setting (Admin Settings, default 90) are permanently deleted every night (`RECYCLE_BIN_PURGE_CRON`, default 02:30 in `APP_TIME_ZONE`). Deletes, restores and permanent deletes appear in the record's history (`RECORD_DELETED`, `RECORD_RESTORED`, `RECORD_PURGED`).

### Backups: `/api/admin/backups` and `/api/admin/data-export`

Nightly encrypted backups of the database and the uploads folder, kept 30 daily and 12 monthly (docs/backup-and-restore.md). Each backup is written to the first target and, when `BACKUP_SECONDARY_TARGET` is set, to a second one; each copy is verified, kept and reported on its own. Every backup, export and restore is audited (`BACKUP_COMPLETED`, `BACKUP_COPY_FAILED`, `BACKUP_FAILED`, `BACKUP_REMOVED`, `DATA_EXPORTED`, `BACKUP_RESTORED`).

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/admin/backups/status` | `BACKUP_VIEW` (Super Admin only by default; 403 otherwise) | `healthy` and `problems` over every copy (`NO_BACKUP`, `STALE` when the last success is older than `maxAgeHours` (26), `LAST_FAILED`, `NOT_CONFIGURED`; the second copy's as `SECONDARY_NO_BACKUP`, `SECONDARY_STALE`, `SECONDARY_LAST_FAILED`), `copies` (one per target: `copy` PRIMARY or SECONDARY, `target`, `healthy`, `problems`, `lastSuccessAt`, `lastStatus`, `lastError`), `lastSuccess`, `lastRun` (first copy), `running`, `scheduleEnabled`, `schedule`, `timeZone`, `nextRunAt`, `target`, `secondaryTarget` (null when none), `keepDaily`, `keepMonthly`, `maxAgeHours` |
| GET | `/api/admin/backups` | `BACKUP_VIEW` | Backup history, newest first (`page`, `size`, `sort=started,desc`): `trigger` (SCHEDULED, MANUAL), `status` (RUNNING, SUCCESS, FAILED), `startedAt`, `finishedAt`, `fileName`, `sizeBytes`, `checksum` (SHA-256 of the encrypted file), `target`, `uploadFiles`, `errorMessage`, `requestedById`, `removedAt` (deleted by retention) for the first copy, and `secondary` (`target`, `status`, `errorMessage`, `removedAt`; null when no second target was configured) |
| POST | `/api/admin/backups/run` | Super Admin role | "Run backup now": 202 with the RUNNING run; the backup continues in the background. 409 `BACKUP_RUNNING` while one is running |
| GET | `/api/admin/data-export` | `DATA_EXPORT` (Super Admin only by default) | "Export all data": a streamed ZIP attachment (`nosniff`) with `tables/<table>.csv` for every table (rows in the recycle bin included, marked `_in_recycle_bin` = yes; password and token hashes redacted), `tables.csv` (row counts), `uploads/` (every uploaded file) and `README.txt` |

### Department tools (modules): `/api/department-tools`, `/api/admin/modules` and `/api/modules/{key}/**`

Department tools (Bench Management, Vendors, Finance, ...) are modules registered in code, each with a key, name, icon and its own VIEW and EDIT permissions (Super Admin only by default), switched on or off per department. See [adding-a-module.md](adding-a-module.md). A user may use a module when they hold its view permission and it is switched on for their primary department or a department they are a member of; the Super Admin may use every module switched on for at least one active department. Inactive departments do not count. Switch changes are audited (`MODULE_ENABLED`, `MODULE_DISABLED`; module "Department tools").

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/department-tools` | Any signed-in user | The sidebar's "Department tools": the modules switched on for the user and permitted to them, by name: `key`, `name`, `icon` (Lucide name), `description`, `canEdit` (holds the edit permission). Usually empty |
| GET | `/api/admin/modules` | `MODULE_MANAGE` (Super Admin only by default; 403 otherwise) | Every registered module by name: `key`, `name`, `icon`, `description`, `viewPermission`, `editPermission`, `departments` (`id`, `name`, `code` of the departments it is switched on for, by name) |
| PUT | `/api/admin/modules/{key}/departments/{departmentId}` | `MODULE_MANAGE` | `{enabled}` switches the module on or off for the department and returns the module as above. Setting the state it already has changes and records nothing. 404 `MODULE_NOT_FOUND`, 404 `DEPARTMENT_NOT_FOUND`, 400 `DEPARTMENT_INACTIVE` (switching on for an inactive department) |
| any | `/api/modules/{key}/**` | The module's view permission for GET and HEAD, its view and edit permissions for every other method, and the module switched on for the user | Every module's own API. Checked before the controller on every request (`ModuleAccessInterceptor`), on top of the endpoints' own `@PreAuthorize`: 404 `MODULE_NOT_FOUND`, 403 `FORBIDDEN` (missing permission), 403 `MODULE_DISABLED` (not switched on for any of the user's departments) |

### Record history: `/api/history`

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/history/{entityType}/{entityId}` | `HISTORY_VIEW` (Super Admin only by default; 403 otherwise), and the viewer must be able to open the record | A record's History tab, newest first (`page`, `size`): its own entries and those of its children (comments, checklist items, attachments, steps, versions). Same item shape as the audit log, without IP address and browser unless the viewer has `AUDIT_VIEW`. 404 `RECORD_NOT_FOUND` when the viewer may not open the record. `AUDIT_VIEW` opens any record's history, including deleted records |

## Department tools

Every path below is under `/api/modules/{key}/` and goes through `ModuleAccessInterceptor` (the tool switched on for
one of the user's departments, view permission for GET, edit permission for everything else) on top of the listed
`@PreAuthorize`. The permissions are held only by the Super Admin until granted. Lists take `page`, `size` and
`sort=field,dir`; changes to records send `version` (409 `STALE_UPDATE`); deletes move the record to the recycle bin.
CSV imports follow the shared preview-then-commit flow (`GET` lists the import types, `/template`, `/preview` and
`/commit` with `checksum` and `skipInvalid`).

### Bench Management: `/api/modules/bench` (`BENCH_VIEW`, `BENCH_EDIT`)

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/dashboard` | `BENCH_VIEW` | Utilisation %, billable vs non-billable, on bench now, days on bench, upcoming roll-offs, skills on the bench, with its `asOf` day |
| GET | `/bench` | `BENCH_VIEW` | Consultants below 100% today, with bench start and days on bench (`search`, `skill`; sort `days` (default, desc), `name`, `allocated`) |
| GET, POST | `/consultants` | `BENCH_VIEW` / `BENCH_EDIT` | List (`search`, `status`, `skill`; sort `name`, `code`, `available`, `experience`, `updated`) and create; a consultant is an Employee record plus bench details. The status is computed |
| GET | `/consultants/candidates` | `BENCH_EDIT` | Active employees who are not consultants yet (`search`) |
| GET | `/consultants/export` | `BENCH_VIEW` | CSV in the import's columns |
| GET, PUT, DELETE | `/consultants/{id}` | `BENCH_VIEW` / `BENCH_EDIT` | Detail with allocations, update, delete (409 while it has live allocations) |
| GET, POST | `/clients` | `BENCH_VIEW` / `BENCH_EDIT` | List (`search`, `status`; sort `name`, `updated`) and create; names are unique |
| GET, PUT, DELETE | `/clients/{id}` | `BENCH_VIEW` / `BENCH_EDIT` | Detail, update, delete |
| GET, POST | `/engagements` | `BENCH_VIEW` / `BENCH_EDIT` | List (`search`, `clientId`, `status`, `accountManagerId`; sort `name`, `client`, `start`, `end`, `updated`) and create; names are unique per client |
| GET, PUT, DELETE | `/engagements/{id}` | `BENCH_VIEW` / `BENCH_EDIT` | Detail, update, delete (409 while it has live allocations) |
| GET, POST | `/allocations` | `BENCH_VIEW` / `BENCH_EDIT` | List (`search`, `consultantId`, `engagementId`, `clientId`, `status`, `billable`; sort `start`, `end`, `consultant`, `percent`, `updated`) and create. A total above 100% is a warning in the response, never a block |
| GET | `/allocations/check` | `BENCH_VIEW` | Where an allocation (`consultantId`, `startDate`, `endDate`, `allocationPercent`, `excludeId`) would take the consultant above 100%; saves nothing |
| GET, PUT, DELETE | `/allocations/{id}` | `BENCH_VIEW` / `BENCH_EDIT` | Detail, update, delete |
| GET, POST | `/imports/consultants`, `/template`, `/preview`, `/commit` | `BENCH_VIEW` and `BENCH_EDIT` | Consultant CSV import |

### Vendors: `/api/modules/vendors` (`VENDOR_VIEW`, `VENDOR_EDIT`)

A contract's `value` is finance data: without `FINANCE_VIEW` it reads `null` with `valueHidden: true`, the export
writes `Hidden`, sorting by `value` is refused and an update keeps the stored value.

| Method | Path | Permission | Description |
|---|---|---|---|
| GET, POST | `/vendors` | `VENDOR_VIEW` / `VENDOR_EDIT` | List (`search`, `category`, `status`, `country`; sort `name`, `category`, `country`, `rating`, `updated`) and create; names are unique, contacts are sent as a list |
| GET | `/vendors/export` | `VENDOR_VIEW` | CSV in the import's columns |
| GET, PUT, DELETE | `/vendors/{id}` | `VENDOR_VIEW` / `VENDOR_EDIT` | Detail with contacts, update, delete (409 while it has live contracts, licences or expenses) |
| GET | `/vendors/{id}/links` | `VENDOR_VIEW` | Linked records of other tools (licences, expenses), each group only with its own permission (`FINANCE_VIEW`) |
| GET, POST | `/contracts` | `VENDOR_VIEW` / `VENDOR_EDIT` | List (`search`, `vendorId`, `status`, `renewalWithinDays`, `autoRenew`; sort `title`, `vendor`, `start`, `end`, `renewal`, `value`, `updated`) and create; titles are unique per vendor, blacklisted vendors take none. Status, `renewsOn`, `noticeBy` and `daysUntilRenewal` are computed |
| GET | `/contracts/export` | `VENDOR_VIEW` | CSV in the import's columns |
| GET, PUT, DELETE | `/contracts/{id}` | `VENDOR_VIEW` / `VENDOR_EDIT` | Detail, update, delete |
| GET, POST | `/contracts/{id}/documents` | `VENDOR_VIEW` / `VENDOR_EDIT` | List and upload contract documents |
| GET, DELETE | `/contracts/{id}/documents/{fileId}` | `VENDOR_VIEW` / `VENDOR_EDIT` | Download (attachment, `nosniff`) and delete |
| GET, POST | `/imports`, `/imports/{type}/template`, `/preview`, `/commit` | `VENDOR_VIEW` and `VENDOR_EDIT` | CSV imports `vendors` and `vendor-contracts` |

### Finance Tracker: `/api/modules/finance` (`FINANCE_VIEW`, `FINANCE_EDIT`)

Seats used, utilisation, under-use (below 70%), annual cost, AUD amounts at today's rate, days to renewal and every
budget figure are computed. Exchange rates are to AUD; a conversion without a rate on or before the day is 400
`NO_EXCHANGE_RATE`.

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/context` | `FINANCE_VIEW` | `today` (business calendar), `baseCurrency` (AUD), `defaultCurrency` (the `finance.defaultCurrency` setting) and the `currencies` the forms offer |
| GET | `/dashboard` | `FINANCE_VIEW` | One month (this month unless `year` and `month`): spend and its change on the month before, 12-month trend, spend by department and category, budgets, renewals in 30 days, under-used licences, annualised licence cost and `licencesWithoutRate` |
| GET, POST | `/licences` | `FINANCE_VIEW` / `FINANCE_EDIT` | List (`search`, `vendorId`, `departmentId`, `status`, `billingCycle`, `renewalWithinDays`; sort `name`, `vendor`, `renewal`, `cost`, `seats`, `updated`) and create; names are unique per department, assignees are a set of user ids. A payment label with a run of more than 4 digits is refused. The password is never returned (`hasPassword`); it is revealed only through Tools & Licences |
| GET | `/licences/export` | `FINANCE_VIEW` | CSV in the import's columns |
| GET, PUT, DELETE | `/licences/{id}` | `FINANCE_VIEW` / `FINANCE_EDIT` | Detail, update, delete |
| GET, POST | `/expenses` | `FINANCE_VIEW` / `FINANCE_EDIT` | List (`search`, `category`, `departmentId`, `vendorId`, `approvalId`, `from`, `to`; sort `date`, `amount` (AUD), `category`, `updated`) and create. Each stores the AUD rate, its date and the AUD amount; the rate is taken again only when the date or currency changes |
| GET | `/expenses/export` | `FINANCE_VIEW` | CSV |
| GET, PUT, DELETE | `/expenses/{id}` | `FINANCE_VIEW` / `FINANCE_EDIT` | Detail, update, delete |
| POST, GET, DELETE | `/expenses/{id}/receipt` | `FINANCE_EDIT` / `FINANCE_VIEW` / `FINANCE_EDIT` | Upload or replace (the old file is deleted), download (attachment, `nosniff`), remove the receipt |
| GET, POST | `/budgets` | `FINANCE_VIEW` / `FINANCE_EDIT` | List (`year`, `month`, `departmentId`; sort `month`, `department`, `amount`) and create; one AUD budget per department and month |
| GET | `/budgets/summary` | `FINANCE_VIEW` | A month's (`year`, `month`) budget against actual per department, with totals |
| GET, PUT, DELETE | `/budgets/{id}` | `FINANCE_VIEW` / `FINANCE_EDIT` | Detail, update, delete |
| GET, POST | `/exchange-rates` | `FINANCE_VIEW` / `FINANCE_EDIT` | List (`currency`; sort `currency`, `effective` (default, desc), `updated`) and create; one rate per currency and date |
| GET | `/exchange-rates/current` | `FINANCE_VIEW` | The rate in force today for every currency that has one |
| GET | `/exchange-rates/convert` | `FINANCE_VIEW` | `amount` in `currency` as AUD on `date` (today when absent) |
| GET | `/exchange-rates/export` | `FINANCE_VIEW` | CSV in the import's columns |
| GET, PUT, DELETE | `/exchange-rates/{id}` | `FINANCE_VIEW` / `FINANCE_EDIT` | Detail, update, delete |
| GET, POST | `/imports`, `/imports/{type}/template`, `/preview`, `/commit` | `FINANCE_VIEW` and `FINANCE_EDIT` | CSV imports `licences` and `exchange-rates` |

### Tools & Licences: `/api/tools-licences` (every signed-in user)

The Finance Tracker's licences, for every department, with no module switch. `ToolAccess` scopes them: everyone sees,
adds and edits their primary department's tools (including setting or replacing a password); department managers also
see and edit the departments they manage, and they alone delete tools and reveal saved passwords; Super Admins and
`FINANCE_VIEW` holders see every department, Super Admins and `FINANCE_EDIT` holders do everything everywhere. A tool
the user may not see is 404 (`LICENCE_NOT_FOUND`); an edit they may not make is 403 (`TOOL_EDIT_FORBIDDEN`), a delete
or reveal 403 (`TOOL_MANAGE_FORBIDDEN`). A department is required (400 `DEPARTMENT_REQUIRED`). Each tool carries
`canEdit` and `canManage`.

Users in use are the larger of `totalUsers` and the assigned users; the total cost is `cost`, or `costPerLicence` ×
licences when empty (0 for FREE). The login password is stored encrypted with `TOOLS_SECRET_KEY` (AES-256-GCM); it is
never in a response, export, history entry, search or "Export all data". Saving sends `password` to replace it (empty
keeps it) or `clearPassword: true`; without the key that is 503 `TOOLS_SECRET_KEY_MISSING`.

| Method | Path | Description |
|---|---|---|
| GET | `/context` | `today`, `baseCurrency`, `defaultCurrency`, `currencies`, the `departments` the user may add tools to (their own and the managed ones), `canCreate`, `seesAllDepartments` and `passwordsAvailable` |
| GET, POST | `/` | List (`search` in name, plan, purpose, vendor and payment label; `departmentId`, `status`, `billingCycle`, `billingRegion`, `renewalDecision`, `autoRenewal`, `renewalWithinDays`; sort `name`, `department`, `renewal`, `cost`, `decision`, `updated`) and create |
| GET | `/export` | CSV in the licence import's columns, never passwords |
| GET, PUT, DELETE | `/{id}` | Detail, update, delete (recycle bin; managers only) |
| POST | `/{id}/password` | The saved password, for the department's managers only; audited (`LICENCE_PASSWORD_REVEALED`), `Cache-Control: no-store`; 404 `NO_TOOL_PASSWORD` when none is saved |

### POC Directory: `/api/poc-directory` (`POC_VIEW`, `POC_EDIT`)

Contacts at service providers. Super Admin only, until a Super Admin gives someone access through `/access`; no
module switch. Changing needs both permissions. Contacts and attachments are deleted to the recycle bin.

| Method | Path | Who | Description |
|---|---|---|---|
| GET | `/` | `POC_VIEW` | List: `search` (company, service, category, account ID, name, designation, emails, phones, country), `category`, `pocType`; sort `company`, `name`, `category`, `type`, `updated` |
| GET | `/options` | `POC_VIEW` | Companies and categories already used |
| POST | `/` | `POC_EDIT` | Create: `companyName`, `fullName` and `pocType` are required |
| GET, PUT, DELETE | `/{id}` | `POC_VIEW`; changes `POC_EDIT` | Detail, update (with `version`), delete |
| GET, POST | `/{id}/attachments` | `POC_VIEW`; upload `POC_EDIT` | Images and files, at most 20 per contact |
| GET, DELETE | `/{id}/attachments/{fileId}` | `POC_VIEW`; remove `POC_EDIT` | Download (always an attachment), remove |
| GET | `/access` | Super Admin | Active users with access: `level` (VIEW, EDIT), `inherited` (from a role or department), `superAdmin` |
| PUT | `/access/{userId}` | Super Admin | `{"level": "NONE" \| "VIEW" \| "EDIT"}`: sets the direct grants, audited as `USER_ACCESS_CHANGED`; 409 `SUPER_ADMIN_HAS_ACCESS` for a Super Admin |

## Digital Marketing

Every `/api/marketing/**` endpoint needs `MARKETING_VIEW` (a URL rule) in addition to the permission listed. Rules and formulas are in [digital-marketing.md](digital-marketing.md). Month filters are `month` + `year` (defaulting to the current business month). `ownerId` narrows to one owner. `/summary` endpoints compare with the month before, or with `compareMonth` + `compareYear`. `/trend` endpoints take `months` (default 6).

### Context, integrations and imports

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/marketing/context` | `MARKETING_VIEW` | Business today, default month, selectable years, possible owners, behind threshold |
| GET | `/api/marketing/integrations` | `MARKETING_VIEW` | The data source behind each provider seam (manual for now) |
| GET | `/api/marketing/imports` | `MARKETING_VIEW` | Imports you may run: `seo-rankings`, `email-campaigns`, `paid-campaign-results`, `marketing-leads`, `backlinks`, `employees`, `important-days` (each also needs its module's edit permission) |
| GET | `/api/marketing/imports/{type}/template` | `MARKETING_VIEW` | CSV template |
| POST | `/api/marketing/imports/{type}/preview` | `MARKETING_VIEW` | Multipart `file` (`.csv` or `.xlsx`) and the import's `option.<key>` values (`GET /imports` lists each import's `options`; 400 `IMPORT_OPTION_REQUIRED` / `IMPORT_OPTION_INVALID`). Valid rows, invalid rows with errors (each with its `sheet` for a workbook), the `sheets` read and `ignoredSheets`, and a `checksum` of the file and options. Saves nothing |
| POST | `/api/marketing/imports/{type}/commit` | `MARKETING_VIEW` | Multipart `file` + `checksum` (+ `skipInvalid`) + the same `option.<key>` values (409 `IMPORT_FILE_CHANGED` otherwise). Re-validates and imports in one transaction |

### Dashboard and monthly report

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/marketing/dashboard` | `MARKETING_VIEW` | `month`, `year`, `ownerId`, `months` (2–24). The month against the month before for every module the viewer can see, plus a monthly trend |
| GET | `/api/marketing/reports/monthly[/export]` | `MARKETING_VIEW` | `month`, `year`, `ownerId`, `live`. The frozen report for the month when there is one (unless `live=true`), otherwise the live one. Export is CSV |
| GET | `/api/marketing/reports/frozen` | `MARKETING_VIEW` | Months with a frozen report |
| POST | `/api/marketing/reports/monthly/{year}/{month}/freeze` | `MARKETING_EDIT` + every marketing view permission | Freeze an ended month (insert-only; 409 `REPORT_FROZEN`, 400 `MONTH_NOT_ENDED`) |

### SEO

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/marketing/pages` | `SEO_VIEW` | Filters: `search`, `type`, `status`, `ownerId`, `departmentId`, `month`, `year`. Sort: `title`, `url`, `type`, `status`, `updated`, `created`. Each row has the month's keyword stats |
| GET | `/api/marketing/pages/options` | `SEO_VIEW` | Pages for pickers |
| GET | `/api/marketing/pages/{id}` | `SEO_VIEW` | Page detail with total, top 10, average position, improved, declined and not-ranked keywords for the month |
| GET | `/api/marketing/pages/{id}/rankings` | `SEO_VIEW` | `month`, `year`, `months`. Positions of the page's keywords over time, with the average |
| POST / PUT / DELETE | `/api/marketing/pages[/{id}]` | `SEO_EDIT` | Pages |
| GET | `/api/marketing/keywords` | `SEO_VIEW` | Filters: `search`, `pageId`, `ownerId`, `status`, `device`, `month`, `year`. Sort: `keyword`, `page`, `volume`, `difficulty`, `target`, `updated` |
| GET | `/api/marketing/keywords/{id}` | `SEO_VIEW` | Keyword with its standing in the month |
| POST / PUT / DELETE | `/api/marketing/keywords[/{id}]` | `SEO_EDIT` | Keywords |
| GET | `/api/marketing/rankings[/export]` | `SEO_VIEW` | The ranking table for a month. Filters: `search`, `pageId`, `ownerId`, `status`, `device`, `standing` (`TOP_10`/`RANKING`/`NOT_RANKED`/`NOT_RECORDED`), `minPosition`, `maxPosition`, `movement`. Sort: `best`, `worst`, `improvement`, `decline`, `keyword`, `page`, `volume`, `updated` |
| GET | `/api/marketing/rankings/monthly` | `SEO_VIEW` | Monthly summary (top 3, top 10, 11–20, 21–50, 51–100, not ranked) against the month before |
| POST | `/api/marketing/rankings/monthly` | `SEO_EDIT` | Record one month for many keywords, all or nothing (409 `RANKING_EXISTS` if any is recorded) |
| GET | `/api/marketing/keywords/{id}/rankings` | `SEO_VIEW` | A keyword's monthly history, with whether each month can still be corrected |
| POST | `/api/marketing/keywords/{id}/rankings` | `SEO_EDIT` | Record a month (`position` 1–100 or `null` for not ranked) |
| PUT | `/api/marketing/rankings/{id}` | `SEO_EDIT` | Correct an open month (`version`). Closed months answer 409 `MONTH_LOCKED` except for a Super Admin |

### Targets

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/marketing/targets` | `TARGET_VIEW` | `month`, `year`, `ownerId`, `status`. Each target with actual, achievement %, remaining and status |
| GET | `/api/marketing/targets/trend` | `TARGET_VIEW` | `typeId`, `view` (month/quarter/year), `year` |
| GET | `/api/marketing/targets/{id}` | `TARGET_VIEW` | One target |
| POST / PUT / DELETE | `/api/marketing/targets[/{id}]` | `TARGET_EDIT` | One type and month (unique). Locked once the month is closed, except for a Super Admin |
| POST | `/api/marketing/targets/monthly` | `TARGET_EDIT` | Set many types' targets for one month |
| GET | `/api/marketing/target-types?includeInactive` | `TARGET_VIEW` | Target types |
| POST / PUT / DELETE | `/api/marketing/target-types[/{id}]` | `MARKETING_EDIT` | Configure types (actual source, lead source filter, behind threshold override) |

### Recurring activities

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/marketing/activities` | `MARKETING_VIEW` | Filters: `search`, `frequency`, `active`, `ownerId`. Sort: `name`, `frequency`, `start`, `updated` |
| GET | `/api/marketing/activities/{id}` | `MARKETING_VIEW` | Activity with its checklist, last completion and next due date |
| GET | `/api/marketing/activities/{id}/occurrences` | `MARKETING_VIEW` | Occurrence history |
| POST / PUT / DELETE | `/api/marketing/activities[/{id}]` | `MARKETING_EDIT` | Activities |
| GET | `/api/marketing/activity-occurrences` | `MARKETING_VIEW` | Filters: `status`, `dueFrom`, `dueTo`, `assigneeId`, `activityId`. Sort: `due`, `period` |
| POST | `/api/marketing/activity-occurrences/{id}/complete`, `/skip`, `/reopen` | `MARKETING_VIEW` (assignee, owner or editor) | Close an occurrence without a task (creating the next one), or reopen it. Occurrences with a task follow their task |

### Email and paid campaigns

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/marketing/email-campaigns[/export]` | `CAMPAIGN_VIEW` | Filters: `search`, `type`, `status`, `ownerId`, `month`, `year`. Sort: `date`, `name`, `sent`, `leads`, `status`, `updated`. Rows carry open, click and lead-conversion rates |
| GET | `/api/marketing/email-campaigns/summary`, `/trend` | `CAMPAIGN_VIEW` | Month totals and rates against the comparison month; monthly trend |
| GET / POST / PUT / DELETE | `/api/marketing/email-campaigns/{id}` | `CAMPAIGN_VIEW` / `CAMPAIGN_EDIT` | Campaigns |
| GET | `/api/marketing/paid-campaigns[/export]` | `CAMPAIGN_VIEW` | Filters: `search`, `platform`, `status`, `ownerId`, `month`, `year`. Sort: `start`, `name`, `budget`, `status`, `updated` |
| GET | `/api/marketing/paid-campaigns/summary`, `/trend` | `CAMPAIGN_VIEW` | Spend, impressions, clicks, leads, CTR, CPL, conversion rate and budget; spend against leads over time |
| GET / POST / PUT / DELETE | `/api/marketing/paid-campaigns/{id}` | `CAMPAIGN_VIEW` / `CAMPAIGN_EDIT` | Campaigns with their monthly results and remaining budget |
| PUT | `/api/marketing/paid-campaigns/{id}/results/{year}/{month}` | `CAMPAIGN_EDIT` | Save one month's results (versioned) |

### Leads, backlinks and content

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/api/marketing/leads[/export]` | `LEAD_VIEW` | Filters: `search` (name, company, email, country, location, code), `leadType`, `recordType`, `source` (channel), `sourceType` (detailed source), `status`, `followUp`, `engagement` (OPENED/CLICKED), `ownerId`, `month`, `year`, `from`/`to` (date received, inclusive; 400 `INVALID_DATE_RANGE`), `emailCampaignId`, `paidCampaignId`, `contentItemId`. Sort: `date`, `name`, `company`, `status`, `source`, `followUp`, `lastContacted`, `code`, `updated`. The export is named after the filters (`leads[-job-enquiry][-2026-09][-from-…][-to-…].csv`). Each lead carries `leadType`, `counted`, `recordType`, `displayName`, `location`, `industry`, `companySize`, `companyLocation`, `emailEngagement`, `sourceType`, its channel `source`, `sourceFields`, `receivedTime`, `followUpStatus`, `lastContactedAt`, `notes` (M-Team) and `salesUpdate` (S-Team) |
| GET | `/api/marketing/leads/summary`, `/trend` | `LEAD_VIEW` | Prospective leads by channel against the Website Leads and per-channel targets; trend by channel. Spam is left out of every count but the per-status one; promotional and job enquiries of every count |
| GET | `/api/marketing/leads/annual` | `LEAD_VIEW` | A whole year at once (`year`, default this year; `ownerId`): all twelve months by channel, the year's total, the year before, every year together, statuses and top campaigns. Same counting rules as the summary. The Leads page shows it for Month = "All months (annual overview)" |
| POST / PUT | `/api/marketing/leads[/{id}]` | `LEAD_EDIT` | `leadType` (default PROSPECTIVE), `recordType` (INDIVIDUAL needs `name`, COMPANY needs `company`: 400 `NAME_REQUIRED` / `COMPANY_REQUIRED`), `sourceType`, `sourceFields`, `leadDate`, `receivedTime`, `status`, `followUpStatus`, `lastContactedAt` (not in the future: 400 `FUTURE_LAST_CONTACTED`), links, owner, department, `notes`, `salesUpdate`. `emailEngagement` (Email campaign leads only), `location`, `industry`, `companySize`, `companyLocation`. `leadDate` is any day up to today (400 `FUTURE_LEAD_DATE`); leads are not month-locked. The bulk uploads (`marketing-leads`, `email-campaign-leads`, `rb2b-leads`) take `option.dateOrder`: `DETECT`, `DAY_FIRST` or `MONTH_FIRST` |
| GET | `/api/marketing/leads/repeat-visitors` | `LEAD_VIEW` | People and companies with more than one counted lead, all dates, most visits first (`search`, `ownerId`, `page`, `size`): contact details, `visitCount`, `firstDate`, `lastDate`, `ways: [{sourceType, engagement, visits}]` and every visit |
| GET | `/api/marketing/leads/ids` | `LEAD_EDIT` | The ids of the leads matching the list's filters (newest first): `{ids, total, truncated}`, at most 1,000, for "select all" |
| POST | `/api/marketing/leads/bulk-delete` | `LEAD_EDIT` | `{ids}` (1–1,000) to the recycle bin, each audited `LEAD_DELETED` and undoable like a single delete: `{deletedIds, skipped: [{id, code, displayName, reason}]}`. Any month; ids that are no longer leads are skipped |
| GET | `/api/marketing/leads/link-options?kind&search` | `LEAD_VIEW` | Campaigns or content a lead can name |
| GET / POST / PUT / DELETE | `/api/marketing/leads/{id}`, `PUT …/{id}/status` | `LEAD_VIEW` / `LEAD_EDIT` | Leads (`LEAD-` codes) |
| GET | `/api/marketing/backlinks[/export]` | `BACKLINK_VIEW` | Filters: `search`, `status`, `linkType`, `ownerId`, `targetPageId`, `month`, `year`, `stage` (which stage date falls in the month). Sort: `updated`, `code`, `domain`, `authority`, `submitted`, `approved`, `live`, `status` |
| GET | `/api/marketing/backlinks/summary`, `/trend` | `BACKLINK_VIEW` | Target, submitted, approved, live, remaining |
| GET / POST / PUT / DELETE | `/api/marketing/backlinks/{id}`, `PUT …/{id}/status` | `BACKLINK_VIEW` / `BACKLINK_EDIT` | Backlinks (`BLK-` codes); stage rules are enforced on every change |
| GET | `/api/marketing/content[/export]` | `CONTENT_VIEW` | Filters: `search`, `status`, `contentType`, `ownerId`, `authorId`, `month`, `year`, `dateField`. Sort: `updated`, `title`, `published`, `planned`, `traffic`, `cta`, `status` |
| GET | `/api/marketing/content/summary`, `/trend` | `CONTENT_VIEW` | Blog target, published, remaining, leads |
| GET / POST / PUT / DELETE | `/api/marketing/content/{id}`, `PUT …/{id}/status` | `CONTENT_VIEW` / `CONTENT_EDIT` | Content items; publishing rules are enforced on every change |
| GET / POST / DELETE | `/api/marketing/content/{id}/attachments[/{fileId}]` | `CONTENT_VIEW` / `CONTENT_EDIT` | Attachments |

## Actuator

| Path | Auth |
|---|---|
| `/actuator/health` | public (no details). `WARNING` (still HTTP 200) when the last successful backup is older than 26 hours, the last backup failed, or backups are not configured |
| `/actuator/info` | public |
