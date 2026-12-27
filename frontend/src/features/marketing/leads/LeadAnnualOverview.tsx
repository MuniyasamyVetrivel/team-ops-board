import { CalendarDays, CircleCheck, Sigma, UserPlus } from 'lucide-react';

import { ErrorState } from '@/components/common/ErrorState';
import { Card } from '@/components/ui/card';
import { Skeleton } from '@/components/ui/skeleton';
import { cn } from '@/lib/utils';

import { MarketingKpiCard } from '../components/MarketingKpiCard';
import type { MarketingFilters } from '../filter-memory';
import { formatCount, formatPercent } from '../marketing-format';
import { useAnnualLeads } from './api';
import { LeadStatusCard, TopLinksCard } from './LeadBreakdownCards';
import { LeadMonths } from './LeadMonths';

/** "All months": the year's leads in total and month by month, by source and status. Choosing a month opens it. */
export function LeadAnnualOverview({ filters, onPickMonth }: { filters: MarketingFilters; onPickMonth: (month: number) => void }) {
  const annual = useAnnualLeads({ year: filters.year, ownerId: filters.ownerId ?? undefined });

  if (annual.isError) {
    return (
      <Card>
        <ErrorState error={annual.error} title="Couldn't load the annual overview" onRetry={() => void annual.refetch()} />
      </Card>
    );
  }
  if (!annual.data) {
    return (
      <div className="space-y-4" role="status" aria-label="Loading the annual overview">
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
          {Array.from({ length: 4 }, (_, i) => (
            <Skeleton key={i} className="h-28 rounded-xl" />
          ))}
        </div>
        <Skeleton className="h-96 rounded-xl" />
      </div>
    );
  }

  const data = annual.data;
  const loading = annual.isPlaceholderData;
  const year = String(data.year);
  const converted = data.byStatus.find((s) => s.status === 'CONVERTED')?.leads ?? 0;

  return (
    <div className="space-y-6">
      <section aria-label={`Leads in ${year}`} className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <MarketingKpiCard label={`Total leads in ${year}`} icon={UserPlus} value={data.total} loading={loading} hint="Prospective leads, January to December" />
        <MarketingKpiCard label="All years" icon={Sigma} value={data.allTimeTotal} loading={loading} hint="Every prospective lead so far" />
        <MarketingKpiCard label={`Total leads in ${data.year - 1}`} icon={CalendarDays} value={data.previousYearTotal} loading={loading} hint="The whole year before" />
        <MarketingKpiCard label="Converted" icon={CircleCheck} value={converted} loading={loading} hint={`${formatPercent(data.convertedPct)} of ${formatCount(data.total)} leads`} />
      </section>
      <Card className={cn(loading && 'opacity-60')}>
        <div className="border-b px-6 py-4">
          <h2 className="text-card-title font-semibold">All months of {year}</h2>
          <p className="mt-0.5 text-label text-muted-foreground">Each month&apos;s leads, by source. Choose a month to open it.</p>
        </div>
        <div className="space-y-4 p-6">
          <LeadMonths points={data.months} totals={{ label: `Total ${year}`, total: data.total, bySource: data.bySource }} onPickMonth={(m) => onPickMonth(m.period.month)} />
        </div>
      </Card>
      <div className="grid items-start gap-6 lg:grid-cols-2">
        <LeadStatusCard byStatus={data.byStatus} period={year} loading={loading} />
        <TopLinksCard links={data.topLinks} period={year} loading={loading} />
      </div>
    </div>
  );
}
