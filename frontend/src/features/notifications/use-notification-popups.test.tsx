import { useQueryClient } from '@tanstack/react-query';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { toast } from 'sonner';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { api } from '@/lib/api/client';
import { webEmployee } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';

import { notificationKeys, type AppNotification } from './api';
import { useNotificationPopups } from './use-notification-popups';

const originalAdapter = api.defaults.adapter;

function notification(id: number): AppNotification {
  return { id, type: 'TASK_REMINDER', title: `Reminder ${id}`, body: null, entityType: 'TASK', entityId: 42, read: false, createdAt: '2026-10-08T02:30:00Z' };
}

function Probe({ onOpen }: { onOpen: (n: AppNotification) => void }) {
  const queryClient = useQueryClient();
  useNotificationPopups(onOpen);
  return <button onClick={() => void queryClient.refetchQueries({ queryKey: notificationKeys.all })}>Poll</button>;
}

describe('useNotificationPopups', () => {
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
    vi.restoreAllMocks();
  });

  it('pops up only what arrives after the first load, once', async () => {
    const info = vi.spyOn(toast, 'info').mockReturnValue(1);
    let content = [notification(1)];
    const adapter = mockApi({ 'GET /notifications': () => ({ content, page: 0, size: 20, totalElements: content.length, totalPages: 1 }) });
    renderPage(<Probe onOpen={vi.fn()} />, webEmployee);
    await waitFor(() => expect(adapter).toHaveBeenCalledTimes(1));
    const poll = screen.getByRole('button', { name: 'Poll' });
    await userEvent.click(poll);
    expect(info).not.toHaveBeenCalled();

    content = [notification(2), notification(1)];
    await userEvent.click(poll);
    await waitFor(() => expect(info).toHaveBeenCalledTimes(1));
    expect(info).toHaveBeenCalledWith('Reminder 2', expect.anything());
    await userEvent.click(poll);
    expect(info).toHaveBeenCalledTimes(1);

    content = [7, 6, 5, 4, 3, 2, 1].map(notification);
    await userEvent.click(poll);
    await waitFor(() => expect(info).toHaveBeenCalledWith('2 more notifications', expect.anything()));
  });
});
