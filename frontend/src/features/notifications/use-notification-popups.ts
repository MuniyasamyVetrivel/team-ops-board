import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef } from 'react';
import { toast } from 'sonner';

import { notificationKeys, useNotifications, type AppNotification } from './api';

/** How often new notifications are looked for, to pop them up on screen. */
const POPUP_POLL_MS = 30_000;
const POPUP_MS = 10_000;
/** More than this at once become one "and N more" pop-up. */
const MAX_POPUPS = 3;

/** Pops up notifications that arrive while the app is open. Those already waiting at sign-in stay in the bell. */
export function useNotificationPopups(onOpen: (notification: AppNotification) => void): void {
  const queryClient = useQueryClient();
  const { data } = useNotifications(true, true, POPUP_POLL_MS);
  const newestSeen = useRef<number | null>(null);
  const open = useRef(onOpen);
  useEffect(() => {
    open.current = onOpen;
  });

  useEffect(() => {
    if (!data) return;
    const seen = newestSeen.current;
    newestSeen.current = Math.max(seen ?? 0, ...data.content.map((n) => n.id));
    if (seen === null) return;
    const fresh = data.content.filter((n) => n.id > seen);
    if (fresh.length === 0) return;
    void queryClient.invalidateQueries({ queryKey: notificationKeys.unread() });
    for (const notification of fresh.slice(0, MAX_POPUPS)) {
      toast.info(notification.title, {
        description: notification.body,
        duration: POPUP_MS,
        action: { label: 'Open', onClick: () => open.current(notification) },
      });
    }
    if (fresh.length > MAX_POPUPS) toast.info(`${fresh.length - MAX_POPUPS} more notifications`, { description: 'Open the bell to see them.', duration: POPUP_MS });
  }, [data, queryClient]);
}
