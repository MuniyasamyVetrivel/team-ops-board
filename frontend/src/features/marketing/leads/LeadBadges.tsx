import { Ban, BriefcaseBusiness, CalendarClock, CircleCheck, CircleDashed, CircleMinus, CircleX, Hourglass, Megaphone, PhoneCall, Play, ShieldAlert, Sparkles, Star, TriangleAlert, UserSearch, type LucideIcon } from 'lucide-react';

import { Badge, type BadgeProps } from '@/components/ui/badge';

import type { LeadFollowUpStatus, LeadStatus, LeadType } from './api';
import { LEAD_FOLLOW_UP_LABELS, LEAD_STATUS_LABELS, LEAD_TYPE_SHORT_LABELS } from './lead-meta';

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

const TYPE_STYLE: Record<LeadType, { tone: BadgeProps['tone']; icon: LucideIcon }> = {
  PROSPECTIVE: { tone: 'primary', icon: UserSearch },
  PROMOTIONAL_ENQUIRY: { tone: 'neutral', icon: Megaphone },
  JOB_ENQUIRY: { tone: 'neutral', icon: BriefcaseBusiness },
};

export function LeadTypeBadge({ type }: { type: LeadType }) {
  const { tone, icon: Icon } = TYPE_STYLE[type];
  return (
    <Badge tone={tone}>
      <Icon aria-hidden />
      {LEAD_TYPE_SHORT_LABELS[type]}
    </Badge>
  );
}
