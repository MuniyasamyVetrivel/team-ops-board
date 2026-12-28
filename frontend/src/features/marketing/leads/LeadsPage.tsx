import { ChevronDown, Download, FileUp, Plus, UserPlus } from 'lucide-react';
import { useState } from 'react';

import { EmptyState } from '@/components/common/EmptyState';
import { ErrorState } from '@/components/common/ErrorState';
import { PageHeader } from '@/components/common/PageHeader';
import { Pagination } from '@/components/common/Pagination';
import { SearchInput } from '@/components/common/SearchInput';
import { UserCell } from '@/components/common/UserAvatar';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Checkbox } from '@/components/ui/checkbox';
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { Skeleton } from '@/components/ui/skeleton';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { hasPermission } from '@/features/auth/permissions';
import { useAuth } from '@/features/auth/use-auth';
import { parseLocalDate } from '@/features/tasks/task-meta';
import { useDebouncedValue } from '@/lib/use-debounced-value';
import { cn } from '@/lib/utils';
import { useIdParam } from '@/lib/use-id-param';

import { useImportDefinitions, useMarketingContext, type ImportDefinition } from '../api';
import { CsvImportDialog } from '../components/CsvImportDialog';
import { MarketingFilterBar } from '../components/MarketingFilterBar';
import type { MarketingFilters } from '../filter-memory';
import { periodLabel } from '../marketing-format';
import { LEAD_SOURCES, type LeadSource } from '../targets/api';
import { LEAD_SOURCE_LABELS } from '../targets/target-meta';
import { useMarketingFilters } from '../use-marketing-filters';
import {
  EMAIL_ENGAGEMENTS,
  LEAD_FOLLOW_UP_STATUSES,
  LEAD_STATUSES,
  LEAD_TYPES,
  LEAD_UPLOAD_TYPES,
  useLeads,
  type EmailEngagement,
  type LeadFollowUpStatus,
  type LeadQuery,
  type LeadRecordType,
  type LeadStatus,
  type LeadType,
} from './api';
import { LeadAnnualOverview } from './LeadAnnualOverview';
import { LeadBulkBar } from './LeadBulkDelete';
import { LeadDownloadDialog } from './LeadDownloadDialog';
import { LeadFormDialog } from './LeadFormDialog';
import { LeadSheet } from './LeadSheet';
import { FollowUpBadge, LeadStatusBadge, LeadTypeBadge } from './LeadBadges';
import { EMAIL_ENGAGEMENT_LABELS, LEAD_FOLLOW_UP_LABELS, LEAD_RECORD_TYPE_LABELS, LEAD_STATUS_LABELS, LEAD_TYPE_SHORT_LABELS } from './lead-meta';
import { sourceLabel } from './lead-sources';
import { LeadSummary } from './LeadSummary';
import { LeadTrendPanel } from './LeadTrendPanel';
import { RepeatVisitorsPanel } from './RepeatVisitorsPanel';

const SORTS = [
  { value: 'date,desc', label: 'Newest first' },
  { value: 'date,asc', label: 'Oldest first' },
  { value: 'name,asc', label: 'Name' },
  { value: 'company,asc', label: 'Company' },
  { value: 'lastContacted,desc', label: 'Last contacted' },
  { value: 'followUp,asc', label: 'Follow-up status' },
  { value: 'updated,desc', label: 'Recently updated' },
];

/** The list's lead type tab: one type, or every lead. */
type TypeTab = 'ALL' | LeadType;

const dayFormat = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric' });

/**
 * Leads (brief sections 43–44): the month against its targets by source, the repeat visitors, the trend, and the lead table. "All months"
 * shows the whole year instead.
 */
export default function LeadsPage() {
  const { user } = useAuth();
  const { filters, setFilters, annual } = useMarketingFilters();
  const [adding, setAdding] = useState(false);
  const [importing, setImporting] = useState<ImportDefinition | null>(null);
  const [openId, setOpenId] = useIdParam('lead');
  // Shared with the summary: choosing a source there narrows the table.
  const [source, setSource] = useState('');
  const canEdit = hasPermission(user, 'LEAD_EDIT');
  // Offered by the server only to users who may run them (LEAD_EDIT): email report, RB2B, then the lead CSV.
  const definitions = useImportDefinitions().data ?? [];
  const uploads = LEAD_UPLOAD_TYPES.map((type) => definitions.find((d) => d.type === type)).filter((d): d is ImportDefinition => d !== undefined);

  function pickSource(picked: LeadSource) {
    setSource(picked);
    document.getElementById('lead-table')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title="Leads"
        description={filters ? `Marketing leads by source and status · ${annual ? `all months of ${filters.year}` : periodLabel(filters.month, filters.year)}` : 'Marketing leads by source and status'}
        actions={
          canEdit && (
            <div className="flex flex-wrap gap-2">
              {uploads.length > 0 && (
                <DropdownMenu>
                  <DropdownMenuTrigger asChild>
                    <Button variant="outline">
                      <FileUp aria-hidden />
                      Bulk upload
                      <ChevronDown aria-hidden />
                    </Button>
                  </DropdownMenuTrigger>
                  <DropdownMenuContent align="end" className="w-80">
                    {uploads.map((d) => (
                      <DropdownMenuItem key={d.type} className="flex-col items-start gap-0.5" onSelect={() => setImporting(d)}>
                        <span className="font-medium">{d.label}</span>
                        <span className="text-xs text-muted-foreground">{UPLOAD_HINTS[d.type] ?? 'CSV or Excel file'}</span>
                      </DropdownMenuItem>
                    ))}
                  </DropdownMenuContent>
                </DropdownMenu>
              )}
              <Button onClick={() => setAdding(true)}>
                <Plus aria-hidden />
                New lead
              </Button>
            </div>
          )
        }
      />
      <MarketingFilterBar offerAnnual />
      {filters ? (
        <>
          {annual ? (
            <>
              <LeadAnnualOverview filters={filters} onPickMonth={(month) => setFilters({ ...filters, month }, false)} />
              <RepeatVisitorsPanel ownerId={filters.ownerId ?? undefined} onOpen={setOpenId} />
            </>
          ) : (
            <>
              <LeadSummary filters={filters} onPickSource={pickSource} />
              <RepeatVisitorsPanel ownerId={filters.ownerId ?? undefined} onOpen={setOpenId} />
              <LeadTrendPanel filters={filters} />
            </>
          )}
          <LeadList key={annual ? 'year' : 'month'} filters={filters} annual={annual} canEdit={canEdit} source={source} onSourceChange={setSource} onOpen={setOpenId} />
          <LeadSheet leadId={openId} onOpenChange={(open) => !open && setOpenId(null)} canEdit={canEdit} />
        </>
      ) : (
        <Skeleton className="h-96 rounded-xl" role="status" aria-label="Loading leads" />
      )}
      <LeadFormDialog open={adding} onOpenChange={setAdding} onCreated={setOpenId} />
      {importing && <CsvImportDialog definition={importing} open onOpenChange={(open) => !open && setImporting(null)} />}
    </div>
  );
}

const UPLOAD_HINTS: Record<string, string> = {
  'email-campaign-leads': 'Contacts who opened or clicked a campaign email (Excel or CSV)',
  'rb2b-leads': 'Company and personal website visitors from RB2B (Excel or CSV)',
  'marketing-leads': 'Any leads, in the lead template (Excel or CSV)',
};

interface LeadListProps {
  filters: MarketingFilters;
  /** The whole year instead of the month. */
  annual: boolean;
  canEdit: boolean;
  source: string;
  onSourceChange: (source: string) => void;
  onOpen: (id: number) => void;
}

function LeadList({ filters, annual, canEdit, source, onSourceChange, onOpen }: LeadListProps) {
  const context = useMarketingContext();
  const [typeTab, setTypeTab] = useState<TypeTab>('PROSPECTIVE');
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('');
  const [recordType, setRecordType] = useState('');
  const [engagement, setEngagement] = useState('');
  const [followUp, setFollowUp] = useState('');
  // Every lead, whatever its date ("All months", or "All years" in the annual overview).
  const [allDates, setAllDates] = useState(false);
  // Any date range by date received; it takes the place of the month (or year) above.
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [sort, setSort] = useState(SORTS[0]!.value);
  const [page, setPage] = useState(0);
  const [downloading, setDownloading] = useState(false);
  // Ticked leads for a bulk delete; they stay ticked across pages and are cleared when the filters change.
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const debounced = useDebouncedValue(search.trim());

  const query: Omit<LeadQuery, 'page' | 'size' | 'sort'> = {
    search: debounced,
    leadType: typeTab === 'ALL' ? undefined : [typeTab],
    recordType: recordType ? [recordType as LeadRecordType] : undefined,
    engagement: engagement ? [engagement as EmailEngagement] : undefined,
    source: source ? [source as LeadSource] : undefined,
    status: status ? [status as LeadStatus] : undefined,
    followUp: followUp ? [followUp as LeadFollowUpStatus] : undefined,
    ownerId: filters.ownerId ?? undefined,
    ...(allDates ? {} : from || to ? { from: from || undefined, to: to || undefined } : annual ? { from: `${filters.year}-01-01`, to: `${filters.year}-12-31` } : { month: filters.month, year: filters.year }),
  };
  const leads = useLeads({ ...query, sort, page, size: 25 });
  const days = [from && `from ${dayFormat.format(parseLocalDate(from))}`, to && `to ${dayFormat.format(parseLocalDate(to))}`].filter(Boolean).join(' ');
  const dated = days ? `received ${days}` : `dated in ${annual ? filters.year : periodLabel(filters.month, filters.year)}`;

  function filter<T>(setter: (value: T) => void) {
    return (value: T) => {
      setter(value);
      setPage(0);
      setSelected(new Set());
    };
  }

  const pageLeads = leads.data?.content ?? [];
  const pageSelected = pageLeads.length > 0 && pageLeads.every((l) => selected.has(l.id));

  function toggle(id: number, on: boolean) {
    const next = new Set(selected);
    if (on) next.add(id);
    else next.delete(id);
    setSelected(next);
  }

  function togglePage(on: boolean) {
    const next = new Set(selected);
    pageLeads.forEach((l) => (on ? next.add(l.id) : next.delete(l.id)));
    setSelected(next);
  }

  const filtered = Boolean(search || source || status || followUp || recordType || engagement);
  const typeName = typeTab === 'ALL' ? 'leads' : `${LEAD_TYPE_SHORT_LABELS[typeTab].toLowerCase()} leads`;

  return (
    <Card id="lead-table" className="scroll-mt-4">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b px-6 py-4">
        <div>
          <h2 className="text-card-title font-semibold">Leads</h2>
          <p className="mt-0.5 text-label text-muted-foreground">{allDates ? 'Every lead' : dated.charAt(0).toUpperCase() + dated.slice(1)}</p>
        </div>
        <Button variant="outline" size="sm" onClick={() => setDownloading(true)}>
          <Download aria-hidden />
          Download report
        </Button>
      </div>
      <Tabs value={typeTab} onValueChange={(value) => filter(setTypeTab)(value as TypeTab)} className="border-b px-6 pt-3 pb-3">
        <TabsList aria-label="Lead type">
          {LEAD_TYPES.map((t) => (
            <TabsTrigger key={t} value={t}>
              {LEAD_TYPE_SHORT_LABELS[t]}
            </TabsTrigger>
          ))}
          <TabsTrigger value="ALL">All types</TabsTrigger>
        </TabsList>
        {typeTab !== 'PROSPECTIVE' && <p className="mt-2 text-xs text-muted-foreground">Only prospective leads count towards targets, the summary and the trend.</p>}
      </Tabs>
      <div className="flex flex-col gap-3 border-b px-6 py-4 sm:flex-row sm:flex-wrap sm:items-center sm:*:w-auto! sm:*:min-w-40 sm:[&>*:first-child]:min-w-64 sm:[&>*:first-child]:flex-1">
        <SearchInput placeholder="Search name, company, email, country or code" aria-label="Search leads" value={search} onChange={(e) => filter(setSearch)(e.target.value)} />
        <Select aria-label="Lead source" value={source} onChange={(e) => filter(onSourceChange)(e.target.value)}>
          <option value="">All channels</option>
          {LEAD_SOURCES.map((s) => (
            <option key={s} value={s}>
              {LEAD_SOURCE_LABELS[s]}
            </option>
          ))}
        </Select>
        <Select aria-label="Lead status" value={status} onChange={(e) => filter(setStatus)(e.target.value)}>
          <option value="">All statuses</option>
          {LEAD_STATUSES.map((s) => (
            <option key={s} value={s}>
              {LEAD_STATUS_LABELS[s]}
            </option>
          ))}
        </Select>
        <Select aria-label="Follow-up status" value={followUp} onChange={(e) => filter(setFollowUp)(e.target.value)}>
          <option value="">All follow-ups</option>
          {LEAD_FOLLOW_UP_STATUSES.map((s) => (
            <option key={s} value={s}>
              {LEAD_FOLLOW_UP_LABELS[s]}
            </option>
          ))}
        </Select>
        <Select aria-label="Record type" value={recordType} onChange={(e) => filter(setRecordType)(e.target.value)}>
          <option value="">Individuals and companies</option>
          {(['INDIVIDUAL', 'COMPANY'] as LeadRecordType[]).map((r) => (
            <option key={r} value={r}>
              {LEAD_RECORD_TYPE_LABELS[r]}
            </option>
          ))}
        </Select>
        <Select aria-label="Email engagement" value={engagement} onChange={(e) => filter(setEngagement)(e.target.value)}>
          <option value="">Any engagement</option>
          {EMAIL_ENGAGEMENTS.map((e) => (
            <option key={e} value={e}>
              {EMAIL_ENGAGEMENT_LABELS[e]}
            </option>
          ))}
        </Select>
        <Select aria-label="Sort leads" value={sort} onChange={(e) => filter(setSort)(e.target.value)}>
          {SORTS.map((o) => (
            <option key={o.value} value={o.value}>
              {o.label}
            </option>
          ))}
        </Select>
        <label className="flex items-center gap-2 text-sm whitespace-nowrap">
          From
          <Input type="date" aria-label="Received from" value={from} max={to || undefined} disabled={allDates} onChange={(e) => filter(setFrom)(e.target.value)} />
        </label>
        <label className="flex items-center gap-2 text-sm whitespace-nowrap">
          To
          <Input type="date" aria-label="Received to" value={to} min={from || undefined} disabled={allDates} onChange={(e) => filter(setTo)(e.target.value)} />
        </label>
        <label className="flex items-center gap-2 text-sm whitespace-nowrap">
          <Checkbox checked={allDates} onChange={(e) => filter(setAllDates)(e.target.checked)} />
          {annual ? 'All years' : 'All months'}
        </label>
      </div>
      {leads.isPending ? (
        <div className="space-y-3 p-4" role="status" aria-label="Loading the lead table">
          {Array.from({ length: 5 }, (_, i) => (
            <Skeleton key={i} className="h-12" />
          ))}
        </div>
      ) : leads.isError ? (
        <ErrorState error={leads.error} title="Couldn't load leads" onRetry={() => void leads.refetch()} />
      ) : leads.data.content.length === 0 ? (
        <EmptyState
          icon={UserPlus}
          title={filtered ? 'No leads match these filters' : allDates ? `No ${typeName} yet` : `No ${typeName} ${dated}`}
          description={canEdit ? 'Add leads by hand, or bulk upload an email campaign report, RB2B visitors or a lead file.' : undefined}
        />
      ) : (
        <>
          {canEdit && selected.size > 0 && <LeadBulkBar selected={selected} onSelect={setSelected} pageSelected={pageSelected} total={leads.data.totalElements} query={query} />}
          <Table>
            <TableHeader>
              <TableRow>
                {canEdit && (
                  <TableHead className="w-10 pr-0">
                    <Checkbox aria-label="Select every lead on this page" checked={pageSelected} disabled={pageLeads.length === 0} onChange={(e) => togglePage(e.target.checked)} />
                  </TableHead>
                )}
                <TableHead>Lead</TableHead>
                <TableHead>Company</TableHead>
                <TableHead>Source</TableHead>
                <TableHead>Date</TableHead>
                <TableHead>Status</TableHead>
                <TableHead>Follow-up</TableHead>
                <TableHead>Owner</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody className={cn(leads.isPlaceholderData && 'opacity-60')}>
              {leads.data.content.map((l) => (
                <TableRow key={l.id} className={cn(selected.has(l.id) && 'bg-accent/30')}>
                  {canEdit && (
                    <TableCell className="w-10 pr-0">
                      <Checkbox
                        aria-label={`Select ${l.displayName}`}
                        checked={selected.has(l.id)}
                        onChange={(e) => toggle(l.id, e.target.checked)}
                      />
                    </TableCell>
                  )}
                  <TableCell className="max-w-64">
                    <button type="button" className="block max-w-full truncate text-left font-medium hover:underline" onClick={() => onOpen(l.id)}>
                      {l.displayName}
                    </button>
                    <p className="truncate text-xs text-muted-foreground">
                      <span className="font-mono">{l.code}</span>
                      {l.email && ` · ${l.email}`}
                    </p>
                    {(typeTab === 'ALL' || l.leadType !== 'PROSPECTIVE') && (
                      <div className="mt-1">
                        <LeadTypeBadge type={l.leadType} />
                      </div>
                    )}
                  </TableCell>
                  <TableCell className="max-w-48 truncate text-sm">
                    {l.recordType === 'COMPANY' ? <span className="text-muted-foreground">Company only</span> : (l.company ?? <span className="text-muted-foreground">—</span>)}
                    {l.country && <p className="truncate text-xs text-muted-foreground">{l.country}</p>}
                  </TableCell>
                  <TableCell className="max-w-56 text-sm">
                    {sourceLabel(l.sourceType)}
                    {l.emailEngagement && <p className="text-xs text-muted-foreground">{EMAIL_ENGAGEMENT_LABELS[l.emailEngagement]}</p>}
                    {l.link && (
                      <p className="truncate text-xs text-muted-foreground" title={l.link.name}>
                        {l.link.name}
                      </p>
                    )}
                  </TableCell>
                  <TableCell className="text-sm whitespace-nowrap">
                    <span className="inline-flex items-center gap-1">
                      {dayFormat.format(parseLocalDate(l.leadDate))}
                      {l.receivedTime && <span className="text-xs text-muted-foreground">{l.receivedTime.slice(0, 5)}</span>}
                    </span>
                  </TableCell>
                  <TableCell>
                    <LeadStatusBadge status={l.status} />
                  </TableCell>
                  <TableCell>
                    <FollowUpBadge status={l.followUpStatus} />
                  </TableCell>
                  <TableCell className="max-w-44">{l.owner ? <UserCell name={l.owner.fullName} user={l.owner} /> : <span className="text-sm text-muted-foreground">No owner</span>}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
          <Pagination {...leads.data} onPageChange={setPage} />
        </>
      )}
      <LeadDownloadDialog
        open={downloading}
        onOpenChange={setDownloading}
        month={filters.month}
        year={filters.year}
        wholeYear={annual}
        ownerId={filters.ownerId ?? undefined}
        today={context.data?.today}
        initialTypes={typeTab === 'ALL' ? undefined : [typeTab]}
      />
    </Card>
  );
}
