package com.teamops.notification.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.teamops.notification.entity.NotificationType;
import com.teamops.notification.repository.NotificationRepository;
import com.teamops.user.entity.RoleCodes;
import com.teamops.user.entity.User;
import com.teamops.user.entity.UserStatus;
import com.teamops.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Sends scheduled reminders at most once: each carries a dedup key of its type, record, date and recipient, so
 * re-running a job never repeats one, while a new date or a new recipient gets a fresh reminder.
 */
@Component
@RequiredArgsConstructor
class ReminderSender {

	private static final int KEY_BATCH = 500;

	/** @param occasion what makes the reminder unique besides its type and recipient, e.g. {@code 42:2026-10-07} */
	record Reminder(Long userId, NotificationType type, String title, String body, String entityType, Long entityId,
			String occasion) {

		String dedupKey() {
			return type + ":" + occasion + ":" + userId;
		}

	}

	private final NotificationRepository notificationRepository;

	private final NotificationService notificationService;

	private final UserRepository userRepository;

	/** Active Super Admins: they get a copy of every deadline reminder. */
	List<Long> adminIds() {
		return userRepository.findByRoleAndStatus(RoleCodes.SUPER_ADMIN, UserStatus.ACTIVE)
			.stream()
			.map(User::getId)
			.toList();
	}

	/** The people directly concerned (nulls are skipped) followed by the Super Admins, each once. */
	static Set<Long> recipients(Collection<Long> adminIds, Long... concerned) {
		Set<Long> ids = new LinkedHashSet<>();
		for (Long id : concerned) {
			if (id != null) {
				ids.add(id);
			}
		}
		ids.addAll(adminIds);
		return ids;
	}

	/** Runs in the caller's transaction. Returns the number of reminders created. */
	int send(List<Reminder> reminders) {
		Set<String> existing = existingKeys(reminders.stream().map(Reminder::dedupKey).toList());
		int sent = 0;
		for (Reminder reminder : reminders) {
			String key = reminder.dedupKey();
			if (existing.add(key)) {
				notificationService.notify(reminder.userId(), reminder.type(), reminder.title(), reminder.body(),
						reminder.entityType(), reminder.entityId(), key);
				sent++;
			}
		}
		return sent;
	}

	private Set<String> existingKeys(List<String> keys) {
		Set<String> existing = new HashSet<>();
		for (int from = 0; from < keys.size(); from += KEY_BATCH) {
			existing.addAll(notificationRepository
				.findExistingDedupKeys(new ArrayList<>(keys.subList(from, Math.min(from + KEY_BATCH, keys.size())))));
		}
		return existing;
	}

}
