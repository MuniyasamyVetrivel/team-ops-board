import { fireEvent, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { InternalAxiosRequestConfig } from 'axios';
import { toast } from 'sonner';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { api } from '@/lib/api/client';
import type { PageResponse } from '@/lib/api/types';
import { makeUser, webEmployee } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';

import type { MarketingContext } from '../api';
import type { LeadSource, TargetItem, TypeRef } from '../targets/api';
import type { AnnualLeads, BulkDeleteResult, Lead, LeadMonthCounts, LeadSummary, LinkOption, RepeatVisitor } from './api';
import LeadsPage from './LeadsPage';

const originalAdapter = api.defaults.adapter;

const priya = { id: 5, fullName: 'Priya Menon', email: 'priya.menon@teamops.local', jobTitle: 'Digital Marketing Manager', status: 'ACTIVE' as const };
const dm = { id: 7, name: 'Digital Marketing', code: 'DM' };

const context: MarketingContext = {
  today: '2026-10-09',
  currentPeriod: { month: 10, year: 2026, label: 'October 2026' },
  years: [2027, 2026, 2025],
  owners: [priya],
  behindThresholdPct: 60,
};

const viewer = makeUser(['EMPLOYEE'], [...webEmployee.permissions, 'MARKETING_VIEW', 'LEAD_VIEW'], { id: 12, department: dm });
const editor = makeUser(['EMPLOYEE'], [...webEmployee.permissions, 'MARKETING_VIEW', 'LEAD_VIEW', 'LEAD_EDIT', 'TARGET_VIEW'], { id: 5, department: dm });

const websiteLeads: TypeRef = { id: 1, code: 'WEBSITE_LEADS', name: 'Website Leads', unit: 'COUNT', actualSource: 'LEADS', automatic: true };
const emailLeads: TypeRef = { id: 2, code: 'EMAIL_LEADS', name: 'Email Leads', unit: 'COUNT', actualSource: 'LEADS_BY_SOURCE', automatic: true };

function target(overrides: Partial<TargetItem>): TargetItem {
  return {
    id: 1,
    type: websiteLeads,
    month: 10,
    year: 2026,
    label: 'October 2026',
    targetValue: 250,
    actual: 200,
    actualOrigin: 'AUTOMATIC',
    achievementPct: 80,
    remaining: 50,
    status: 'IN_PROGRESS',
    thresholdPct: 60,
    owner: priya,
    department: dm,
    notes: null,
    editable: false,
    actualEditable: false,
    version: 0,
    createdAt: '2026-10-01T05:00:00Z',
    updatedAt: '2026-10-05T05:00:00Z',
    ...overrides,
  };
}

/** Brief section 44: October target 250, actual 200 — organic 80, email 45, LinkedIn 35, blog 20, paid 20. */
const OCTOBER: Partial<Record<LeadSource, number>> = { ORGANIC: 80, EMAIL: 45, LINKEDIN: 35, BLOG: 20, PAID_CAMPAIGN: 20 };
const SEPTEMBER: Partial<Record<LeadSource, number>> = { ORGANIC: 70, EMAIL: 50, LINKEDIN: 35, BLOG: 10, PAID_CAMPAIGN: 15 };
const SOURCES: LeadSource[] = ['ORGANIC', 'EMAIL', 'LINKEDIN', 'PAID_CAMPAIGN', 'BLOG', 'WEBSITE', 'REFERRAL', 'OTHER'];

const withTargets: LeadSummary = {
  period: context.currentPeriod,
  comparisonPeriod: { month: 9, year: 2026, label: 'September 2026' },
  total: 200,
  comparisonTotal: 180,
  convertedPct: 12.5,
  targetsVisible: true,
  totalTarget: target({}),
  bySource: SOURCES.map((source) => ({
    source,
    leads: OCTOBER[source] ?? 0,
    comparison: SEPTEMBER[source] ?? 0,
    target: source === 'EMAIL' ? target({ id: 2, type: emailLeads, targetValue: 60, actual: 45, achievementPct: 75, remaining: 15 }) : null,
  })),
  byStatus: [
    { status: 'NEW', leads: 90 },
    { status: 'CONTACTED', leads: 50 },
    { status: 'QUALIFIED', leads: 25 },
    { status: 'CONVERTED', leads: 25 },
    { status: 'LOST', leads: 10 },
  ],
  topLinks: [{ kind: 'EMAIL_CAMPAIGN', id: 3, name: 'SAP Testing Services Outreach', leads: 30 }],
};
const withoutTargets: LeadSummary = { ...withTargets, targetsVisible: false, totalTarget: null, bySource: withTargets.bySource.map((s) => ({ ...s, target: null })) };

const trend: LeadMonthCounts[] = [
  { period: withTargets.comparisonPeriod, total: 180, bySource: Object.fromEntries(SOURCES.map((s) => [s, SEPTEMBER[s] ?? 0])) as Record<LeadSource, number> },
  { period: context.currentPeriod, total: 200, bySource: Object.fromEntries(SOURCES.map((s) => [s, OCTOBER[s] ?? 0])) as Record<LeadSource, number> },
];

const noFields = { campaignName: null, eventName: null, webinarName: null, contentDownloaded: null, pagesVisited: null, formName: null, landingPage: null, postUrl: null, sourceDetails: null, referredBy: null, trafficSource: null };

function lead(overrides: Partial<Lead>): Lead {
  return {
    id: 1,
    code: 'LEAD-000101',
    leadType: 'PROSPECTIVE',
    recordType: 'INDIVIDUAL',
    name: 'Anita Rao',
    displayName: overrides.name ?? 'Anita Rao',
    designation: 'Head of QA',
    company: 'Acme Manufacturing',
    email: 'anita.rao@acme.example',
    phone: null,
    linkedinUrl: null,
    companyWebsite: null,
    companyLinkedinUrl: null,
    country: 'Australia',
    location: null,
    industry: null,
    companySize: null,
    companyLocation: null,
    sourceType: 'EMAIL_CAMPAIGN',
    source: 'EMAIL',
    sourceFields: { ...noFields, campaignName: 'October outreach' },
    emailEngagement: null,
    counted: true,
    link: { kind: 'EMAIL_CAMPAIGN', id: 3, name: 'SAP Testing Services Outreach', date: '2026-10-02' },
    department: dm,
    leadDate: '2026-10-06',
    receivedTime: '14:30:00',
    status: 'NEW',
    followUpStatus: 'PENDING',
    lastContactedAt: null,
    owner: priya,
    notes: null,
    salesUpdate: null,
    provider: 'MANUAL',
    externalId: null,
    createdBy: priya,
    version: 4,
    createdAt: '2026-10-06T05:00:00Z',
    updatedAt: '2026-10-06T05:00:00Z',
    ...overrides,
  };
}

const oldLead = lead({
  id: 2,
  code: 'LEAD-000042',
  name: 'Vikram Shah',
  sourceType: 'GOOGLE_ORGANIC_SEARCH',
  source: 'ORGANIC',
  sourceFields: { ...noFields, landingPage: '/sap-testing' },
  link: null,
  leadDate: '2026-07-14',
  receivedTime: null,
  status: 'QUALIFIED',
  version: 1,
});

const paidOptions: LinkOption[] = [
  { kind: 'PAID_CAMPAIGN', id: 8, name: 'SAP S/4HANA Testing Campaign', date: '2026-08-01', detail: 'LINKEDIN' },
  { kind: 'PAID_CAMPAIGN', id: 9, name: 'QA services search ads', date: '2026-09-01', detail: 'GOOGLE_ADS' },
];
const emailOptions: LinkOption[] = [{ kind: 'EMAIL_CAMPAIGN', id: 3, name: 'SAP Testing Services Outreach', date: '2026-10-02', detail: 'NEWSLETTER' }];

const page = <T,>(content: T[]) => ({ content, page: 0, size: 25, totalElements: content.length, totalPages: 1 });
const body = (config: InternalAxiosRequestConfig) => JSON.parse(String(config.data)) as Record<string, unknown>;

type Handler = (config: InternalAxiosRequestConfig) => unknown;
const repeatVisitors: PageResponse<RepeatVisitor> = {
  content: [
    {
      recordType: 'INDIVIDUAL',
      displayName: 'Anita Rao',
      designation: 'Head of QA',
      company: 'Acme Manufacturing',
      email: 'anita.rao@acme.example',
      phone: '555 0100',
      country: 'Australia',
      visitCount: 3,
      firstDate: '2026-08-17',
      lastDate: '2026-10-05',
      ways: [
        { sourceType: 'TRACKING_TOOL', engagement: null, visits: 2 },
        { sourceType: 'EMAIL_CAMPAIGN', engagement: 'CLICKED', visits: 1 },
      ],
      visits: [
        { leadId: 9, code: 'LEAD-000009', date: '2026-10-05', time: '10:14:00', sourceType: 'TRACKING_TOOL', engagement: null, campaignName: null, pagesVisited: 'https://site.example/pricing' },
        { leadId: 7, code: 'LEAD-000007', date: '2026-09-17', time: null, sourceType: 'EMAIL_CAMPAIGN', engagement: 'CLICKED', campaignName: 'September outreach', pagesVisited: null },
        { leadId: 4, code: 'LEAD-000004', date: '2026-08-17', time: null, sourceType: 'TRACKING_TOOL', engagement: null, campaignName: null, pagesVisited: null },
      ],
    },
  ],
  page: 0,
  size: 10,
  totalElements: 1,
  totalPages: 1,
};

function routes(extra: Record<string, Handler> = {}): Record<string, Handler> {
  return {
    'GET /marketing/context': () => context,
    'GET /marketing/imports': () => [],
    'GET /departments': () => [{ ...dm, description: null, status: 'ACTIVE', manager: null, memberCount: 4, secondaryMemberCount: 0 }],
    'GET /marketing/leads/summary': () => withTargets,
    'GET /marketing/leads/trend': () => ({ months: trend }),
    'GET /marketing/leads': () => page([lead({}), oldLead]),
    'GET /marketing/leads/repeat-visitors': () => ({ ...repeatVisitors, content: [], totalElements: 0, totalPages: 0 }),
    'GET /marketing/leads/1': () => lead({}),
    'GET /marketing/leads/2': () => oldLead,
    'GET /marketing/leads/link-options': (config) => ((config.params as { kind: string }).kind === 'EMAIL_CAMPAIGN' ? emailOptions : paidOptions),
    ...extra,
  };
}

describe('LeadsPage', () => {
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
    vi.restoreAllMocks();
  });

  it('lists repeat visitors with how often and which ways they came, and opens each visit', async () => {
    const user = userEvent.setup();
    mockApi(routes({ 'GET /marketing/leads/repeat-visitors': () => repeatVisitors, 'GET /marketing/leads/7': () => lead({ id: 7, code: 'LEAD-000007' }) }));
    renderPage(<LeadsPage />, viewer);

    const table = await screen.findByRole('table', { name: 'Repeat visitors' });
    expect(screen.getByText(/^1 came more than once/)).toBeInTheDocument();
    const row = within(table).getByText('Anita Rao').closest('tr')!;
    expect(row).toHaveTextContent('anita.rao@acme.example');
    expect(within(row).getByRole('cell', { name: '3' })).toBeInTheDocument();
    expect(row).toHaveTextContent(/× 2/);
    expect(row).toHaveTextContent('Email campaign (Opened and clicked) × 1');

    await user.click(within(row).getByRole('button', { name: 'Show the visits of Anita Rao' }));
    const visits = within(screen.getByRole('list', { name: 'Visits of Anita Rao' })).getAllByRole('listitem');
    expect(visits).toHaveLength(3);
    expect(visits[1]).toHaveTextContent('September outreach');
    await user.click(within(visits[1]!).getByRole('button', { name: 'Open LEAD-000007' }));
    expect(await screen.findByRole('dialog')).toHaveTextContent('LEAD-000007');
  });

  it('deletes the ticked leads together, with an Undo', async () => {
    const user = userEvent.setup();
    const success = vi.spyOn(toast, 'success');
    const deletes: InternalAxiosRequestConfig[] = [];
    mockApi(routes({ 'POST /marketing/leads/bulk-delete': (config) => (deletes.push(config), { deletedIds: [1], skipped: [] } satisfies BulkDeleteResult) }));
    renderPage(<LeadsPage />, editor);

    expect(await screen.findByRole('checkbox', { name: 'Select Vikram Shah' })).toBeEnabled();
    await user.click(screen.getByRole('checkbox', { name: 'Select Anita Rao' }));
    const bar = screen.getByRole('region', { name: 'Selected leads' });
    expect(within(bar).getByText('1 lead selected')).toBeInTheDocument();
    await user.click(within(bar).getByRole('button', { name: 'Delete 1 lead' }));

    const confirm = await screen.findByRole('dialog', { name: 'Delete 1 lead?' });
    await user.click(within(confirm).getByRole('button', { name: 'Delete 1 lead' }));
    await vi.waitFor(() => expect(deletes).toHaveLength(1));
    expect(body(deletes[0]!)).toEqual({ ids: [1] });
    await vi.waitFor(() => expect(success).toHaveBeenCalledWith('1 lead deleted', expect.objectContaining({ action: expect.objectContaining({ label: 'Undo' }) })));
    expect(screen.queryByRole('region', { name: 'Selected leads' })).not.toBeInTheDocument();
  });

  it('selects every lead matching the filters and reports the ones left', async () => {
    const user = userEvent.setup();
    const warning = vi.spyOn(toast, 'warning');
    const idRequests: InternalAxiosRequestConfig[] = [];
    mockApi(
      routes({
        'GET /marketing/leads': () => ({ ...page([lead({}), oldLead]), totalElements: 40, totalPages: 2 }),
        'GET /marketing/leads/ids': (config) => (idRequests.push(config), { ids: Array.from({ length: 40 }, (_, i) => i + 1), total: 40, truncated: false }),
        'POST /marketing/leads/bulk-delete': () =>
          ({ deletedIds: Array.from({ length: 39 }, (_, i) => i + 1), skipped: [{ id: 40, code: 'LEAD-000040', displayName: 'Hand Entry', reason: 'Not found; it may already be deleted' }] }) satisfies BulkDeleteResult,
      }),
    );
    renderPage(<LeadsPage />, editor);

    await user.click(await screen.findByRole('checkbox', { name: 'Select every lead on this page' }));
    const bar = screen.getByRole('region', { name: 'Selected leads' });
    await user.click(within(bar).getByRole('button', { name: 'Select all 40 leads matching' }));
    expect(await within(bar).findByText('40 leads selected')).toBeInTheDocument();
    expect(idRequests[0]!.params).toMatchObject({ leadType: ['PROSPECTIVE'], month: 10, year: 2026 });

    await user.click(within(bar).getByRole('button', { name: 'Delete 40 leads' }));
    await user.click(within(await screen.findByRole('dialog', { name: 'Delete 40 leads?' })).getByRole('button', { name: 'Delete 40 leads' }));
    await vi.waitFor(() => expect(warning).toHaveBeenCalledWith('1 lead not deleted', expect.objectContaining({ description: expect.stringContaining('LEAD-000040') })));
  });

  it('offers no ticking to people who may not edit leads', async () => {
    mockApi(routes());
    renderPage(<LeadsPage />, viewer);
    expect(await screen.findByRole('button', { name: 'Vikram Shah' })).toBeInTheDocument();
    expect(screen.queryByRole('checkbox', { name: /^Select/ })).not.toBeInTheDocument();
  });

  it('shows the month against the Website Leads target and each source against its own', async () => {
    mockApi(routes());
    renderPage(<LeadsPage />, editor);

    const cards = await screen.findByRole('region', { name: 'Leads for October 2026' });
    const generated = within(cards).getByText('Leads generated').closest('div')!;
    expect(generated).toHaveTextContent('200');
    expect(generated).toHaveTextContent('Up 11.1% vs September');
    const website = within(cards).getByText('Website Leads target').closest('div')!.parentElement!;
    expect(website).toHaveTextContent('200of 250');
    expect(website).toHaveTextContent('80% achieved');
    expect(website).toHaveTextContent('50 remaining');
    expect(within(website).getByText('In progress')).toBeInTheDocument();
    expect(within(cards).getByText('Conversion share').closest('div')).toHaveTextContent('12.5%');

    const bySource = screen.getByRole('table', { name: 'Leads by source, October 2026' });
    const organic = within(bySource).getByRole('button', { name: 'Organic' }).closest('tr')!;
    expect(organic).toHaveTextContent('80');
    expect(within(organic).getByText('10')).toHaveClass('text-status-success');
    expect(within(organic).getByText('No target')).toBeInTheDocument();
    const email = within(bySource).getByRole('button', { name: 'Email' }).closest('tr')!;
    expect(within(email).getByText('5')).toHaveClass('text-status-danger');
    expect(email).toHaveTextContent('45 of 60 · 75%');
    expect(within(email).getByRole('progressbar', { name: 'Email target achievement' })).toHaveAttribute('aria-valuenow', '75');
    expect(within(screen.getByRole('list', { name: 'Top campaigns and content' })).getByText('30 leads')).toBeInTheDocument();
    expect(screen.getByRole('figure', { name: 'Leads by month and source' })).toBeInTheDocument();
  });

  it('hides targets and editing from a viewer without those permissions', async () => {
    mockApi(routes({ 'GET /marketing/leads/summary': () => withoutTargets }));
    renderPage(<LeadsPage />, viewer);

    const cards = await screen.findByRole('region', { name: 'Leads for October 2026' });
    expect(within(cards).queryByText('Website Leads target')).not.toBeInTheDocument();
    expect(within(screen.getByRole('table', { name: 'Leads by source, October 2026' })).queryByText('Target')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New lead' })).not.toBeInTheDocument();
  });

  it('lists the month’s leads and narrows them to a source picked in the summary', async () => {
    const user = userEvent.setup();
    const requests: InternalAxiosRequestConfig[] = [];
    mockApi(routes({ 'GET /marketing/leads': (config) => (requests.push(config), page([lead({}), oldLead])) }));
    renderPage(<LeadsPage />, viewer);

    const anita = (await screen.findByRole('button', { name: 'Anita Rao' })).closest('tr')!;
    expect(anita).toHaveTextContent('LEAD-000101');
    expect(anita).toHaveTextContent('SAP Testing Services Outreach');
    expect(within(anita).getByText('New')).toBeInTheDocument();
    expect(within(anita).getByText('Pending')).toBeInTheDocument();
    expect(anita).toHaveTextContent('Email campaign');
    expect(requests.at(-1)?.params).toMatchObject({ month: 10, year: 2026, sort: 'date,desc' });

    await user.click(within(screen.getByRole('table', { name: 'Leads by source, October 2026' })).getByRole('button', { name: 'LinkedIn' }));
    expect(screen.getByLabelText('Lead source')).toHaveValue('LINKEDIN');
    expect(requests.at(-1)?.params).toMatchObject({ source: ['LINKEDIN'] });

    await user.selectOptions(screen.getByLabelText('Follow-up status'), 'OVERDUE');
    expect(requests.at(-1)?.params).toMatchObject({ followUp: ['OVERDUE'] });

    fireEvent.change(screen.getByLabelText('Received from'), { target: { value: '2024-02-01' } });
    fireEvent.change(screen.getByLabelText('Received to'), { target: { value: '2025-11-30' } });
    await vi.waitFor(() => expect(requests.at(-1)?.params).toMatchObject({ from: '2024-02-01', to: '2025-11-30' }));
    expect(requests.at(-1)?.params).not.toHaveProperty('month');

    await user.click(screen.getByLabelText('All months'));
    expect(requests.at(-1)?.params).not.toHaveProperty('month');
  });

  it('shows all months of the year at once, with the overall totals, and opens a month from there', async () => {
    const user = userEvent.setup();
    const lists: InternalAxiosRequestConfig[] = [];
    const annualCalls: InternalAxiosRequestConfig[] = [];
    const none = Object.fromEntries(SOURCES.map((s) => [s, 0])) as Record<LeadSource, number>;
    const names = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
    const annual: AnnualLeads = {
      year: 2026,
      total: 380,
      previousYearTotal: 120,
      allTimeTotal: 512,
      convertedPct: 6.58,
      bySource: { ...none, ORGANIC: 150, EMAIL: 95, LINKEDIN: 70, BLOG: 30, PAID_CAMPAIGN: 35 },
      byStatus: withTargets.byStatus,
      topLinks: withTargets.topLinks,
      months: names.map((name, i) => trend.find((m) => m.period.month === i + 1) ?? { period: { month: i + 1, year: 2026, label: `${name} 2026` }, total: 0, bySource: none }),
    };
    mockApi(
      routes({
        'GET /marketing/leads/annual': (config) => (annualCalls.push(config), annual),
        'GET /marketing/leads': (config) => (lists.push(config), page([lead({})])),
      }),
    );
    renderPage(<LeadsPage />, viewer);

    await user.selectOptions(await screen.findByLabelText('Month'), 'All months (annual overview)');
    const cards = await screen.findByRole('region', { name: 'Leads in 2026' });
    expect(within(cards).getByText('Total leads in 2026').closest('div')).toHaveTextContent('380');
    expect(within(cards).getByText('All years').closest('div')).toHaveTextContent('512');
    expect(annualCalls.at(-1)?.params).toEqual({ year: 2026 });

    const table = screen.getByRole('table', { name: 'Leads by month' });
    const rows = within(table).getAllByRole('row');
    expect(rows).toHaveLength(14); // header, twelve months, total
    expect(rows[1]).toHaveTextContent('January 2026');
    expect(rows[13]).toHaveTextContent('Total 2026');
    expect(rows[13]).toHaveTextContent('380');
    expect(lists.at(-1)?.params).toMatchObject({ from: '2026-01-01', to: '2026-12-31' });
    expect(lists.at(-1)?.params).not.toHaveProperty('month');

    await user.click(within(table).getByRole('button', { name: 'September 2026' }));
    expect(screen.getByLabelText('Month')).toHaveValue('9');
    await vi.waitFor(() => expect(lists.at(-1)?.params).toMatchObject({ month: 9, year: 2026 }));
  });

  it('shows prospective leads first and switches lead type with the tabs', async () => {
    const user = userEvent.setup();
    const requests: InternalAxiosRequestConfig[] = [];
    const job = lead({ id: 3, code: 'LEAD-000150', name: 'Ravi Kumar', leadType: 'JOB_ENQUIRY', counted: false, emailEngagement: 'CLICKED' });
    mockApi(routes({ 'GET /marketing/leads': (config) => (requests.push(config), page([job])) }));
    renderPage(<LeadsPage />, viewer);

    await screen.findByRole('button', { name: 'Ravi Kumar' });
    expect(screen.getByRole('tab', { name: 'Prospective' })).toHaveAttribute('aria-selected', 'true');
    expect(requests.at(-1)?.params).toMatchObject({ leadType: ['PROSPECTIVE'] });

    await user.click(screen.getByRole('tab', { name: 'Job enquiry' }));
    expect(requests.at(-1)?.params).toMatchObject({ leadType: ['JOB_ENQUIRY'] });
    expect(screen.getByText('Only prospective leads count towards targets, the summary and the trend.')).toBeInTheDocument();
    const row = screen.getByRole('button', { name: 'Ravi Kumar' }).closest('tr')!;
    expect(row).toHaveTextContent('Job enquiry');
    expect(row).toHaveTextContent('Opened and clicked');

    await user.click(screen.getByRole('tab', { name: 'All types' }));
    expect(requests.at(-1)?.params).not.toHaveProperty('leadType');
    await user.selectOptions(screen.getByLabelText('Record type'), 'COMPANY');
    await user.selectOptions(screen.getByLabelText('Email engagement'), 'OPENED');
    expect(requests.at(-1)?.params).toMatchObject({ recordType: ['COMPANY'], engagement: ['OPENED'] });
  });

  it('downloads a report of the lead types and dates chosen', async () => {
    const user = userEvent.setup();
    const exports: InternalAxiosRequestConfig[] = [];
    mockApi(
      routes({
        'GET /marketing/leads/export?leadType=PROMOTIONAL_ENQUIRY&leadType=JOB_ENQUIRY&from=2026-09-01&to=2026-09-30': (config) => (exports.push(config), new Blob(['csv'])),
      }),
    );
    URL.createObjectURL = vi.fn(() => 'blob:leads');
    URL.revokeObjectURL = vi.fn();
    const names: string[] = [];
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      names.push(this.download);
    });
    renderPage(<LeadsPage />, viewer);

    await screen.findByRole('button', { name: 'Anita Rao' });
    await user.click(screen.getByRole('tab', { name: 'Job enquiry' }));
    await user.click(screen.getByRole('button', { name: 'Download report' }));
    const dialog = await screen.findByRole('dialog', { name: 'Download leads' });
    // The list's tab is ticked to start with.
    expect(within(dialog).getByLabelText('Job enquiry')).toBeChecked();
    expect(within(dialog).getByLabelText('Prospective lead')).not.toBeChecked();
    await user.click(within(dialog).getByLabelText('Promotional enquiry'));
    await user.click(within(dialog).getByLabelText('Date range'));
    await user.type(within(dialog).getByLabelText('From'), '2026-09-30');
    await user.type(within(dialog).getByLabelText('To'), '2026-09-01');
    await user.click(within(dialog).getByRole('button', { name: 'Download CSV' }));
    expect(await within(dialog).findByText('The end date must be on or after the start date')).toBeInTheDocument();
    expect(exports).toHaveLength(0);

    await user.clear(within(dialog).getByLabelText('From'));
    await user.type(within(dialog).getByLabelText('From'), '2026-09-01');
    await user.clear(within(dialog).getByLabelText('To'));
    await user.type(within(dialog).getByLabelText('To'), '2026-09-30');
    await user.click(within(dialog).getByRole('button', { name: 'Download CSV' }));
    await vi.waitFor(() => expect(exports).toHaveLength(1));
    expect(names).toEqual(['leads-from-2026-09-01-to-2026-09-30.csv']);
    click.mockRestore();
  });

  it('offers the email report, RB2B and lead file uploads to editors', async () => {
    const user = userEvent.setup();
    const definition = (type: string, label: string) => ({ type, label, description: '', columns: [{ name: 'company_name', required: false, description: '', example: null }], maxRows: 5000, options: [] });
    mockApi(
      routes({
        'GET /marketing/imports': () => [definition('marketing-leads', 'Leads'), definition('keywords', 'Keywords'), definition('rb2b-leads', 'RB2B visitors'), definition('email-campaign-leads', 'Email campaign report')],
      }),
    );
    renderPage(<LeadsPage />, editor);

    await user.click(await screen.findByRole('button', { name: 'Bulk upload' }));
    const items = await screen.findAllByRole('menuitem');
    expect(items.map((i) => i.querySelector('.font-medium')?.textContent)).toEqual(['Email campaign report', 'RB2B visitors', 'Leads']);
    await user.click(items[1]!);
    expect(await screen.findByRole('dialog', { name: /rb2b visitors/i })).toBeInTheDocument();
  });

  it('changes a lead’s status on its own, with the version', async () => {
    const user = userEvent.setup();
    const puts: InternalAxiosRequestConfig[] = [];
    mockApi(routes({ 'PUT /marketing/leads/1/status': (config) => (puts.push(config), lead({ status: 'CONTACTED', version: 5 })) }));
    renderPage(<LeadsPage />, editor);

    await user.click(await screen.findByRole('button', { name: 'Anita Rao' }));
    const sheet = await screen.findByRole('dialog', { name: /Anita Rao/ });
    expect(within(sheet).getByText('SAP Testing Services Outreach')).toBeInTheDocument();
    const group = within(sheet).getByRole('group', { name: 'Change status' });
    expect(within(group).getByRole('button', { name: 'New' })).toHaveAttribute('aria-pressed', 'true');
    await user.click(within(group).getByRole('button', { name: 'Contacted' }));
    expect(body(puts[0]!)).toEqual({ version: 4, status: 'CONTACTED' });
    expect(await within(group).findByRole('button', { name: 'Contacted' })).toHaveAttribute('aria-pressed', 'true');
  });

  it('is read-only in the drawer for viewers', async () => {
    const user = userEvent.setup();
    mockApi(routes());
    renderPage(<LeadsPage />, viewer);

    await user.click(await screen.findByRole('button', { name: 'Anita Rao' }));
    const sheet = await screen.findByRole('dialog', { name: /Anita Rao/ });
    expect(within(sheet).queryByRole('group', { name: 'Change status' })).not.toBeInTheDocument();
    expect(within(sheet).queryByRole('button', { name: 'Edit lead' })).not.toBeInTheDocument();
  });

  it('creates a lead with the campaign its source takes, checking dates first', async () => {
    const user = userEvent.setup();
    const posts: InternalAxiosRequestConfig[] = [];
    mockApi(routes({ 'POST /marketing/leads': (config) => (posts.push(config), lead({ id: 1 })) }));
    renderPage(<LeadsPage />, editor);

    await user.click(await screen.findByRole('button', { name: 'New lead' }));
    const dialog = await screen.findByRole('dialog', { name: 'New lead' });
    // A website form submission asks for its form name and the pages visited.
    expect(within(dialog).getByLabelText('Form name')).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Pages visited')).toBeInTheDocument();
    await user.clear(within(dialog).getByLabelText(/Date received/));
    await user.type(within(dialog).getByLabelText(/Date received/), '2026-10-12');
    await user.type(within(dialog).getByLabelText('Email address'), 'not-an-email');
    await user.click(within(dialog).getByRole('button', { name: 'Save lead' }));
    expect(await within(dialog).findByText('Full name is required')).toBeInTheDocument();
    expect(within(dialog).getByText('A lead cannot be dated in the future')).toBeInTheDocument();
    expect(within(dialog).getByText('Enter a valid email address')).toBeInTheDocument();

    // A LinkedIn campaign lead is offered LinkedIn campaigns only.
    await user.selectOptions(within(dialog).getByLabelText(/Lead source/), 'LINKEDIN_CAMPAIGN');
    expect(within(dialog).queryByLabelText('Form name')).not.toBeInTheDocument();
    const picker = await within(dialog).findByLabelText('Linked paid campaign');
    await within(picker).findByRole('option', { name: /SAP S\/4HANA Testing Campaign/ });
    expect(within(picker).queryByRole('option', { name: /QA services search ads/ })).not.toBeInTheDocument();

    await user.selectOptions(within(dialog).getByLabelText(/Lead source/), 'EMAIL_CAMPAIGN');
    await user.type(within(dialog).getByLabelText('Campaign name'), 'October outreach');
    const emailPicker = await within(dialog).findByLabelText('Linked email campaign');
    await user.selectOptions(emailPicker, await within(emailPicker).findByRole('option', { name: /SAP Testing Services Outreach/ }));
    await user.type(within(dialog).getByLabelText(/Full name/), 'Anita Rao');
    await user.type(within(dialog).getByLabelText('Designation'), 'Head of QA');
    await user.clear(within(dialog).getByLabelText('Email address'));
    await user.type(within(dialog).getByLabelText('Email address'), 'anita.rao@acme.example');
    await user.type(within(dialog).getByLabelText('Country'), 'Australia');
    await user.clear(within(dialog).getByLabelText(/Date received/));
    await user.type(within(dialog).getByLabelText(/Date received/), '2026-10-01');
    await user.click(within(dialog).getByRole('button', { name: 'Save lead' }));
    // The campaign went out on 2 October.
    expect(await within(dialog).findByText(/The lead cannot be dated before SAP Testing Services Outreach/)).toBeInTheDocument();
    expect(posts).toHaveLength(0);

    await user.clear(within(dialog).getByLabelText(/Date received/));
    await user.type(within(dialog).getByLabelText(/Date received/), '2026-10-06');
    await user.type(within(dialog).getByLabelText('Time received'), '14:30');
    await user.selectOptions(within(dialog).getByLabelText(/Follow-up status/), 'SCHEDULED');
    await user.type(within(dialog).getByLabelText(/S-Team update/), 'Demo booked');
    await user.click(within(dialog).getByRole('button', { name: 'Save lead' }));
    expect(body(posts[0]!)).toEqual({
      leadType: 'PROSPECTIVE',
      recordType: 'INDIVIDUAL',
      name: 'Anita Rao',
      designation: 'Head of QA',
      company: null,
      email: 'anita.rao@acme.example',
      phone: null,
      linkedinUrl: null,
      companyWebsite: null,
      companyLinkedinUrl: null,
      country: 'Australia',
      location: null,
      industry: null,
      companySize: null,
      companyLocation: null,
      sourceType: 'EMAIL_CAMPAIGN',
      sourceFields: { ...noFields, campaignName: 'October outreach' },
      emailEngagement: null,
      emailCampaignId: 3,
      paidCampaignId: null,
      contentItemId: null,
      departmentId: 7,
      leadDate: '2026-10-06',
      receivedTime: '14:30',
      status: 'NEW',
      followUpStatus: 'SCHEDULED',
      lastContactedAt: null,
      ownerId: 5,
      notes: null,
      salesUpdate: 'Demo booked',
    });
    // The new lead opens.
    expect(await screen.findByRole('group', { name: 'Change status' })).toBeInTheDocument();
  }, 20_000);

  it('creates a company-only lead with the company fields only', async () => {
    const user = userEvent.setup();
    const posts: InternalAxiosRequestConfig[] = [];
    mockApi(routes({ 'POST /marketing/leads': (config) => (posts.push(config), lead({ id: 1 })) }));
    renderPage(<LeadsPage />, editor);

    await user.click(await screen.findByRole('button', { name: 'New lead' }));
    const dialog = await screen.findByRole('dialog', { name: 'New lead' });
    await user.type(within(dialog).getByLabelText(/Full name/), 'Typed before switching');
    await user.click(within(dialog).getByRole('radio', { name: /Company only/ }));
    expect(within(dialog).queryByLabelText(/Full name/)).not.toBeInTheDocument();
    expect(within(dialog).queryByLabelText('Email address')).not.toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Save lead' }));
    expect(await within(dialog).findByText('Company name is required')).toBeInTheDocument();

    await user.click(within(dialog).getByRole('radio', { name: /Promotional enquiry/ }));
    await user.type(within(dialog).getByLabelText(/Company name/), 'Globex Pty Ltd');
    await user.type(within(dialog).getByLabelText('Company website'), 'https://globex.example');
    await user.type(within(dialog).getByLabelText('Industry'), 'Software');
    await user.type(within(dialog).getByLabelText('Employees count'), '51-200');
    await user.selectOptions(within(dialog).getByLabelText(/Lead source/), 'REFERRAL');
    await user.type(within(dialog).getByLabelText('Referred by'), 'Rakesh');
    await user.click(within(dialog).getByRole('button', { name: 'Save lead' }));
    expect(body(posts[0]!)).toMatchObject({
      leadType: 'PROMOTIONAL_ENQUIRY',
      recordType: 'COMPANY',
      industry: 'Software',
      companySize: '51-200',
      emailEngagement: null,
      name: null,
      email: null,
      company: 'Globex Pty Ltd',
      companyWebsite: 'https://globex.example',
      sourceType: 'REFERRAL',
      sourceFields: { ...noFields, referredBy: 'Rakesh' },
    });
  }, 15_000);

  it('changes the date of a lead to any earlier month, and offers to delete it', async () => {
    const user = userEvent.setup();
    const puts: InternalAxiosRequestConfig[] = [];
    mockApi(routes({ 'PUT /marketing/leads/2': (config) => (puts.push(config), oldLead) }));
    renderPage(<LeadsPage />, editor);

    await user.click(await screen.findByRole('button', { name: 'Vikram Shah' }));
    const sheet = await screen.findByRole('dialog', { name: /Vikram Shah/ });
    await user.click(within(sheet).getByRole('button', { name: 'Edit lead' }));
    const dialog = await screen.findByRole('dialog', { name: 'Edit LEAD-000042' });
    expect(within(dialog).getByLabelText(/Lead source/)).toBeEnabled();
    fireEvent.change(within(dialog).getByLabelText(/Date received/), { target: { value: '2023-01-09' } });
    expect(within(dialog).getByRole('button', { name: 'Delete lead' })).toBeInTheDocument();

    await user.type(within(dialog).getByLabelText('Contact number'), '+91 98450 00000');
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }));
    expect(body(puts[0]!)).toMatchObject({
      version: 1,
      sourceType: 'GOOGLE_ORGANIC_SEARCH',
      sourceFields: { landingPage: '/sap-testing' },
      leadDate: '2023-01-09',
      receivedTime: null,
      phone: '+91 98450 00000',
      status: 'QUALIFIED',
      followUpStatus: 'PENDING',
    });
  });
});
