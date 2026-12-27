import { AppWindow, KeyRound, Plus, RefreshCw } from 'lucide-react';
import { useState } from 'react';
import { useSearchParams } from 'react-router';

import { EmptyState } from '@/components/common/EmptyState';
import { ErrorState } from '@/components/common/ErrorState';
import { PageHeader } from '@/components/common/PageHeader';
import { Pagination } from '@/components/common/Pagination';
import { SearchInput } from '@/components/common/SearchInput';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Select } from '@/components/ui/select';
import { Skeleton } from '@/components/ui/skeleton';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { ExportCsvButton } from '@/features/celebrations/CsvButtons';
import { useDepartmentFilter } from '@/features/departments/spaces';
import { BILLING_CYCLES, BILLING_REGIONS, LICENCE_STATUSES, RENEWAL_DECISIONS, type BillingCycle, type BillingRegion, type Licence, type LicenceStatus, type RenewalDecision } from '@/features/finance/api';
import { LicenceRenewalBadge, LicenceStatusBadge, RenewalDecisionBadge, SeatUsage } from '@/features/finance/FinanceBadges';
import { BILLING_LABELS, costLabel, DECISION_META, LICENCE_STATUS_META, REGION_LABELS } from '@/features/finance/finance-meta';
import { useDepartmentChoices } from '@/features/finance/finance-options';
import { LicenceFormDialog } from '@/features/finance/LicenceFormDialog';
import { LicenceSheet } from '@/features/finance/LicenceSheet';
import { formatLocalDate } from '@/lib/format';
import { useDebouncedValue } from '@/lib/use-debounced-value';
import { useIdParam } from '@/lib/use-id-param';
import { useInitialSearch } from '@/lib/use-initial-search';
import { cn } from '@/lib/utils';

import { exportTools, useTools, useToolsContext, type ToolQuery } from './api';

const SORTS = [
  { value: 'name,asc', label: 'Name' },
  { value: 'renewal,asc', label: 'Renewing soonest' },
  { value: 'department,asc', label: 'Department' },
  { value: 'cost,desc', label: 'Highest cost' },
  { value: 'decision,asc', label: 'Renewal decision' },
  { value: 'updated,desc', label: 'Recently updated' },
];

const RENEWAL_WINDOWS = [
  { value: '7', label: 'Renewing in 7 days' },
  { value: '30', label: 'Renewing in 30 days' },
  { value: '90', label: 'Renewing in 90 days' },
];

function oneOf<T extends string>(values: readonly T[], raw: string | null): T | '' {
  return (values as readonly string[]).includes(raw ?? '') ? (raw as T) : '';
}

/**
 * Every department's tools and licences: what each is for, its account, licences, cost and renewal. Everyone sees their
 * department's; managers add and change their departments' (the server decides, per tool and in the context). Opens a
 * tool from ?tool=12 (renewal reminders link here).
 */
export default function ToolsLicencesPage() {
  const [params] = useSearchParams();
  const context = useToolsContext();
  const [openId, setOpenId] = useIdParam('tool');
  const [adding, setAdding] = useState(false);
  const [search, setSearch] = useState(useInitialSearch());
  const { space, departmentId, setDepartmentId } = useDepartmentFilter(params.get('departmentId') ?? '');
  const [status, setStatus] = useState<LicenceStatus | ''>(() => oneOf(LICENCE_STATUSES, params.get('status')));
  const [billingCycle, setBillingCycle] = useState<BillingCycle | ''>('');
  const [billingRegion, setBillingRegion] = useState<BillingRegion | ''>('');
  const [renewalDecision, setRenewalDecision] = useState<RenewalDecision | ''>(() => oneOf(RENEWAL_DECISIONS, params.get('renewalDecision')));
  const [autoRenewal, setAutoRenewal] = useState('');
  const [renewalWithinDays, setRenewalWithinDays] = useState(params.get('renewalWithinDays') ?? '');
  const [sort, setSort] = useState(params.get('sort') ?? SORTS[0]!.value);
  const [page, setPage] = useState(0);
  const debounced = useDebouncedValue(search.trim());
  const seesAll = context.data?.seesAllDepartments ?? false;
  // Everyone's department list for those who see every department; the managed ones otherwise.
  const allDepartments = useDepartmentChoices(null);
  const departmentOptions = seesAll ? allDepartments.departments : (context.data?.departments ?? []);
  const canCreate = context.data?.canCreate ?? false;

  const filters: Omit<ToolQuery, 'page' | 'size' | 'sort'> = {
    search: debounced,
    departmentId: departmentId ? Number(departmentId) : undefined,
    status: status || undefined,
    billingCycle: billingCycle || undefined,
    billingRegion: billingRegion || undefined,
    renewalDecision: renewalDecision || undefined,
    autoRenewal: autoRenewal === '' ? undefined : autoRenewal === 'true',
    renewalWithinDays: renewalWithinDays ? Number(renewalWithinDays) : undefined,
  };
  const tools = useTools({ ...filters, sort, page, size: 25 });
  const filtered = Object.entries(filters).some(([key, v]) => v !== undefined && v !== '' && !(space && key === 'departmentId'));

  function filter<T>(setter: (value: T) => void) {
    return (value: T) => {
      setter(value);
      setPage(0);
    };
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title="Tools & Licences"
        description={
          seesAll
            ? 'Every department’s software and subscriptions: accounts, licences, cost and renewal.'
            : 'Your department’s software and subscriptions: accounts, licences, cost and renewal. Add the tools your department uses and keep them up to date.'
        }
        actions={
          <>
            <ExportCsvButton onExport={() => exportTools(filters)} disabled={!tools.data?.totalElements} />
            {canCreate && (
              <Button onClick={() => setAdding(true)}>
                <Plus aria-hidden />
                New tool
              </Button>
            )}
          </>
        }
      />
      <Card>
        <div className="flex flex-col gap-3 border-b px-6 py-4 sm:flex-row sm:flex-wrap sm:items-center sm:*:w-auto! sm:*:min-w-40 sm:[&>*:first-child]:min-w-64 sm:[&>*:first-child]:flex-1">
          <SearchInput placeholder="Search name, plan, purpose or vendor" aria-label="Search tools" value={search} onChange={(e) => filter(setSearch)(e.target.value)} />
          {!space && departmentOptions.length > 1 && (
            <Select aria-label="Department" value={departmentId} onChange={(e) => filter(setDepartmentId)(e.target.value)}>
              <option value="">All departments</option>
              {departmentOptions.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name}
                </option>
              ))}
            </Select>
          )}
          <Select aria-label="Region" value={billingRegion} onChange={(e) => filter(setBillingRegion)(e.target.value as BillingRegion | '')}>
            <option value="">Any region</option>
            {BILLING_REGIONS.map((r) => (
              <option key={r} value={r}>
                {REGION_LABELS[r]}
              </option>
            ))}
          </Select>
          <Select aria-label="Billing frequency" value={billingCycle} onChange={(e) => filter(setBillingCycle)(e.target.value as BillingCycle | '')}>
            <option value="">Any billing</option>
            {BILLING_CYCLES.map((b) => (
              <option key={b} value={b}>
                {BILLING_LABELS[b]}
              </option>
            ))}
          </Select>
          <Select aria-label="Renewal decision" value={renewalDecision} onChange={(e) => filter(setRenewalDecision)(e.target.value as RenewalDecision | '')}>
            <option value="">Any decision</option>
            {RENEWAL_DECISIONS.map((d) => (
              <option key={d} value={d}>
                {DECISION_META[d].label}
              </option>
            ))}
          </Select>
          <Select aria-label="Auto-renewal" value={autoRenewal} onChange={(e) => filter(setAutoRenewal)(e.target.value)}>
            <option value="">Auto-renewal: any</option>
            <option value="true">Auto-renews</option>
            <option value="false">Renewed by hand</option>
          </Select>
          <Select aria-label="Renewal" value={renewalWithinDays} onChange={(e) => filter(setRenewalWithinDays)(e.target.value)}>
            <option value="">Any renewal date</option>
            {RENEWAL_WINDOWS.map((w) => (
              <option key={w.value} value={w.value}>
                {w.label}
              </option>
            ))}
          </Select>
          <Select aria-label="Status" value={status} onChange={(e) => filter(setStatus)(e.target.value as LicenceStatus | '')}>
            <option value="">All statuses</option>
            {LICENCE_STATUSES.map((s) => (
              <option key={s} value={s}>
                {LICENCE_STATUS_META[s].label}
              </option>
            ))}
          </Select>
          <Select aria-label="Sort tools" value={sort} onChange={(e) => filter(setSort)(e.target.value)}>
            {SORTS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </Select>
        </div>

        {tools.isPending ? (
          <div className="space-y-3 p-4" role="status" aria-label="Loading tools">
            {Array.from({ length: 5 }, (_, i) => (
              <Skeleton key={i} className="h-12" />
            ))}
          </div>
        ) : tools.isError ? (
          <ErrorState error={tools.error} title="Couldn't load the tools" onRetry={() => void tools.refetch()} />
        ) : tools.data.content.length === 0 ? (
          <EmptyState
            icon={AppWindow}
            title={filtered ? 'No tools match these filters' : 'No tools or licences yet'}
            description={filtered ? undefined : canCreate ? 'Add the software your department uses to track its accounts, licences, costs and renewals.' : undefined}
          />
        ) : (
          <>
            <ToolsTable tools={tools.data.content} onOpen={setOpenId} dimmed={tools.isPlaceholderData} />
            <Pagination {...tools.data} onPageChange={setPage} />
          </>
        )}
      </Card>
      <LicenceSheet licenceId={openId} onClose={() => setOpenId(null)} mode="tools" />
      {canCreate && <LicenceFormDialog open={adding} onOpenChange={setAdding} mode="tools" onSaved={setOpenId} />}
    </div>
  );
}

function ToolsTable({ tools, onOpen, dimmed }: { tools: Licence[]; onOpen: (id: number) => void; dimmed?: boolean }) {
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Tool</TableHead>
          <TableHead>Department</TableHead>
          <TableHead>Licences</TableHead>
          <TableHead className="text-right">Total cost</TableHead>
          <TableHead>Renewal</TableHead>
          <TableHead>Decision</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody className={cn(dimmed && 'opacity-60')}>
        {tools.map((t) => (
          <TableRow key={t.id}>
            <TableCell className="max-w-xs">
              <button type="button" className="block max-w-full text-left" onClick={() => onOpen(t.id)}>
                <span className="block truncate font-medium hover:underline">{t.name}</span>
              </button>
              <span className="flex items-center gap-1.5 truncate text-xs text-muted-foreground">
                {[t.planName, t.vendor?.name, t.billingRegion ? REGION_LABELS[t.billingRegion] : null].filter(Boolean).join(' · ') || 'No plan or vendor'}
                {t.hasPassword && <KeyRound className="size-3 shrink-0" aria-label="Password saved" />}
              </span>
              {t.status !== 'ACTIVE' && (
                <span className="mt-1 flex">
                  <LicenceStatusBadge status={t.status} />
                </span>
              )}
            </TableCell>
            <TableCell className="text-sm">{t.department?.name ?? <span className="text-muted-foreground">None</span>}</TableCell>
            <TableCell>
              <SeatUsage licence={t} />
            </TableCell>
            <TableCell className="text-right text-sm whitespace-nowrap tabular-nums">
              {costLabel(t)}
              <span className="block text-xs text-muted-foreground">{BILLING_LABELS[t.billingCycle]}</span>
            </TableCell>
            <TableCell className="text-sm whitespace-nowrap">
              {t.renewalDate ? formatLocalDate(t.renewalDate) : <span className="text-muted-foreground">—</span>}
              <span className="mt-1 flex flex-wrap gap-1">
                <LicenceRenewalBadge licence={t} />
                {t.autoRenewal && (
                  <Badge tone="neutral">
                    <RefreshCw aria-hidden />
                    Auto
                  </Badge>
                )}
              </span>
            </TableCell>
            <TableCell>
              <RenewalDecisionBadge decision={t.renewalDecision} />
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}
