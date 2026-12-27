import { AlarmClock, Hourglass } from 'lucide-react';
import { useEffect, useState } from 'react';

import { Badge } from '@/components/ui/badge';
import { formatDateTime } from '@/lib/format';

import { formatCountdown } from './task-meta';
import { ACTIVE_STATUSES, type TaskStatus } from './types';

/** The current time, updated every second while something is counting down. */
function useNow(running: boolean): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!running) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [running]);
  return now;
}

/** The countdown a Super Admin set on a task, for everyone who sees the task. Nothing without a timer or once closed. */
export function TaskTimer({ endsAt, status }: { endsAt: string | null; status: TaskStatus }) {
  const visible = endsAt !== null && ACTIVE_STATUSES.includes(status);
  const now = useNow(visible);
  if (!visible) return null;
  const left = new Date(endsAt).getTime() - now;
  if (left <= 0) {
    return (
      <Badge tone="danger" title={`Ended ${formatDateTime(endsAt)}`}>
        <AlarmClock aria-hidden />
        Time is up
      </Badge>
    );
  }
  return (
    <Badge tone={left < 3_600_000 ? 'warning' : 'primary'} title={`Ends ${formatDateTime(endsAt)}`}>
      <Hourglass aria-hidden />
      <span role="timer" aria-label="Time left" className="tabular-nums">
        {formatCountdown(left)}
      </span>
    </Badge>
  );
}
