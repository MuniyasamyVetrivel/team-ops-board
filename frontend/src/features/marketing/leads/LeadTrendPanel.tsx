import { ChartColumn } from 'lucide-react';
import { useState } from 'react';

import { EmptyState } from '@/components/common/EmptyState';
import { ErrorState } from '@/components/common/ErrorState';
import { Card } from '@/components/ui/card';
import { Select } from '@/components/ui/select';
import { Skeleton } from '@/components/ui/skeleton';

import type { MarketingFilters } from '../filter-memory';
import { useLeadTrend } from './api';
import { LeadMonths } from './LeadMonths';

const RANGES = [6, 12, 24] as const;

/** Leads per month, stacked by source, with the figures in a table. */
export function LeadTrendPanel({ filters }: { filters: MarketingFilters }) {
  const [months, setMonths] = useState<number>(12);
  const trend = useLeadTrend({ month: filters.month, year: filters.year, months, ownerId: filters.ownerId ?? undefined });
  const points = trend.data ?? [];
  const hasData = points.some((m) => m.total > 0);

  return (
    <Card>
      <div className="flex flex-wrap items-center justify-between gap-3 border-b px-6 py-4">
        <div>
          <h2 className="text-card-title font-semibold">Leads by month</h2>
          <p className="mt-0.5 text-label text-muted-foreground">Each month&apos;s leads, by source.</p>
        </div>
        <Select aria-label="Trend range" className="w-40" value={months} onChange={(e) => setMonths(Number(e.target.value))}>
          {RANGES.map((r) => (
            <option key={r} value={r}>
              Last {r} months
            </option>
          ))}
        </Select>
      </div>
      <div className="space-y-4 p-6">
        {trend.isPending ? (
          <Skeleton className="h-64" role="status" aria-label="Loading the trend" />
        ) : trend.isError ? (
          <ErrorState error={trend.error} title="Couldn't load the trend" onRetry={() => void trend.refetch()} />
        ) : !hasData ? (
          <EmptyState icon={ChartColumn} title="No leads in this period" className="py-8" />
        ) : (
          <LeadMonths points={points} newestFirst />
        )}
      </div>
    </Card>
  );
}
