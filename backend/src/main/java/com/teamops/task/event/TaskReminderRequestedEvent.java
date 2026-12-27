package com.teamops.task.event;

/**
 * Published inside the task transaction when someone presses Notify on a task. {@code message} is their optional note
 * to the assignee.
 */
public record TaskReminderRequestedEvent(Long taskId, String code, String title, Long assigneeId, Long actorId,
		String actorName, String message) {

}
