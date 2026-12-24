import type { LeadSource } from '../targets/api';
import type { LinkKind, LinkOption } from './api';

/** Mirrors LeadSourceType: where exactly a lead came from (docs/leads-feature). */
export type LeadSourceType =
  | 'EMAIL_CAMPAIGN'
  | 'LINKEDIN_CAMPAIGN'
  | 'BOOTH_VISITOR'
  | 'EVENT_REGISTRATION'
  | 'WEBINAR_REGISTRATION'
  | 'WEBINAR_ATTENDEE'
  | 'WEBSITE_CONTENT_DOWNLOAD'
  | 'WEBSITE_FORM_SUBMISSION'
  | 'TRACKING_TOOL'
  | 'WEBSITE_VISITOR'
  | 'GOOGLE_ORGANIC_SEARCH'
  | 'DIRECT'
  | 'LINKEDIN_LIKE'
  | 'LINKEDIN_COMMENT'
  | 'LINKEDIN_SHARE'
  | 'LINKEDIN_LEAD_FORM_SUBMISSION'
  | 'LINKEDIN_VISITOR'
  | 'LINKEDIN_PAGE_FOLLOW'
  | 'DIRECT_EMAIL'
  | 'DIRECT_LINKEDIN_MESSAGE'
  | 'FACEBOOK'
  | 'REFERRAL'
  | 'OTHER'
  | 'PAID_CAMPAIGN'
  | 'BLOG';

/** Mirrors LeadDtos.SourceFields: the extra details a source asks for. */
export type SourceFieldKey =
  | 'campaignName'
  | 'eventName'
  | 'webinarName'
  | 'contentDownloaded'
  | 'pagesVisited'
  | 'formName'
  | 'landingPage'
  | 'postUrl'
  | 'sourceDetails'
  | 'referredBy'
  | 'trafficSource';

export type SourceFields = Record<SourceFieldKey, string | null>;

export const SOURCE_FIELD_KEYS: SourceFieldKey[] = ['campaignName', 'eventName', 'webinarName', 'contentDownloaded', 'pagesVisited', 'formName', 'landingPage', 'postUrl', 'sourceDetails', 'referredBy', 'trafficSource'];

/** Label and length limit (as in SourceFields) of each detail. */
export const SOURCE_FIELD_META: Record<SourceFieldKey, { label: string; max: number; multiline?: boolean; placeholder?: string }> = {
  campaignName: { label: 'Campaign name', max: 200 },
  eventName: { label: 'Event name', max: 200 },
  webinarName: { label: 'Webinar name', max: 200 },
  contentDownloaded: { label: 'Content downloaded', max: 500 },
  pagesVisited: { label: 'Pages visited', max: 2000, multiline: true, placeholder: 'One page per line' },
  formName: { label: 'Form name', max: 200 },
  landingPage: { label: 'Landing page', max: 500, placeholder: '/sap-testing or https://…' },
  postUrl: { label: 'Post URL', max: 500, placeholder: 'https://…' },
  sourceDetails: { label: 'Source details', max: 2000, multiline: true },
  referredBy: { label: 'Referred by', max: 200 },
  trafficSource: { label: 'Traffic source', max: 100, placeholder: 'Google, LinkedIn, Bing…' },
};

interface SourceMeta {
  label: string;
  /** The channel it counts towards (targets, dashboard, reports). */
  channel: LeadSource;
  fields: SourceFieldKey[];
}

/** Mirrors LeadSourceType: label, channel and the details each source asks for. */
export const LEAD_SOURCE_TYPES: Record<LeadSourceType, SourceMeta> = {
  EMAIL_CAMPAIGN: { label: 'Email campaign', channel: 'EMAIL', fields: ['campaignName', 'pagesVisited'] },
  LINKEDIN_CAMPAIGN: { label: 'LinkedIn campaign', channel: 'LINKEDIN', fields: ['campaignName'] },
  BOOTH_VISITOR: { label: 'Booth visitor', channel: 'OTHER', fields: ['eventName'] },
  EVENT_REGISTRATION: { label: 'Event registration', channel: 'OTHER', fields: ['eventName'] },
  WEBINAR_REGISTRATION: { label: 'Webinar registration', channel: 'OTHER', fields: ['webinarName'] },
  WEBINAR_ATTENDEE: { label: 'Webinar attendee', channel: 'OTHER', fields: ['webinarName'] },
  WEBSITE_CONTENT_DOWNLOAD: { label: 'Website content download', channel: 'WEBSITE', fields: ['contentDownloaded', 'pagesVisited'] },
  WEBSITE_FORM_SUBMISSION: { label: 'Website form submission', channel: 'WEBSITE', fields: ['formName', 'pagesVisited'] },
  TRACKING_TOOL: { label: 'Tracking tool', channel: 'WEBSITE', fields: ['trafficSource', 'landingPage', 'pagesVisited'] },
  WEBSITE_VISITOR: { label: 'Website visitor', channel: 'WEBSITE', fields: ['trafficSource', 'landingPage', 'pagesVisited'] },
  GOOGLE_ORGANIC_SEARCH: { label: 'Google organic search', channel: 'ORGANIC', fields: ['landingPage', 'pagesVisited'] },
  DIRECT: { label: 'Direct', channel: 'WEBSITE', fields: ['landingPage', 'pagesVisited'] },
  LINKEDIN_LIKE: { label: 'LinkedIn like', channel: 'LINKEDIN', fields: ['postUrl'] },
  LINKEDIN_COMMENT: { label: 'LinkedIn comment', channel: 'LINKEDIN', fields: ['postUrl'] },
  LINKEDIN_SHARE: { label: 'LinkedIn share', channel: 'LINKEDIN', fields: ['postUrl'] },
  LINKEDIN_LEAD_FORM_SUBMISSION: { label: 'LinkedIn lead form submission', channel: 'LINKEDIN', fields: ['campaignName', 'formName'] },
  LINKEDIN_VISITOR: { label: 'LinkedIn visitor', channel: 'LINKEDIN', fields: ['sourceDetails'] },
  LINKEDIN_PAGE_FOLLOW: { label: 'LinkedIn page follow', channel: 'LINKEDIN', fields: ['sourceDetails'] },
  DIRECT_EMAIL: { label: 'Direct email', channel: 'EMAIL', fields: ['sourceDetails'] },
  DIRECT_LINKEDIN_MESSAGE: { label: 'Direct LinkedIn message', channel: 'LINKEDIN', fields: ['sourceDetails'] },
  FACEBOOK: { label: 'Facebook', channel: 'OTHER', fields: ['postUrl', 'sourceDetails'] },
  REFERRAL: { label: 'Referral', channel: 'REFERRAL', fields: ['referredBy'] },
  OTHER: { label: 'Other', channel: 'OTHER', fields: ['sourceDetails'] },
  PAID_CAMPAIGN: { label: 'Paid campaign', channel: 'PAID_CAMPAIGN', fields: ['campaignName'] },
  BLOG: { label: 'Blog', channel: 'BLOG', fields: ['contentDownloaded', 'pagesVisited'] },
};

/** The source picker's groups, in the order of the "Lead Source Information" diagram. */
export const LEAD_SOURCE_GROUPS: { label: string; sources: LeadSourceType[] }[] = [
  { label: 'Campaigns', sources: ['EMAIL_CAMPAIGN', 'LINKEDIN_CAMPAIGN', 'PAID_CAMPAIGN'] },
  { label: 'Events', sources: ['BOOTH_VISITOR', 'EVENT_REGISTRATION'] },
  { label: 'Webinars', sources: ['WEBINAR_REGISTRATION', 'WEBINAR_ATTENDEE'] },
  { label: 'Website', sources: ['WEBSITE_CONTENT_DOWNLOAD', 'WEBSITE_FORM_SUBMISSION', 'TRACKING_TOOL', 'WEBSITE_VISITOR', 'GOOGLE_ORGANIC_SEARCH', 'DIRECT', 'BLOG'] },
  { label: 'LinkedIn engagement', sources: ['LINKEDIN_LIKE', 'LINKEDIN_COMMENT', 'LINKEDIN_SHARE', 'LINKEDIN_LEAD_FORM_SUBMISSION'] },
  { label: 'Direct outreach and other', sources: ['LINKEDIN_VISITOR', 'LINKEDIN_PAGE_FOLLOW', 'DIRECT_EMAIL', 'DIRECT_LINKEDIN_MESSAGE', 'OTHER'] },
  { label: 'Social and referral', sources: ['FACEBOOK', 'REFERRAL'] },
];

export function sourceLabel(source: LeadSourceType): string {
  return LEAD_SOURCE_TYPES[source].label;
}

/** Mirrors LeadRules.linkFor: which campaign or content a source may name, if any. */
export function linkKindFor(source: LeadSourceType): LinkKind | null {
  switch (source) {
    case 'EMAIL_CAMPAIGN':
      return 'EMAIL_CAMPAIGN';
    case 'LINKEDIN_CAMPAIGN':
    case 'LINKEDIN_LEAD_FORM_SUBMISSION':
    case 'PAID_CAMPAIGN':
      return 'PAID_CAMPAIGN';
    case 'WEBSITE_CONTENT_DOWNLOAD':
    case 'BLOG':
      return 'CONTENT';
    default:
      return null;
  }
}

/** A LinkedIn lead can only name a LinkedIn campaign (the server rejects others with INVALID_LINK). */
export function linkFits(source: LeadSourceType, option: Pick<LinkOption, 'kind' | 'detail'>): boolean {
  if (linkKindFor(source) !== option.kind) return false;
  return LEAD_SOURCE_TYPES[source].channel !== 'LINKEDIN' || option.detail === 'LINKEDIN';
}

/** Keeps the details `source` asks for and clears the rest, as the server does. */
export function sourceFieldsFor(source: LeadSourceType, values: Record<SourceFieldKey, string>): SourceFields {
  const asked = new Set(LEAD_SOURCE_TYPES[source].fields);
  return Object.fromEntries(SOURCE_FIELD_KEYS.map((key) => [key, asked.has(key) ? values[key].trim() || null : null])) as SourceFields;
}
