import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { toast } from 'sonner';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { api } from '@/lib/api/client';
import { superAdmin, webEmployee } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';
import { taskDetail } from '@/test/task-fixtures';

import { TaskDrawer } from './TaskDrawer';

const originalAdapter = api.defaults.adapter;

const common = {
  'GET /departments': () => [{ id: 5, name: 'Web Development', code: 'WEBDEV', description: null, status: 'ACTIVE', manager: null, memberCount: 3, secondaryMemberCount: 0 }],
  'GET /projects/options': () => [],
};

describe('TaskDrawer', () => {
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
  });

  it('shows the task with its overdue state and changes status through the API', async () => {
    let sent: unknown;
    mockApi({
      ...common,
      'GET /tasks/42': () => taskDetail(),
      'PUT /tasks/42/status': (config) => {
        sent = JSON.parse(config.data as string);
        return taskDetail({ status: 'COMPLETED', dueState: 'NONE', completedAt: '2026-10-07T10:00:00Z', version: 4 });
      },
    });

    renderPage(<TaskDrawer taskId={42} onClose={() => undefined} />, webEmployee);

    expect(await screen.findByRole('heading', { name: 'Fix contact form validation' })).toBeInTheDocument();
    expect(screen.getByText(/Overdue ·/)).toBeInTheDocument();

    await userEvent.selectOptions(screen.getByLabelText('Status'), 'COMPLETED');

    await waitFor(() => expect(sent).toEqual({ status: 'COMPLETED' }));
    expect(screen.queryByRole('option', { name: 'Cancelled' })).not.toBeInTheDocument();
  });

  it('is read-only for watchers without edit rights', async () => {
    mockApi({
      ...common,
      'GET /tasks/42': () => taskDetail({ permissions: { canEdit: false, canAssign: false, canCancel: false, canComment: true, canWatch: true, canEditDates: false, canSetTimer: false, canNotify: false } }),
    });

    renderPage(<TaskDrawer taskId={42} onClose={() => undefined} />, webEmployee);

    expect(await screen.findByText('View only')).toBeInTheDocument();
    expect(screen.getByLabelText('Status')).toBeDisabled();
    expect(screen.getByLabelText('Priority')).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Edit title' })).not.toBeInTheDocument();
    expect(screen.getByLabelText('New comment')).toBeInTheDocument();
  });

  it('shows the audit timeline in the History tab, loading it only when opened', async () => {
    const user = userEvent.setup();
    let historyRequests = 0;
    const entry = {
      module: 'TASKS',
      moduleLabel: 'Tasks',
      entityType: 'TASK',
      entityTypeLabel: 'Task',
      entityId: 42,
      entityLabel: 'TSK-000042',
      parentType: null,
      parentId: null,
      ipAddress: null,
      userAgent: null,
    };
    mockApi({
      ...common,
      'GET /tasks/42': () => taskDetail(),
      'GET /history/TASK/42': () => {
        historyRequests += 1;
        return {
          content: [
            {
              ...entry,
              id: 2,
              action: 'RECORD_UPDATED',
              actionLabel: 'Task edited',
              actor: null,
              details: { changes: { priority: { from: 'MEDIUM', to: 'HIGH' } } },
              createdAt: '2026-10-08T09:00:00.300Z',
            },
            { ...entry, id: 1, action: 'TASK_STATUS_CHANGED', actionLabel: 'Task status changed', actor: null, details: null, createdAt: '2026-10-08T09:00:00Z' },
          ],
          page: 0,
          size: 50,
          totalElements: 2,
          totalPages: 1,
        };
      },
    });

    renderPage(<TaskDrawer taskId={42} onClose={() => undefined} />, superAdmin);
    await screen.findByRole('heading', { name: 'Fix contact form validation' });
    expect(historyRequests).toBe(0);

    await user.click(screen.getByRole('tab', { name: 'History' }));
    const item = await screen.findByRole('article', { name: 'Task status changed by System' });
    expect(item).toHaveTextContent('Priorityfrom MEDIUMto HIGH');
    expect(screen.getAllByRole('article')).toHaveLength(1);
  });

  it('has no History tab for a normal employee (Super Admin only by default)', async () => {
    let historyRequests = 0;
    mockApi({
      ...common,
      'GET /tasks/42': () => taskDetail(),
      'GET /history/TASK/42': () => {
        historyRequests += 1;
        return { content: [], page: 0, size: 50, totalElements: 0, totalPages: 0 };
      },
    });
    renderPage(<TaskDrawer taskId={42} onClose={() => undefined} />, webEmployee);

    await screen.findByRole('heading', { name: 'Fix contact form validation' });
    expect(screen.getByRole('tab', { name: /Comments/ })).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'History' })).not.toBeInTheDocument();
    expect(historyRequests).toBe(0);
  });

  it('offers Undo after deleting a comment, which brings it back from the recycle bin', async () => {
    const user = userEvent.setup();
    const success = vi.spyOn(toast, 'success').mockReturnValue(1);
    const comment = { id: 7, author: null, body: 'Bring me back', edited: false, createdAt: '2026-10-07T10:00:00Z', updatedAt: '2026-10-07T10:00:00Z' };
    let undone: unknown;
    mockApi({
      ...common,
      'GET /tasks/42': () => taskDetail({ comments: [comment] }),
      'DELETE /tasks/42/comments/7': () => taskDetail({ comments: [] }),
      'POST /recycle-bin/undo': (config) => {
        undone = JSON.parse(config.data as string);
        return { entityType: 'TASK_COMMENT', entityId: 7, label: 'Comment on TSK-000042: Bring me back' };
      },
    });
    renderPage(<TaskDrawer taskId={42} onClose={() => undefined} />, superAdmin);

    await user.click(await screen.findByRole('tab', { name: /Comments/ }));
    await user.click(await screen.findByRole('button', { name: 'Delete comment' }));
    await waitFor(() => expect(screen.queryByText('Bring me back')).not.toBeInTheDocument());

    expect(success).toHaveBeenCalledWith('Comment deleted', expect.anything());
    const action = success.mock.calls[0]![1]!.action as unknown as { onClick: () => void };
    action.onClick();
    await waitFor(() => expect(undone).toEqual({ entityType: 'TASK_COMMENT', entityId: 7 }));
    success.mockRestore();
  });

  it('locks the dates of an assigned task for everyone but a Super Admin', async () => {
    mockApi({
      ...common,
      'GET /tasks/42': () => taskDetail({ permissions: { canEdit: true, canAssign: false, canCancel: false, canComment: true, canWatch: true, canEditDates: false, canSetTimer: false, canNotify: false } }),
    });
    renderPage(<TaskDrawer taskId={42} onClose={() => undefined} />, webEmployee);

    expect(await screen.findByLabelText('Due date')).toBeDisabled();
    expect(screen.getByLabelText('Start date')).toBeDisabled();
    expect(screen.getByLabelText('Priority')).toBeEnabled();
    expect(screen.getByText(/dates are locked once a task is assigned/)).toBeInTheDocument();
    expect(screen.queryByLabelText('Timer ends')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Notify' })).not.toBeInTheDocument();
  });

  it('lets a Super Admin set a timer, notify the assignee and delete the task', async () => {
    const user = userEvent.setup();
    const permissions = { canEdit: true, canAssign: true, canCancel: true, canComment: true, canWatch: true, canEditDates: true, canSetTimer: true, canNotify: true };
    const onClose = vi.fn();
    let timer: { endsAt: string } | undefined;
    let message: unknown;
    let deleted = false;
    mockApi({
      ...common,
      'GET /team': () => ({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 }),
      'GET /tasks/42': () => taskDetail({ permissions }),
      'PUT /tasks/42/timer': (config) => {
        timer = JSON.parse(config.data as string) as { endsAt: string };
        return taskDetail({ permissions, timerEndsAt: timer.endsAt, version: 4 });
      },
      'POST /tasks/42/notify': (config) => {
        message = JSON.parse(config.data as string);
        return '';
      },
      'DELETE /tasks/42': () => {
        deleted = true;
        return '';
      },
    });
    renderPage(<TaskDrawer taskId={42} onClose={onClose} />, superAdmin);

    await user.click(await screen.findByRole('button', { name: '4 hours' }));
    expect(await screen.findByRole('timer')).toHaveTextContent(/^0[34]:/);
    expect(new Date(timer!.endsAt).getTime()).toBeGreaterThan(Date.now());

    await user.click(screen.getByRole('button', { name: 'Notify' }));
    await user.type(screen.getByLabelText('Message (optional)'), 'Please finish today');
    await user.click(screen.getByRole('button', { name: 'Send notification' }));
    await waitFor(() => expect(message).toEqual({ message: 'Please finish today' }));

    await user.click(await screen.findByRole('button', { name: 'Delete' }));
    await user.click(screen.getByRole('button', { name: 'Delete task' }));
    await waitFor(() => expect(deleted).toBe(true));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
  });
});
