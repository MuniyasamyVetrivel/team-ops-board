import { BellRing, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { toastDeleted } from '@/features/recycle-bin/undo-toast';
import { errorMessage } from '@/lib/api/errors';

import { useDeleteTask, useNotifyAssignee, useSetTimer } from './api';
import { toLocalInput } from './task-meta';
import type { TaskDetail } from './types';

/** "Notify": sends the assignee a reminder now, with an optional message. */
export function NotifyButton({ task }: { task: TaskDetail }) {
  const [open, setOpen] = useState(false);
  const [message, setMessage] = useState('');
  const notify = useNotifyAssignee(task.id);
  const name = task.assignee?.fullName ?? 'the assignee';

  async function send() {
    try {
      await notify.mutateAsync(message.trim() || null);
      toast.success(`${name} has been notified`);
      setOpen(false);
      setMessage('');
    } catch (error) {
      toast.error(errorMessage(error));
    }
  }

  return (
    <>
      <Button variant="outline" size="sm" onClick={() => setOpen(true)}>
        <BellRing aria-hidden />
        Notify
      </Button>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-w-md">
          <DialogHeader>
            <DialogTitle>Notify {name}</DialogTitle>
            <DialogDescription>They get a notification about {task.code} straight away.</DialogDescription>
          </DialogHeader>
          <DialogBody className="space-y-2">
            <Label htmlFor="notify-message">Message (optional)</Label>
            <Textarea id="notify-message" rows={3} maxLength={300} value={message} onChange={(event) => setMessage(event.target.value)} placeholder="Please finish this today" />
          </DialogBody>
          <DialogFooter>
            <Button variant="outline" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button disabled={notify.isPending} onClick={() => void send()}>
              Send notification
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}

/** Moves the task to the recycle bin after a confirmation. */
export function DeleteTaskButton({ task, onDeleted }: { task: TaskDetail; onDeleted: () => void }) {
  const [open, setOpen] = useState(false);
  const remove = useDeleteTask(task.id);

  async function confirm() {
    try {
      await remove.mutateAsync();
      setOpen(false);
      toastDeleted(`${task.code} deleted`, 'TASK', task.id);
      onDeleted();
    } catch (error) {
      toast.error(errorMessage(error));
    }
  }

  return (
    <>
      <Button variant="outline" size="sm" onClick={() => setOpen(true)}>
        <Trash2 aria-hidden />
        Delete
      </Button>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-w-md">
          <DialogHeader>
            <DialogTitle>Delete {task.code}?</DialogTitle>
            <DialogDescription>It moves to the recycle bin with its comments and files. A Super Admin can restore it from there.</DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="outline" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button disabled={remove.isPending} onClick={() => void confirm()}>
              Delete task
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}

const QUICK_TIMERS = [
  { label: '1 hour', hours: 1 },
  { label: '4 hours', hours: 4 },
  { label: '1 day', hours: 24 },
  { label: '1 week', hours: 168 },
];

/** Super Admin: when the task's countdown ends. Picking a time or a quick length saves it. */
export function TimerEditor({ task }: { task: TaskDetail }) {
  const setTimer = useSetTimer(task.id);

  async function save(endsAt: string | null) {
    try {
      await setTimer.mutateAsync(endsAt);
      toast.success(endsAt ? 'Timer set' : 'Timer removed');
    } catch (error) {
      toast.error(errorMessage(error));
    }
  }

  return (
    <div className="space-y-2">
      <Input
        type="datetime-local"
        aria-label="Timer ends"
        defaultValue={toLocalInput(task.timerEndsAt)}
        disabled={setTimer.isPending}
        onBlur={(event) => {
          const { value } = event.target;
          if (value !== toLocalInput(task.timerEndsAt)) void save(value ? new Date(value).toISOString() : null);
        }}
      />
      <div className="flex flex-wrap gap-1">
        {QUICK_TIMERS.map((quick) => (
          <Button
            key={quick.hours}
            type="button"
            variant="outline"
            size="sm"
            className="h-7 px-2 text-xs"
            disabled={setTimer.isPending}
            onClick={() => void save(new Date(Date.now() + quick.hours * 3_600_000).toISOString())}
          >
            {quick.label}
          </Button>
        ))}
        {task.timerEndsAt && (
          <Button type="button" variant="ghost" size="sm" className="h-7 px-2 text-xs" disabled={setTimer.isPending} onClick={() => void save(null)}>
            Remove timer
          </Button>
        )}
      </div>
    </div>
  );
}
