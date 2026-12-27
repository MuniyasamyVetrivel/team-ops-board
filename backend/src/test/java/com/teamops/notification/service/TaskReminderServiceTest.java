package com.teamops.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.teamops.common.config.BusinessCalendar;
import com.teamops.notification.entity.NotificationType;
import com.teamops.notification.repository.NotificationRepository;
import com.teamops.task.repository.TaskReminderRow;
import com.teamops.task.repository.TaskRepository;
import com.teamops.support.TestFixtures;
import com.teamops.user.entity.User;
import com.teamops.user.entity.UserStatus;
import com.teamops.user.repository.UserRepository;

class TaskReminderServiceTest {

	/** 20:00 UTC on 7 October = 01:30 IST on 8 October: "today" is the 8th in the business zone. */
	private static final Instant NOW = Instant.parse("2026-10-07T20:00:00Z");

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 8);

	private final TaskRepository taskRepository = mock(TaskRepository.class);

	private final NotificationRepository notificationRepository = mock(NotificationRepository.class);

	private final NotificationService notificationService = mock(NotificationService.class);

	private final UserRepository userRepository = mock(UserRepository.class);

	private TaskReminderService service;

	@BeforeEach
	void setUp() {
		User admin = TestFixtures.user(1L, "admin@teamops.local", TestFixtures.role(1L, "SUPER_ADMIN"));
		when(userRepository.findByRoleAndStatus("SUPER_ADMIN", UserStatus.ACTIVE)).thenReturn(List.of(admin));
		service = new TaskReminderService(taskRepository,
				new ReminderSender(notificationRepository, notificationService, userRepository),
				new BusinessCalendar(Clock.fixed(NOW, ZoneOffset.UTC), "Asia/Kolkata"));
	}

	@Test
	void remindersUseTheBusinessDateAndCoverOverdueTodayAndTomorrow() {
		when(taskRepository.findReminderCandidates(any(), eq(TODAY.plusDays(1)))).thenReturn(
				List.of(row(1L, TODAY.minusDays(3)), row(2L, TODAY), row(3L, TODAY.plusDays(1))));
		when(notificationRepository.findExistingDedupKeys(anyCollection())).thenReturn(Set.of());

		assertThat(service.sendDueReminders()).as("the assignee and the Super Admin, for three tasks").isEqualTo(6);

		verify(notificationService).notify(4L, NotificationType.TASK_OVERDUE, "TSK-1 is overdue", "Task 1", "TASK", 1L,
				"TASK_OVERDUE:1:2026-10-05:4");
		verify(notificationService).notify(4L, NotificationType.TASK_DUE_SOON, "TSK-2 is due today", "Task 2", "TASK",
				2L, "TASK_DUE_SOON:2:2026-10-08:4");
		verify(notificationService).notify(4L, NotificationType.TASK_DUE_SOON, "TSK-3 is due tomorrow", "Task 3",
				"TASK", 3L, "TASK_DUE_SOON:3:2026-10-09:4");
		verify(notificationService).notify(1L, NotificationType.TASK_OVERDUE, "TSK-1 is overdue",
				"Task 1 · assigned to Karthik Raj", "TASK", 1L, "TASK_OVERDUE:1:2026-10-05:1");
	}

	@Test
	void anEndedTimerRemindsTheAssigneeAndTheSuperAdminOnce() {
		when(taskRepository.findEndedTimers(any(), eq(NOW.minus(TaskReminderService.TIMER_LOOKBACK)), eq(NOW)))
			.thenReturn(List.of(row(1L, TODAY)));
		String key = "TASK_TIMER_ENDED:1:" + NOW.minusSeconds(30).getEpochSecond();
		when(notificationRepository.findExistingDedupKeys(anyCollection())).thenReturn(Set.of(key + ":1"));

		assertThat(service.sendTimerReminders()).isEqualTo(1);
		verify(notificationService).notify(4L, NotificationType.TASK_TIMER_ENDED, "Time is up for TSK-1", "Task 1",
				"TASK", 1L, key + ":4");
	}

	@Test
	void alreadySentRemindersAreSkipped() {
		when(taskRepository.findReminderCandidates(any(), any())).thenReturn(List.of(row(1L, TODAY.minusDays(3))));
		when(notificationRepository.findExistingDedupKeys(anyCollection()))
			.thenReturn(Set.of("TASK_OVERDUE:1:2026-10-05:4", "TASK_OVERDUE:1:2026-10-05:1"));

		assertThat(service.sendDueReminders()).isZero();
		verify(notificationService, never()).notify(any(), any(), any(), any(), any(), any(), any());
	}

	private static TaskReminderRow row(Long id, LocalDate due) {
		return new TaskReminderRow() {

			@Override
			public Long getId() {
				return id;
			}

			@Override
			public String getCode() {
				return "TSK-" + id;
			}

			@Override
			public String getTitle() {
				return "Task " + id;
			}

			@Override
			public Long getAssigneeId() {
				return 4L;
			}

			@Override
			public String getAssigneeFirstName() {
				return "Karthik";
			}

			@Override
			public String getAssigneeLastName() {
				return "Raj";
			}

			@Override
			public Long getCreatorId() {
				return 1L;
			}

			@Override
			public Instant getTimerEndsAt() {
				return NOW.minusSeconds(30);
			}

			@Override
			public LocalDate getDueDate() {
				return due;
			}

		};
	}

}
