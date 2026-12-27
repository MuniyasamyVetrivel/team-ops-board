package com.teamops.notification.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.teamops.common.config.BusinessCalendar;
import com.teamops.notification.entity.NotificationType;
import com.teamops.notification.service.ReminderSender.Reminder;
import com.teamops.task.entity.TaskStatus;
import com.teamops.task.repository.TaskReminderRow;
import com.teamops.task.repository.TaskRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Task reminders (brief section 65): "due soon" and "overdue" once a day, and "time is up" within a minute of a
 * countdown timer running out. They go to the assignee, whoever created the task and the Super Admins.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaskReminderService {

	/** Due today or tomorrow counts as "due soon". */
	static final int DUE_SOON_DAYS = 1;

	/** How far back a timer that ran out while the server was down is still reported. */
	static final Duration TIMER_LOOKBACK = Duration.ofDays(7);

	private final TaskRepository taskRepository;

	private final ReminderSender sender;

	private final BusinessCalendar calendar;

	@Scheduled(cron = "${app.notifications.reminder-cron:0 0 8 * * *}", zone = "${app.time-zone:Asia/Kolkata}")
	public void scheduledRun() {
		int sent = sendDueReminders();
		if (sent > 0) {
			log.info("Sent {} task due/overdue reminders", sent);
		}
	}

	@Scheduled(cron = "${app.notifications.timer-cron:0 * * * * *}", zone = "${app.time-zone:Asia/Kolkata}")
	public void scheduledTimerRun() {
		int sent = sendTimerReminders();
		if (sent > 0) {
			log.info("Sent {} task timer reminders", sent);
		}
	}

	/** Returns the number of reminders created. */
	@Transactional
	public int sendDueReminders() {
		LocalDate today = calendar.today();
		List<TaskReminderRow> tasks = taskRepository.findReminderCandidates(TaskStatus.ACTIVE,
				today.plusDays(DUE_SOON_DAYS));
		if (tasks.isEmpty()) {
			return 0;
		}
		List<Reminder> reminders = new ArrayList<>();
		List<Long> admins = sender.adminIds();
		for (TaskReminderRow task : tasks) {
			boolean overdue = task.getDueDate().isBefore(today);
			String title = task.getCode() + (overdue ? " is overdue"
					: task.getDueDate().isEqual(today) ? " is due today" : " is due tomorrow");
			add(reminders, admins, task, overdue ? NotificationType.TASK_OVERDUE : NotificationType.TASK_DUE_SOON, title,
					task.getDueDate().toString());
		}
		return sender.send(reminders);
	}

	/** Returns the number of reminders created. */
	@Transactional
	public int sendTimerReminders() {
		Instant now = calendar.now();
		List<TaskReminderRow> tasks = taskRepository.findEndedTimers(TaskStatus.ACTIVE, now.minus(TIMER_LOOKBACK), now);
		if (tasks.isEmpty()) {
			return 0;
		}
		List<Reminder> reminders = new ArrayList<>();
		List<Long> admins = sender.adminIds();
		for (TaskReminderRow task : tasks) {
			add(reminders, admins, task, NotificationType.TASK_TIMER_ENDED, "Time is up for " + task.getCode(),
					String.valueOf(task.getTimerEndsAt().getEpochSecond()));
		}
		return sender.send(reminders);
	}

	private static void add(List<Reminder> reminders, List<Long> admins, TaskReminderRow task, NotificationType type,
			String title, String when) {
		for (Long userId : ReminderSender.recipients(admins, task.getAssigneeId(), task.getCreatorId())) {
			String body = userId.equals(task.getAssigneeId()) ? task.getTitle()
					: task.getTitle() + " · " + assigneeText(task);
			reminders.add(new Reminder(userId, type, title, body, NotificationService.ENTITY_TASK, task.getId(),
					task.getId() + ":" + when));
		}
	}

	private static String assigneeText(TaskReminderRow task) {
		if (task.getAssigneeId() == null) {
			return "unassigned";
		}
		String lastName = task.getAssigneeLastName() == null ? "" : task.getAssigneeLastName();
		return "assigned to " + (task.getAssigneeFirstName() + " " + lastName).trim();
	}

}
