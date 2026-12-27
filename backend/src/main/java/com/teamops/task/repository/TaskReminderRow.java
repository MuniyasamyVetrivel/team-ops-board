package com.teamops.task.repository;

import java.time.Instant;
import java.time.LocalDate;

/** Active task that is overdue, due soon or whose timer ran out (projection for the reminder jobs). */
public interface TaskReminderRow {

	Long getId();

	String getCode();

	String getTitle();

	/** Null for an unassigned task. */
	Long getAssigneeId();

	String getAssigneeFirstName();

	String getAssigneeLastName();

	/** Null for tasks the system created. */
	Long getCreatorId();

	LocalDate getDueDate();

	Instant getTimerEndsAt();

}
