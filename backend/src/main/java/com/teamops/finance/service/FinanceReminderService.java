package com.teamops.finance.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.teamops.common.config.BusinessCalendar;
import com.teamops.finance.FinanceModule;
import com.teamops.finance.entity.BillingCycle;
import com.teamops.finance.entity.FinanceLicence;
import com.teamops.finance.entity.LicenceStatus;
import com.teamops.finance.entity.RenewalDecision;
import com.teamops.finance.repository.FinanceLicenceRepository;
import com.teamops.module.service.ModuleAccessService;
import com.teamops.notification.entity.NotificationType;
import com.teamops.notification.repository.NotificationRepository;
import com.teamops.notification.service.NotificationService;
import com.teamops.user.entity.RoleCodes;
import com.teamops.user.entity.User;
import com.teamops.user.entity.UserStatus;
import com.teamops.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Licence renewal reminders (brief: 30 and 7 days before), in-app, to the users who may open the Finance Tracker
 * ({@link ModuleAccessService#recipients}: FINANCE_VIEW and the module switched on for them; Super Admin only by
 * default) and to the managers of the tool's department (Tools &amp; Licences). Active and trial licences only; a trial's renewal date is the day it ends. One renewing in 8 to 30 days
 * gets the 30-day reminder, one renewing in 0 to 7 days the 7-day one, so a missed day still reminds. Each reminder
 * has a dedup key of licence, renewal date, lead time and recipient: re-running never sends one twice, and a new
 * renewal date reminds again.
 */
@Service
@RequiredArgsConstructor
public class FinanceReminderService {

	private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);

	private static final int KEY_BATCH = 500;

	private static final Set<LicenceStatus> REMINDED = Set.of(LicenceStatus.ACTIVE, LicenceStatus.TRIAL);

	private final FinanceLicenceRepository licences;

	private final ModuleAccessService moduleAccess;

	private final NotificationRepository notificationRepository;

	private final NotificationService notificationService;

	private final BusinessCalendar calendar;

	private final UserRepository users;

	/** Sends today's reminders and returns how many notifications were created. */
	@Transactional
	public int sendReminders() {
		List<User> financeRecipients = moduleAccess.recipients(FinanceModule.KEY);
		Map<Long, List<User>> managersByDepartment = new HashMap<>();
		LocalDate today = calendar.today();
		Map<String, Delivery> deliveries = new LinkedHashMap<>();
		for (FinanceLicence licence : licences.findRenewalsBetween(today, today.plusDays(LicenceRules.LEAD_DAYS.getLast()),
				REMINDED)) {
			// The Finance Tracker's people, and the managers of the department that uses the tool.
			Map<Long, User> recipients = new LinkedHashMap<>();
			financeRecipients.forEach(u -> recipients.put(u.getId(), u));
			if (licence.getDepartment() != null) {
				managersByDepartment.computeIfAbsent(licence.getDepartment().getId(), id -> users.findActiveManagersOf(id,
						RoleCodes.DEPARTMENT_MANAGER, UserStatus.ACTIVE))
					.forEach(u -> recipients.putIfAbsent(u.getId(), u));
			}
			long daysLeft = ChronoUnit.DAYS.between(today, licence.getRenewalDate());
			int lead = LicenceRules.leadFor(daysLeft);
			String title = title(licence, daysLeft);
			String body = body(licence);
			for (User recipient : recipients.values()) {
				deliveries.put(dedupKey(licence, lead, recipient.getId()),
						new Delivery(licence.getId(), recipient.getId(), title, body));
			}
		}
		Set<String> existing = existingKeys(new ArrayList<>(deliveries.keySet()));
		int sent = 0;
		for (Map.Entry<String, Delivery> entry : deliveries.entrySet()) {
			if (!existing.contains(entry.getKey())) {
				Delivery d = entry.getValue();
				notificationService.notify(d.userId(), NotificationType.LICENCE_RENEWAL, d.title(), d.body(),
						NotificationService.ENTITY_FINANCE_LICENCE, d.licenceId(), entry.getKey());
				sent++;
			}
		}
		return sent;
	}

	/** E.g. "Renewal in 7 days: Jira Cloud (Atlassian)", "Trial ends tomorrow: Figma". */
	static String title(FinanceLicence licence, long daysLeft) {
		boolean trial = licence.getStatus() == LicenceStatus.TRIAL;
		String when;
		if (daysLeft == 0) {
			when = trial ? "Trial ends today" : "Renews today";
		}
		else if (daysLeft == 1) {
			when = trial ? "Trial ends tomorrow" : "Renews tomorrow";
		}
		else {
			when = (trial ? "Trial ends in " : "Renewal in ") + daysLeft + " days";
		}
		String vendor = licence.getVendor() == null ? "" : " (" + licence.getVendor().getName() + ")";
		return when + ": " + licence.getName() + vendor;
	}

	/** The date, the seats in use and (finance recipients only) the cost per cycle. */
	static String body(FinanceLicence licence) {
		boolean trial = licence.getStatus() == LicenceStatus.TRIAL;
		StringBuilder body = new StringBuilder(licence.getName()).append(trial ? "'s trial ends on " : " renews on ")
			.append(FULL_DATE.format(licence.getRenewalDate()))
			.append('.');
		int used = LicenceRules.usersInUse(licence.getTotalUsers(), licence.getAssignments().size());
		if (licence.getSeatsPaid() != null) {
			body.append(' ').append(used).append(" of ").append(licence.getSeatsPaid()).append(" seats are in use.");
		}
		BigDecimal total = LicenceRules.totalCost(licence.getCost(), licence.getCostPerLicence(), licence.getSeatsPaid(),
				licence.getBillingCycle());
		if (licence.getRenewalDecision() != null && licence.getRenewalDecision() != RenewalDecision.PENDING_REVIEW) {
			body.append(" Decision: ").append(decision(licence.getRenewalDecision())).append('.');
		}
		if (licence.isAutoRenewal()) {
			body.append(" It renews automatically.");
		}
		if (total != null && licence.getBillingCycle() != BillingCycle.FREE) {
			body.append(" Cost: ").append(licence.getCurrency()).append(' ').append(total.toPlainString())
				.append(switch (licence.getBillingCycle()) {
					case MONTHLY -> " a month.";
					case QUARTERLY -> " a quarter.";
					case HALF_YEARLY -> " every six months.";
					case YEARLY -> " a year.";
					case MULTI_YEAR -> " (multi-year).";
					case ONE_OFF -> " (one-time purchase).";
					case FREE -> " (free).";
				});
		}
		return body.toString();
	}

	private static String decision(RenewalDecision decision) {
		return switch (decision) {
			case PENDING_REVIEW -> "pending review";
			case RENEW -> "renew";
			case DO_NOT_RENEW -> "do not renew";
			case UPGRADE -> "upgrade";
			case DOWNGRADE -> "downgrade";
			case REPLACE -> "replace";
		};
	}

	static String dedupKey(FinanceLicence licence, int lead, Long userId) {
		return "LICENCE_RENEWAL:" + licence.getId() + ":" + licence.getRenewalDate() + ":" + lead + ":" + userId;
	}

	private Set<String> existingKeys(List<String> keys) {
		Set<String> existing = new HashSet<>();
		for (int start = 0; start < keys.size(); start += KEY_BATCH) {
			existing.addAll(notificationRepository.findExistingDedupKeys(keys.subList(start,
					Math.min(start + KEY_BATCH, keys.size()))));
		}
		return existing;
	}

	private record Delivery(Long licenceId, Long userId, String title, String body) {
	}

}
