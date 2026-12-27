package com.teamops.notification.entity;

/** In-app notification kinds (brief section 65). Extend as modules are added (tickets, approvals, marketing). */
public enum NotificationType {

	TASK_ASSIGNED,
	TASK_DUE_SOON,
	TASK_OVERDUE,
	/** Someone pressed Notify on a task assigned to you. */
	TASK_REMINDER,
	/** A task's countdown timer ran out. */
	TASK_TIMER_ENDED,
	/** A project, milestone or approval is due today or tomorrow. */
	DEADLINE_DUE_SOON,
	/** A project, milestone or approval is past its date. */
	DEADLINE_OVERDUE,
	TICKET_ASSIGNED,
	/** Status change on a ticket you raised (e.g. resolved, waiting for you). */
	TICKET_UPDATED,
	/** A public reply on a ticket you raised or are assigned to. */
	TICKET_REPLY,
	/** An open ticket passed its SLA resolution time. */
	TICKET_OVERDUE,
	/** A request is waiting for your decision. */
	APPROVAL_REQUIRED,
	/** Your request was approved or rejected. */
	APPROVAL_DECIDED,
	ANNOUNCEMENT_PUBLISHED,
	/** A birthday, work anniversary, important day or event is coming up (or is today). */
	OCCASION_REMINDER,
	/** A consultant's allocation ends in 30 or 14 days (Bench Management, BENCH_VIEW holders). */
	BENCH_ROLL_OFF,
	/** A vendor contract renews or ends in 30 or 7 days (Vendor Management, VENDOR_VIEW holders). */
	CONTRACT_RENEWAL,
	/** A tool or licence renews (or its trial ends) in 30 or 7 days (Finance Tracker, FINANCE_VIEW holders). */
	LICENCE_RENEWAL

}
