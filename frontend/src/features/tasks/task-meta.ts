import type { DueState, TaskPriority, TaskStatus } from './types';

export const STATUS_LABELS: Record<TaskStatus, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  BLOCKED: 'Blocked',
  IN_REVIEW: 'In review',
  COMPLETED: 'Completed',
  CANCELLED: 'Cancelled',
};

export const PRIORITY_LABELS: Record<TaskPriority, string> = {
  URGENT: 'Urgent',
  HIGH: 'High',
  MEDIUM: 'Medium',
  LOW: 'Low',
};

const shortDate = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short' });
const weekdayDate = new Intl.DateTimeFormat(undefined, { weekday: 'short', day: 'numeric', month: 'short' });

/** Parses a server LocalDate ("2026-10-07") as a calendar date, not a UTC instant. */
export function parseLocalDate(value: string): Date {
  const [year, month, day] = value.split('-').map(Number);
  return new Date(year ?? 1970, (month ?? 1) - 1, day ?? 1);
}

/** Text for a due date, given the server-computed due state. */
export function dueLabel(dueDate: string | null, state: DueState): string {
  if (!dueDate) return 'No due date';
  const date = parseLocalDate(dueDate);
  switch (state) {
    case 'OVERDUE':
      return `Overdue · ${shortDate.format(date)}`;
    case 'DUE_TODAY':
      return 'Due today';
    case 'DUE_SOON':
      return weekdayDate.format(date);
    default:
      return shortDate.format(date);
  }
}

/** Human-readable label for a task_history field name. */
export function historyLabel(field: string): string {
  const labels: Record<string, string> = {
    created: 'created the task',
    status: 'changed status',
    reopened: 'reopened the task',
    assignee: 'changed assignee',
    priority: 'changed priority',
    dueDate: 'changed due date',
    timer: 'changed the timer',
    startDate: 'changed start date',
    estimatedHours: 'changed estimate',
    actualHours: 'logged hours',
    title: 'renamed the task',
    description: 'edited the description',
    department: 'moved department',
    project: 'changed project',
    tags: 'changed tags',
  };
  return labels[field] ?? field;
}

/** Formats a history value: status codes become labels, everything else is shown as is. */
export function historyValue(value: string | null): string {
  if (value === null || value === '') return '—';
  return (STATUS_LABELS as Record<string, string>)[value] ?? (PRIORITY_LABELS as Record<string, string>)[value] ?? value;
}

/** Time left as "2d 04:12:33" or "04:12:33". */
export function formatCountdown(ms: number): string {
  const total = Math.max(Math.ceil(ms / 1000), 0);
  const pad = (n: number) => String(n).padStart(2, '0');
  const days = Math.floor(total / 86_400);
  const clock = `${pad(Math.floor((total % 86_400) / 3600))}:${pad(Math.floor((total % 3600) / 60))}:${pad(total % 60)}`;
  return days > 0 ? `${days}d ${clock}` : clock;
}

/** An instant as the value of a datetime-local input, in the viewer's own time zone. */
export function toLocalInput(iso: string | null): string {
  if (!iso) return '';
  const date = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function formatHours(hours: number | null | undefined): string {
  return hours === null || hours === undefined ? '—' : `${Number(hours).toLocaleString(undefined, { maximumFractionDigits: 1 })} h`;
}
