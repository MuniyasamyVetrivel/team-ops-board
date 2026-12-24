import type { LeadSource } from '../targets/api';
import type { EmailEngagement, LeadFollowUpStatus, LeadOrigin, LeadRecordType, LeadStatus, LeadType, LinkKind } from './api';

export const LEAD_TYPE_LABELS: Record<LeadType, string> = {
  PROSPECTIVE: 'Prospective lead',
  PROMOTIONAL_ENQUIRY: 'Promotional enquiry',
  JOB_ENQUIRY: 'Job enquiry',
};

/** Shorter, for tabs and badges. */
export const LEAD_TYPE_SHORT_LABELS: Record<LeadType, string> = {
  PROSPECTIVE: 'Prospective',
  PROMOTIONAL_ENQUIRY: 'Promotional',
  JOB_ENQUIRY: 'Job enquiry',
};

export const LEAD_TYPE_HINTS: Record<LeadType, string> = {
  PROSPECTIVE: 'A possible customer. Counts towards lead targets.',
  PROMOTIONAL_ENQUIRY: 'Someone offering their own services. Kept, but not counted.',
  JOB_ENQUIRY: 'Someone asking about a job. Kept, but not counted.',
};

export const EMAIL_ENGAGEMENT_LABELS: Record<EmailEngagement, string> = {
  OPENED: 'Opened',
  CLICKED: 'Opened and clicked',
};

export const LEAD_STATUS_LABELS: Record<LeadStatus, string> = {
  NEW: 'New',
  CONTACTED: 'Contacted',
  QUALIFIED: 'Qualified',
  CONVERTED: 'Converted',
  LOST: 'Lost',
  DISQUALIFIED: 'Disqualified',
  SPAM: 'Spam',
};

export const LEAD_FOLLOW_UP_LABELS: Record<LeadFollowUpStatus, string> = {
  NOT_STARTED: 'Not started',
  PENDING: 'Pending',
  SCHEDULED: 'Scheduled',
  IN_PROGRESS: 'In progress',
  COMPLETED: 'Completed',
  OVERDUE: 'Overdue',
  NOT_REQUIRED: 'Not required',
};

export const LEAD_RECORD_TYPE_LABELS: Record<LeadRecordType, string> = {
  INDIVIDUAL: 'Individual contact',
  COMPANY: 'Company only',
};

export const LEAD_ORIGIN_LABELS: Record<LeadOrigin, string> = {
  MANUAL: 'Entered by hand',
  CSV: 'CSV import',
  WEBSITE: 'Website form',
  CRM: 'CRM',
  EMAIL_REPORT: 'Email campaign report upload',
  RB2B: 'RB2B upload',
};

export const LINK_KIND_LABELS: Record<LinkKind, string> = {
  EMAIL_CAMPAIGN: 'Email campaign',
  PAID_CAMPAIGN: 'Paid campaign',
  CONTENT: 'Content',
};

/** What the link picker asks for, per kind. */
export const LINK_KIND_HINTS: Record<LinkKind, string> = {
  EMAIL_CAMPAIGN: 'Sent email campaigns',
  PAID_CAMPAIGN: 'Started paid campaigns',
  CONTENT: 'Published content',
};

/** The input field each link kind fills in SaveLead. */
export function linkFields(kind: LinkKind | null, id: number | null) {
  return {
    emailCampaignId: kind === 'EMAIL_CAMPAIGN' ? id : null,
    paidCampaignId: kind === 'PAID_CAMPAIGN' ? id : null,
    contentItemId: kind === 'CONTENT' ? id : null,
  };
}

/**
 * Chart series: the five sources with their own lead targets, and the rest together, so each gets one of the six
 * categorical chart tokens.
 */
export const TREND_SERIES: { key: string; label: string; sources: LeadSource[]; color: string }[] = [
  { key: 'organic', label: 'Organic', sources: ['ORGANIC'], color: 'var(--chart-1)' },
  { key: 'email', label: 'Email', sources: ['EMAIL'], color: 'var(--chart-2)' },
  { key: 'linkedin', label: 'LinkedIn', sources: ['LINKEDIN'], color: 'var(--chart-3)' },
  { key: 'paid', label: 'Paid campaign', sources: ['PAID_CAMPAIGN'], color: 'var(--chart-4)' },
  { key: 'blog', label: 'Blog', sources: ['BLOG'], color: 'var(--chart-5)' },
  { key: 'other', label: 'Website, referral & other', sources: ['WEBSITE', 'REFERRAL', 'OTHER'], color: 'var(--chart-6)' },
];
