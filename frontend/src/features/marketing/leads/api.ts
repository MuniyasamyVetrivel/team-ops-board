import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import { api } from '@/lib/api/client';
import { downloadFile } from '@/lib/api/download';
import { cleanParams, serializeParams, type PageResponse, type UserSummary } from '@/lib/api/types';

import type { MarketingPeriod } from '../api';
import type { LeadSource, TargetItem } from '../targets/api';
import type { LeadSourceType, SourceFields } from './lead-sources';

export type LeadStatus = 'NEW' | 'CONTACTED' | 'QUALIFIED' | 'CONVERTED' | 'LOST' | 'DISQUALIFIED' | 'SPAM';
export type LeadFollowUpStatus = 'NOT_STARTED' | 'PENDING' | 'SCHEDULED' | 'IN_PROGRESS' | 'COMPLETED' | 'OVERDUE' | 'NOT_REQUIRED';
export type LeadRecordType = 'INDIVIDUAL' | 'COMPANY';
/** Mirrors LeadType: only a prospective lead counts towards targets, the dashboard and reports. */
export type LeadType = 'PROSPECTIVE' | 'PROMOTIONAL_ENQUIRY' | 'JOB_ENQUIRY';
export type EmailEngagement = 'OPENED' | 'CLICKED';
export type LeadOrigin = 'MANUAL' | 'CSV' | 'WEBSITE' | 'CRM' | 'EMAIL_REPORT' | 'RB2B';
export type LinkKind = 'EMAIL_CAMPAIGN' | 'PAID_CAMPAIGN' | 'CONTENT';

export const LEAD_STATUSES: LeadStatus[] = ['NEW', 'CONTACTED', 'QUALIFIED', 'CONVERTED', 'LOST', 'DISQUALIFIED', 'SPAM'];
export const LEAD_FOLLOW_UP_STATUSES: LeadFollowUpStatus[] = ['NOT_STARTED', 'PENDING', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'OVERDUE', 'NOT_REQUIRED'];
export const LEAD_TYPES: LeadType[] = ['PROSPECTIVE', 'PROMOTIONAL_ENQUIRY', 'JOB_ENQUIRY'];
export const EMAIL_ENGAGEMENTS: EmailEngagement[] = ['OPENED', 'CLICKED'];

/** The import type of LeadCsvImporter. */
export const LEAD_IMPORT_TYPE = 'marketing-leads';

/** The lead uploads, in menu order: EmailCampaignLeadImporter, Rb2bLeadImporter, then LeadCsvImporter. */
export const LEAD_UPLOAD_TYPES = ['email-campaign-leads', 'rb2b-leads', LEAD_IMPORT_TYPE] as const;

/** Mirrors LeadDtos.LeadLink; `date` is when the campaign was sent or started, or the content published. */
export interface LeadLink {
  kind: LinkKind;
  id: number;
  name: string;
  date: string | null;
}

interface DepartmentRef {
  id: number;
  name: string;
  code: string;
}

/**
 * Mirrors LeadDtos.LeadItem. `source` is the channel `sourceType` counts towards; `displayName` is the contact's name,
 * or the company of a company-only lead. `receivedTime` is business time ("HH:mm" or
 * "HH:mm:ss"); `lastContactedAt` an instant. `counted`: a prospective lead that is not spam, so it counts towards
 * targets and lead figures.
 */
export interface Lead {
  id: number;
  code: string;
  leadType: LeadType;
  recordType: LeadRecordType;
  name: string | null;
  displayName: string;
  designation: string | null;
  company: string | null;
  email: string | null;
  phone: string | null;
  linkedinUrl: string | null;
  companyWebsite: string | null;
  companyLinkedinUrl: string | null;
  country: string | null;
  location: string | null;
  industry: string | null;
  /** Employees count, as reported ("51-200"). */
  companySize: string | null;
  companyLocation: string | null;
  sourceType: LeadSourceType;
  source: LeadSource;
  sourceFields: SourceFields;
  /** Email campaign leads only. */
  emailEngagement: EmailEngagement | null;
  counted: boolean;
  link: LeadLink | null;
  department: DepartmentRef | null;
  leadDate: string;
  receivedTime: string | null;
  status: LeadStatus;
  followUpStatus: LeadFollowUpStatus;
  lastContactedAt: string | null;
  owner: UserSummary | null;
  /** M-Team notes. */
  notes: string | null;
  /** S-Team update. */
  salesUpdate: string | null;
  provider: LeadOrigin;
  externalId: string | null;
  createdBy: UserSummary | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** Mirrors LeadDtos.LinkOption; `detail` is the campaign type, ad platform or content type. */
export interface LinkOption {
  kind: LinkKind;
  id: number;
  name: string;
  date: string | null;
  detail: string | null;
}

/** Mirrors LeadDtos.SourceCount; `target` only when the viewer may see targets. */
export interface SourceCount {
  source: LeadSource;
  leads: number;
  comparison: number;
  target: TargetItem | null;
}

export interface StatusCount {
  status: LeadStatus;
  leads: number;
}

export interface LinkCount {
  kind: LinkKind;
  id: number;
  name: string;
  leads: number;
}

/** Mirrors LeadDtos.LeadSummary. Every source and status is present, zeros included. */
export interface LeadSummary {
  period: MarketingPeriod;
  comparisonPeriod: MarketingPeriod;
  total: number;
  comparisonTotal: number;
  /** Converted ÷ all leads of the month (spam is not a lead); null when there are none. */
  convertedPct: number | null;
  targetsVisible: boolean;
  /** The Website Leads target of the month. */
  totalTarget: TargetItem | null;
  bySource: SourceCount[];
  byStatus: StatusCount[];
  topLinks: LinkCount[];
}

/** Mirrors LeadDtos.MonthCounts. */
export interface LeadMonthCounts {
  period: MarketingPeriod;
  total: number;
  bySource: Record<LeadSource, number>;
}

/** Mirrors LeadDtos.AnnualLeads: January to December, zeros included. */
export interface AnnualLeads {
  year: number;
  total: number;
  previousYearTotal: number;
  /** Every year together. */
  allTimeTotal: number;
  convertedPct: number | null;
  bySource: Record<LeadSource, number>;
  byStatus: StatusCount[];
  topLinks: LinkCount[];
  months: LeadMonthCounts[];
}

/** Mirrors LeadDtos.VisitWay: one way of coming, and for email campaigns what the contact did. */
export interface VisitWay {
  sourceType: LeadSourceType;
  engagement: EmailEngagement | null;
  visits: number;
}

/** Mirrors LeadDtos.RepeatVisitor: `ways` most visits first, `visits` newest first. */
export interface RepeatVisitor {
  recordType: LeadRecordType;
  displayName: string;
  designation: string | null;
  company: string | null;
  email: string | null;
  phone: string | null;
  country: string | null;
  visitCount: number;
  firstDate: string;
  lastDate: string;
  ways: VisitWay[];
  visits: {
    leadId: number;
    code: string;
    date: string;
    time: string | null;
    sourceType: LeadSourceType;
    engagement: EmailEngagement | null;
    campaignName: string | null;
    pagesVisited: string | null;
  }[];
}

export interface RepeatVisitorQuery {
  search?: string;
  ownerId?: number;
  page: number;
  size: number;
}

export interface LeadQuery {
  search?: string;
  leadType?: LeadType[];
  recordType?: LeadRecordType[];
  source?: LeadSource[];
  sourceType?: LeadSourceType[];
  status?: LeadStatus[];
  followUp?: LeadFollowUpStatus[];
  engagement?: EmailEngagement[];
  ownerId?: number;
  month?: number;
  year?: number;
  /** Inclusive date range (YYYY-MM-DD) by date received. */
  from?: string;
  to?: string;
  emailCampaignId?: number;
  paidCampaignId?: number;
  contentItemId?: number;
  page?: number;
  size?: number;
  sort?: string;
}

export interface LeadSummaryQuery {
  month: number;
  year: number;
  compareMonth?: number;
  compareYear?: number;
  ownerId?: number;
}

export interface LeadTrendQuery {
  month: number;
  year: number;
  months: number;
  ownerId?: number;
}

/**
 * Mirrors LeadDtos.SaveLead; `version` only when updating. An individual needs a name, a company-only lead a company.
 * At most one link, of the kind the source takes.
 */
export interface SaveLeadInput {
  version?: number;
  leadType: LeadType;
  recordType: LeadRecordType;
  name: string | null;
  designation: string | null;
  company: string | null;
  email: string | null;
  phone: string | null;
  linkedinUrl: string | null;
  companyWebsite: string | null;
  companyLinkedinUrl: string | null;
  country: string | null;
  location: string | null;
  industry: string | null;
  companySize: string | null;
  companyLocation: string | null;
  sourceType: LeadSourceType;
  sourceFields: SourceFields;
  emailEngagement: EmailEngagement | null;
  emailCampaignId: number | null;
  paidCampaignId: number | null;
  contentItemId: number | null;
  departmentId: number | null;
  leadDate: string;
  receivedTime: string | null;
  status: LeadStatus;
  followUpStatus: LeadFollowUpStatus;
  lastContactedAt: string | null;
  ownerId: number | null;
  notes: string | null;
  salesUpdate: string | null;
}

export const leadKeys = {
  all: ['marketing', 'leads'] as const,
  list: (query: LeadQuery) => [...leadKeys.all, 'list', query] as const,
  detail: (id: number) => [...leadKeys.all, 'detail', id] as const,
  summary: (query: LeadSummaryQuery) => [...leadKeys.all, 'summary', query] as const,
  trend: (query: LeadTrendQuery) => [...leadKeys.all, 'trend', query] as const,
  annual: (query: { year: number; ownerId?: number }) => [...leadKeys.all, 'annual', query] as const,
  repeatVisitors: (query: RepeatVisitorQuery) => [...leadKeys.all, 'repeat-visitors', query] as const,
  linkOptions: (kind: LinkKind, search: string) => [...leadKeys.all, 'link-options', kind, search] as const,
};

const get = <T,>(url: string, params?: object) =>
  api.get<T>(url, params ? { params: cleanParams(params), paramsSerializer: serializeParams } : undefined).then((response) => response.data);

export function useLeads(query: LeadQuery) {
  return useQuery({ queryKey: leadKeys.list(query), queryFn: () => get<PageResponse<Lead>>('/marketing/leads', query), placeholderData: keepPreviousData });
}

export function useLead(id: number | null) {
  return useQuery({ queryKey: leadKeys.detail(id ?? 0), queryFn: () => get<Lead>(`/marketing/leads/${id}`), enabled: id !== null });
}

export function useLeadSummary(query: LeadSummaryQuery) {
  return useQuery({ queryKey: leadKeys.summary(query), queryFn: () => get<LeadSummary>('/marketing/leads/summary', query), placeholderData: keepPreviousData });
}

/** The whole year at once: all twelve months and the overall totals. */
export function useAnnualLeads(query: { year: number; ownerId?: number }) {
  return useQuery({ queryKey: leadKeys.annual(query), queryFn: () => get<AnnualLeads>('/marketing/leads/annual', query), placeholderData: keepPreviousData });
}

/** People and companies that came more than once, whatever their dates, most visits first. */
export function useRepeatVisitors(query: RepeatVisitorQuery) {
  return useQuery({ queryKey: leadKeys.repeatVisitors(query), queryFn: () => get<PageResponse<RepeatVisitor>>('/marketing/leads/repeat-visitors', query), placeholderData: keepPreviousData });
}

export function useLeadTrend(query: LeadTrendQuery) {
  return useQuery({
    queryKey: leadKeys.trend(query),
    queryFn: () => get<{ months: LeadMonthCounts[] }>('/marketing/leads/trend', query).then((data) => data.months),
    placeholderData: keepPreviousData,
  });
}

/** Campaigns or content a lead can name (newest 20 matching `search`); off while the source takes no link. */
export function useLeadLinkOptions(kind: LinkKind | null, search: string) {
  return useQuery({
    queryKey: leadKeys.linkOptions(kind ?? 'CONTENT', search),
    queryFn: () => get<LinkOption[]>('/marketing/leads/link-options', { kind, search }),
    enabled: kind !== null,
    placeholderData: keepPreviousData,
    staleTime: 60_000,
  });
}

/**
 * A lead moves the list, the summary, the trend and the lead targets; it can also make a campaign undeletable, so the
 * campaign caches refresh too. A returned lead replaces the cached detail.
 */
function useLeadMutation<V>(mutationFn: (variables: V) => Promise<Lead | number>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    onSuccess: (result) => {
      if (typeof result === 'number') queryClient.removeQueries({ queryKey: leadKeys.detail(result) });
      else queryClient.setQueryData(leadKeys.detail(result.id), result);
      void queryClient.invalidateQueries({ queryKey: [...leadKeys.all, 'list'] });
      void queryClient.invalidateQueries({ queryKey: [...leadKeys.all, 'summary'] });
      void queryClient.invalidateQueries({ queryKey: [...leadKeys.all, 'trend'] });
      void queryClient.invalidateQueries({ queryKey: [...leadKeys.all, 'annual'] });
      void queryClient.invalidateQueries({ queryKey: [...leadKeys.all, 'repeat-visitors'] });
      void queryClient.invalidateQueries({ queryKey: ['marketing', 'targets'] });
      void queryClient.invalidateQueries({ queryKey: ['marketing', 'email'] });
      void queryClient.invalidateQueries({ queryKey: ['marketing', 'paid'] });
    },
  });
}

export function useCreateLead() {
  return useLeadMutation((input: SaveLeadInput) => api.post<Lead>('/marketing/leads', input).then((r) => r.data));
}

export function useUpdateLead(id: number) {
  return useLeadMutation((input: SaveLeadInput) => api.put<Lead>(`/marketing/leads/${id}`, input).then((r) => r.data));
}

export function useChangeLeadStatus(id: number) {
  return useLeadMutation((input: { version: number; status: LeadStatus }) => api.put<Lead>(`/marketing/leads/${id}/status`, input).then((r) => r.data));
}

export function useDeleteLead() {
  return useLeadMutation((id: number) => api.delete(`/marketing/leads/${id}`).then(() => id));
}

/** Most leads one bulk delete takes (LeadDtos.BulkDelete.MAX). */
export const BULK_DELETE_MAX = 1000;

export interface SkippedLead {
  id: number;
  code: string | null;
  displayName: string | null;
  reason: string;
}

export interface BulkDeleteResult {
  deletedIds: number[];
  skipped: SkippedLead[];
}

export interface LeadIds {
  ids: number[];
  total: number;
  truncated: boolean;
}

/** The ids of every lead matching the list's filters (newest first, up to 1,000), to select them all. */
export function fetchLeadIds(query: Omit<LeadQuery, 'page' | 'size' | 'sort'>): Promise<LeadIds> {
  return get<LeadIds>('/marketing/leads/ids', query);
}

/** Deletes many leads at once (to the recycle bin); those it may not delete come back in `skipped`. */
export function useBulkDeleteLeads() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (ids: number[]) => api.post<BulkDeleteResult>('/marketing/leads/bulk-delete', { ids }).then((r) => r.data),
    onSuccess: (result) => {
      result.deletedIds.forEach((id) => queryClient.removeQueries({ queryKey: leadKeys.detail(id) }));
      void queryClient.invalidateQueries({ queryKey: leadKeys.all });
      void queryClient.invalidateQueries({ queryKey: ['marketing', 'targets'] });
      void queryClient.invalidateQueries({ queryKey: ['marketing', 'email'] });
      void queryClient.invalidateQueries({ queryKey: ['marketing', 'paid'] });
    },
  });
}

/** Downloads the leads matching the filters as CSV (opens in Excel). */
export function exportLeads(query: Omit<LeadQuery, 'page' | 'size' | 'sort'>): Promise<void> {
  const search = serializeParams(cleanParams(query));
  return downloadFile(`/marketing/leads/export${search ? `?${search}` : ''}`, exportFileName(query));
}

/** Mirrors LeadController.exportName: e.g. leads-job-enquiry-from-2026-09-01-to-2026-09-30.csv. */
export function exportFileName(query: Omit<LeadQuery, 'page' | 'size' | 'sort'>): string {
  let name = 'leads';
  if (query.leadType?.length === 1) name += `-${query.leadType[0]!.toLowerCase().replaceAll('_', '-')}`;
  if (query.month && query.year) name += `-${query.year}-${String(query.month).padStart(2, '0')}`;
  if (query.from) name += `-from-${query.from}`;
  if (query.to) name += `-to-${query.to}`;
  return `${name}.csv`;
}
