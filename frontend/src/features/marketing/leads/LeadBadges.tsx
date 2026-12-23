import { Ban, CalendarClock, CircleCheck, CircleDashed, CircleMinus, CircleX, Hourglass, PhoneCall, Play, ShieldAlert, Sparkles, Star, TriangleAlert, type LucideIcon } from 'lucide-react';

import { Badge, type BadgeProps } from '@/components/ui/badge';

import type { LeadFollowUpStatus, LeadStatus } from './api';
import { LEAD_FOLLOW_UP_LABELS, LEAD_STATUS_LABELS } from './lead-meta';

const STATUS_STYLE: Record<LeadStatus, { tone: BadgeProps['tone']; icon: LucideIcon }> = {
  NEW: { tone: 'primary', icon: Sparkles },
  CONTACTED: { tone: 'neutral', icon: PhoneCall },
  QUALIFIED: { tone: 'warning', icon: Star },
  CONVERTED: { tone: 'success', icon: CircleCheck },
  LOST: { tone: 'danger', icon: CircleX },
  DISQUALIFIED: { tone: 'neutral', icon: Ban },
  SPAM: { tone: 'danger', icon: ShieldAlert },
};

export function LeadStatusBadge({ status }: { status: LeadStatus }) {
  const { tone, icon: Icon } = STATUS_STYLE[status];
  return (
    <Badge tone={tone}>
      <Icon aria-hidden />
      {LEAD_STATUS_LABELS[status]}
    </Badge>
  );
}

const FOLLOW_UP_STYLE: Record<LeadFollowUpStatus, { tone: BadgeProps['tone']; icon: LucideIcon }> = {
  NOT_STARTED: { tone: 'neutral', icon: CircleDashed },
  PENDING: { tone: 'warning', icon: Hourglass },
  SCHEDULED: { tone: 'primary', icon: CalendarClock },
  IN_PROGRESS: { tone: 'primary', icon: Play },
  COMPLETED: { tone: 'success', icon: CircleCheck },
  OVERDUE: { tone: 'danger', icon: TriangleAlert },
  NOT_REQUIRED: { tone: 'neutral', icon: CircleMinus },
};

export function FollowUpBadge({ status }: { status: LeadFollowUpStatus }) {
  const { tone, icon: Icon } = FOLLOW_UP_STYLE[status];
  return (
    <Badge tone={tone} title="Follow-up status">
      <Icon aria-hidden />
      {LEAD_FOLLOW_UP_LABELS[status]}
    </Badge>
  );
}
