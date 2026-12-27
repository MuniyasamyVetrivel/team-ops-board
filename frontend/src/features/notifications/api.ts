import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import { allocationHref } from '@/features/bench/bench-paths';
import { toolHref } from '@/features/tools-licences/api';
import { contractHref } from '@/features/vendors/vendor-paths';
import { api } from '@/lib/api/client';
import type { PageResponse } from '@/lib/api/types';

export type NotificationType = 'TASK_ASSIGNED' | 'TASK_DUE_SOON' | 'TASK_OVERDUE' | 'TASK_REMINDER' | 'TASK_TIMER_ENDED' | 'DEADLINE_DUE_SOON' | 'DEADLINE_OVERDUE' | 'TICKET_ASSIGNED' | 'TICKET_UPDATED' | 'TICKET_REPLY' | 'TICKET_OVERDUE' | 'APPROVAL_REQUIRED' | 'APPROVAL_DECIDED' | 'ANNOUNCEMENT_PUBLISHED' | 'OCCASION_REMINDER' | 'BENCH_ROLL_OFF' | 'CONTRACT_RENEWAL' | 'LICENCE_RENEWAL';

/** Mirrors com.teamops.notification.dto.NotificationResponse. */
export interface AppNotification {
  id: number;
  type: NotificationType;
  title: string;
  body: string | null;
  entityType: string | null;
  entityId: number | null;
  read: boolean;
  createdAt: string;
}

export interface UnreadCount {
  unread: number;
}

/** Where a notification leads; tasks open in the Tasks page drawer. */
export function notificationHref(notification: AppNotification): string | null {
  if (notification.entityId === null) return null;
  if (notification.entityType === 'TASK') return `/tasks?task=${notification.entityId}`;
  if (notification.entityType === 'PROJECT') return `/projects/${notification.entityId}`;
  if (notification.entityType === 'TICKET') return `/tickets?ticket=${notification.entityId}`;
  if (notification.entityType === 'APPROVAL') return `/approvals?approval=${notification.entityId}`;
  if (notification.entityType === 'ANNOUNCEMENT') return '/announcements';
  if (notification.entityType === 'MARKETING_ACTIVITY') return `/digital-marketing/activities/${notification.entityId}`;
  if (notification.entityType === 'EMPLOYEE') return `/celebrations/employees?employee=${notification.entityId}`;
  if (notification.entityType === 'IMPORTANT_DAY') return `/celebrations/important-days?day=${notification.entityId}`;
  if (notification.entityType === 'MARKETING_EVENT') return `/celebrations/events?event=${notification.entityId}`;
  if (notification.entityType === 'ALLOCATION') return allocationHref(notification.entityId);
  if (notification.entityType === 'VENDOR_CONTRACT') return contractHref(notification.entityId);
  // Renewal reminders go to the finance team and the department's managers: Tools & Licences opens for both.
  if (notification.entityType === 'FINANCE_LICENCE') return toolHref(notification.entityId);
  return null;
}

export const notificationKeys = {
  all: ['notifications'] as const,
  list: (unreadOnly: boolean) => [...notificationKeys.all, 'list', unreadOnly] as const,
  unread: () => [...notificationKeys.all, 'unread-count'] as const,
};

/** Polled so the bell stays current without a page reload. */
export const UNREAD_POLL_MS = 60_000;

export function useUnreadCount() {
  return useQuery({
    queryKey: notificationKeys.unread(),
    queryFn: async () => (await api.get<UnreadCount>('/notifications/unread-count')).data,
    refetchInterval: UNREAD_POLL_MS,
  });
}

export function useNotifications(unreadOnly: boolean, enabled = true, refetchInterval?: number) {
  return useQuery({
    queryKey: notificationKeys.list(unreadOnly),
    queryFn: async () =>
      (await api.get<PageResponse<AppNotification>>('/notifications', { params: { unread: unreadOnly, size: 20 } })).data,
    placeholderData: keepPreviousData,
    enabled,
    refetchInterval,
  });
}

function useNotificationMutation<V, R>(mutationFn: (variables: V) => Promise<R>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: notificationKeys.all }),
  });
}

export function useMarkNotificationRead() {
  return useNotificationMutation(async (id: number) => (await api.post<AppNotification>(`/notifications/${id}/read`)).data);
}

export function useMarkAllNotificationsRead() {
  return useNotificationMutation(async () => (await api.post<UnreadCount>('/notifications/read-all')).data);
}
