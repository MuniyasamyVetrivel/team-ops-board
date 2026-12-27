package com.teamops.notification.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.teamops.approval.entity.Approval;
import com.teamops.approval.entity.ApprovalStatus;
import com.teamops.approval.entity.ApprovalStep;
import com.teamops.approval.repository.ApprovalRepository;
import com.teamops.common.config.BusinessCalendar;
import com.teamops.notification.entity.NotificationType;
import com.teamops.notification.service.ReminderSender.Reminder;
import com.teamops.project.entity.Project;
import com.teamops.project.entity.ProjectMilestone;
import com.teamops.project.entity.ProjectStatus;
import com.teamops.project.repository.ProjectMilestoneRepository;
import com.teamops.project.repository.ProjectRepository;
import com.teamops.ticket.entity.Ticket;
import com.teamops.ticket.repository.TicketRepository;
import com.teamops.ticket.repository.TicketSpecifications;
import com.teamops.user.entity.RoleCodes;
import com.teamops.user.entity.User;
import com.teamops.user.entity.UserStatus;
import com.teamops.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Deadline reminders beyond tasks: projects, milestones and approvals (daily, due today or tomorrow and when overdue),
 * and tickets past their SLA resolution time (every few minutes). They go to the people responsible and the Super
 * Admins. Contracts, licences and allocations have their own renewal reminders.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeadlineReminderService {

	private static final Set<ProjectStatus> RUNNING = Set.of(ProjectStatus.PLANNING, ProjectStatus.ACTIVE);

	private final ProjectRepository projectRepository;

	private final ProjectMilestoneRepository milestoneRepository;

	private final ApprovalRepository approvalRepository;

	private final TicketRepository ticketRepository;

	private final UserRepository userRepository;

	private final ReminderSender sender;

	private final BusinessCalendar calendar;

	@Scheduled(cron = "${app.notifications.reminder-cron:0 0 8 * * *}", zone = "${app.time-zone:Asia/Kolkata}")
	public void scheduledRun() {
		int sent = sendDeadlineReminders();
		if (sent > 0) {
			log.info("Sent {} project, milestone and approval reminders", sent);
		}
	}

	@Scheduled(cron = "${app.notifications.ticket-cron:0 */5 * * * *}", zone = "${app.time-zone:Asia/Kolkata}")
	public void scheduledTicketRun() {
		int sent = sendTicketReminders();
		if (sent > 0) {
			log.info("Sent {} overdue ticket reminders", sent);
		}
	}

	/** Returns the number of reminders created. */
	@Transactional
	public int sendDeadlineReminders() {
		LocalDate today = calendar.today();
		LocalDate until = today.plusDays(TaskReminderService.DUE_SOON_DAYS);
		List<Long> admins = sender.adminIds();
		List<Reminder> reminders = new ArrayList<>();

		for (Project project : projectRepository.findEndingBy(RUNNING, until)) {
			add(reminders, ReminderSender.recipients(admins, activeId(project.getOwner())),
					"Project " + project.getCode(), project.getName(), project.getEndDate(), today,
					NotificationService.ENTITY_PROJECT, project.getId(), "PROJECT:" + project.getId());
		}
		for (ProjectMilestone milestone : milestoneRepository.findOpenDueBy(RUNNING, until)) {
			Project project = milestone.getProject();
			add(reminders, ReminderSender.recipients(admins, activeId(project.getOwner())),
					"Milestone in " + project.getCode(), milestone.getName(), milestone.getDueDate(), today,
					NotificationService.ENTITY_PROJECT, project.getId(), "MILESTONE:" + milestone.getId());
		}
		for (Approval approval : approvalRepository.findDueBy(ApprovalStatus.PENDING, until)) {
			Set<Long> recipients = approvers(approval);
			recipients.addAll(ReminderSender.recipients(admins, activeId(approval.getRequester())));
			add(reminders, recipients, "Approval " + approval.getCode(), approval.getTitle(), approval.getDueDate(),
					today, NotificationService.ENTITY_APPROVAL, approval.getId(), "APPROVAL:" + approval.getId());
		}
		return sender.send(reminders);
	}

	/** Returns the number of reminders created. */
	@Transactional
	public int sendTicketReminders() {
		Instant now = calendar.now();
		List<Ticket> tickets = ticketRepository.findAll(TicketSpecifications.overdue(now));
		if (tickets.isEmpty()) {
			return 0;
		}
		List<Long> admins = sender.adminIds();
		List<Reminder> reminders = new ArrayList<>();
		for (Ticket ticket : tickets) {
			Set<Long> recipients = ReminderSender.recipients(admins, activeId(ticket.getAssignee()));
			if (ticket.getAssignee() == null) {
				userRepository
					.findActiveManagersOf(ticket.getDepartment().getId(), RoleCodes.DEPARTMENT_MANAGER, UserStatus.ACTIVE)
					.forEach(manager -> recipients.add(manager.getId()));
			}
			String who = ticket.getAssignee() == null ? "unassigned" : "assigned to " + ticket.getAssignee().getFullName();
			for (Long userId : recipients) {
				reminders.add(new Reminder(userId, NotificationType.TICKET_OVERDUE, ticket.getCode() + " is overdue",
						ticket.getSubject() + " · " + who, NotificationService.ENTITY_TICKET, ticket.getId(),
						ticket.getId() + ":" + ticket.getResolutionDueAt().getEpochSecond()));
			}
		}
		return sender.send(reminders);
	}

	private static void add(List<Reminder> reminders, Set<Long> recipients, String what, String name, LocalDate due,
			LocalDate today, String entityType, Long entityId, String record) {
		boolean overdue = due.isBefore(today);
		String title = what + (overdue ? " is overdue" : due.isEqual(today) ? " is due today" : " is due tomorrow");
		NotificationType type = overdue ? NotificationType.DEADLINE_OVERDUE : NotificationType.DEADLINE_DUE_SOON;
		for (Long userId : recipients) {
			reminders.add(new Reminder(userId, type, title, name, entityType, entityId, record + ":" + due));
		}
	}

	/** Who can decide the step that is waiting: the named approver, or every active holder of its role. */
	private Set<Long> approvers(Approval approval) {
		Set<Long> ids = new HashSet<>();
		ApprovalStep step = approval.pendingStep().orElse(null);
		if (step == null) {
			return ids;
		}
		if (step.getApprover() != null) {
			Long id = activeId(step.getApprover());
			if (id != null) {
				ids.add(id);
			}
		}
		else if (step.getApproverRole() != null) {
			userRepository.findByRoleAndStatus(step.getApproverRole().getCode(), UserStatus.ACTIVE)
				.forEach(user -> ids.add(user.getId()));
		}
		return ids;
	}

	private static Long activeId(User user) {
		return user != null && user.isActive() ? user.getId() : null;
	}

}
