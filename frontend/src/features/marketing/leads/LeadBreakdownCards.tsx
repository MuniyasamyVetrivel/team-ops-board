import { Megaphone } from 'lucide-react';

import { Card } from '@/components/ui/card';
import { cn } from '@/lib/utils';

import { formatCount } from '../marketing-format';
import type { LinkCount, StatusCount } from './api';
import { LeadStatusBadge } from './LeadBadges';
import { LINK_KIND_LABELS } from './lead-meta';

/** Leads per status in a month or a year ("October 2026", "2026"). */
export function LeadStatusCard({ byStatus, period, loading }: { byStatus: StatusCount[]; period: string; loading?: boolean }) {
  const maxStatus = Math.max(...byStatus.map((s) => s.leads), 1);
  return (
    <Card className={cn(loading && 'opacity-60')}>
      <div className="border-b px-6 py-4">
        <h2 className="text-card-title font-semibold">By status</h2>
        <p className="mt-0.5 text-label text-muted-foreground">Prospective leads dated in {period}, by their current status</p>
      </div>
      <ul className="space-y-3 px-6 py-4" aria-label="Leads by status">
        {byStatus.map((s) => (
          <li key={s.status} className="space-y-1">
            <div className="flex items-center justify-between gap-2 text-sm">
              <LeadStatusBadge status={s.status} />
              <span className="font-medium tabular-nums">{formatCount(s.leads)}</span>
            </div>
            <div className="h-1.5 overflow-hidden rounded-full bg-muted" aria-hidden>
              <div className="h-full rounded-full bg-primary/70" style={{ width: `${(s.leads / maxStatus) * 100}%` }} />
            </div>
          </li>
        ))}
      </ul>
    </Card>
  );
}

/** The campaigns and content that brought in the most leads. */
export function TopLinksCard({ links, period, loading }: { links: LinkCount[]; period: string; loading?: boolean }) {
  return (
    <Card className={cn(loading && 'opacity-60')}>
      <div className="border-b px-6 py-4">
        <h2 className="text-card-title font-semibold">Top campaigns & content</h2>
        <p className="mt-0.5 text-label text-muted-foreground">Most leads in {period}</p>
      </div>
      {links.length === 0 ? (
        <p className="flex items-center gap-2 px-6 py-4 text-sm text-muted-foreground">
          <Megaphone className="size-4" aria-hidden />
          No leads linked to a campaign or content in {period}.
        </p>
      ) : (
        <ol className="divide-y" aria-label="Top campaigns and content">
          {links.map((l) => (
            <li key={`${l.kind}-${l.id}`} className="flex items-center justify-between gap-3 px-6 py-2.5 text-sm">
              <div className="min-w-0">
                <p className="truncate font-medium" title={l.name}>
                  {l.name}
                </p>
                <p className="text-xs text-muted-foreground">{LINK_KIND_LABELS[l.kind]}</p>
              </div>
              <span className="shrink-0 tabular-nums">
                {formatCount(l.leads)} {l.leads === 1 ? 'lead' : 'leads'}
              </span>
            </li>
          ))}
        </ol>
      )}
    </Card>
  );
}
