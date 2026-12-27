import { ChartTooltip, ChartTooltipRow } from '@/components/charts/ChartTooltip';
import { ComboChart } from '@/components/charts/ComboChart';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';

import { formatCount, MONTH_NAMES } from '../marketing-format';
import type { LeadSource } from '../targets/api';
import type { LeadMonthCounts } from './api';
import { TREND_SERIES } from './lead-meta';

const shortMonth = (m: LeadMonthCounts) => `${(MONTH_NAMES[m.period.month - 1] ?? '').slice(0, 3)} ${String(m.period.year).slice(2)}`;
const sourceSum = (bySource: Record<LeadSource, number>, sources: LeadSource[]) => sources.reduce((sum, s) => sum + (bySource[s] ?? 0), 0);

interface LeadMonthsProps {
  /** Oldest first. */
  points: LeadMonthCounts[];
  /** The table's order; the chart always runs left to right. */
  newestFirst?: boolean;
  /** A last row with the totals from the server. */
  totals?: { label: string; total: number; bySource: Record<LeadSource, number> };
  onPickMonth?: (month: LeadMonthCounts) => void;
}

/** Leads per month as a chart stacked by source, with the figures in a table. */
export function LeadMonths({ points, newestFirst = false, totals, onPickMonth }: LeadMonthsProps) {
  const data = points.map((m) => ({
    label: shortMonth(m),
    full: m.period.label,
    total: m.total,
    ...Object.fromEntries(TREND_SERIES.map((s) => [s.key, sourceSum(m.bySource, s.sources)])),
  })) as ({ label: string; full: string; total: number } & Record<string, number | string>)[];
  return (
    <>
      <figure aria-label="Leads by month and source" className="space-y-2">
        <ComboChart
          data={data}
          stacked
          series={TREND_SERIES.map((s) => ({ key: s.key, label: s.label, color: s.color }))}
          renderTooltip={(row) => (
            <ChartTooltip title={`${row.full}: ${formatCount(row.total)} leads`}>
              {TREND_SERIES.map((s) => (
                <ChartTooltipRow key={s.key} color={s.color} label={s.label} value={formatCount(Number(row[s.key]))} />
              ))}
            </ChartTooltip>
          )}
        />
      </figure>
      <Table aria-label="Leads by month">
        <TableHeader>
          <TableRow>
            <TableHead>Month</TableHead>
            {TREND_SERIES.map((s) => (
              <TableHead key={s.key} numeric>
                {s.label}
              </TableHead>
            ))}
            <TableHead numeric>Total</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {(newestFirst ? [...points].reverse() : points).map((m) => (
            <TableRow key={m.period.label}>
              <TableCell className="font-medium whitespace-nowrap">
                {onPickMonth ? (
                  <button type="button" className="hover:underline" onClick={() => onPickMonth(m)}>
                    {m.period.label}
                  </button>
                ) : (
                  m.period.label
                )}
              </TableCell>
              {TREND_SERIES.map((s) => (
                <TableCell key={s.key} numeric>
                  {formatCount(sourceSum(m.bySource, s.sources))}
                </TableCell>
              ))}
              <TableCell numeric className="font-semibold">{formatCount(m.total)}</TableCell>
            </TableRow>
          ))}
          {totals && (
            <TableRow className="border-t-2 bg-muted/40 font-semibold">
              <TableCell>{totals.label}</TableCell>
              {TREND_SERIES.map((s) => (
                <TableCell key={s.key} numeric>
                  {formatCount(sourceSum(totals.bySource, s.sources))}
                </TableCell>
              ))}
              <TableCell numeric>{formatCount(totals.total)}</TableCell>
            </TableRow>
          )}
        </TableBody>
      </Table>
    </>
  );
}
