import { AppWindow, KeyRound, Timer } from 'lucide-react';
import { Link } from 'react-router';

import { EmptyState } from '@/components/common/EmptyState';
import { ErrorState } from '@/components/common/ErrorState';
import { Panel, PanelLink } from '@/components/common/Panel';
import { Badge } from '@/components/ui/badge';
import { Skeleton } from '@/components/ui/skeleton';
import { LicenceRenewalBadge, RenewalDecisionBadge } from '@/features/finance/FinanceBadges';
import { costLabel, seatsLabel } from '@/features/finance/finance-meta';

import { toolHref, TOOLS_PATH, useTools } from './api';

/** How many tools the dashboard lists; the rest are a click away. */
const SHOWN = 8;
/** The renewal reminder's first lead time (LicenceRules.LEAD_DAYS). */
const RENEWING_DAYS = 30;

/**
 * The manager's dashboard view of their departments' tools (the server scopes the list): each with its licences, cost,
 * renewal and decision, and how many renew within 30 days.
 */
export function DepartmentToolsPanel({ className }: { className?: string }) {
  const tools = useTools({ sort: 'name,asc', size: SHOWN });
  const renewing = useTools({ renewalWithinDays: RENEWING_DAYS, size: 1 });
  const total = tools.data?.totalElements;
  const soon = renewing.data?.totalElements ?? 0;

  return (
    <Panel
      title="Department tools"
      icon={AppWindow}
      description={total === undefined ? 'Software and subscriptions your departments use' : `${total === 1 ? '1 tool' : `${total} tools`} · ${soon === 0 ? `none renew in the next ${RENEWING_DAYS} days` : `${soon} renew${soon === 1 ? 's' : ''} in the next ${RENEWING_DAYS} days`}`}
      action={
        <div className="flex items-center gap-3">
          {soon > 0 && (
            <Link to={`${TOOLS_PATH}?renewalWithinDays=${RENEWING_DAYS}&sort=renewal,asc`} className="inline-flex">
              <Badge tone="warning">
                <Timer aria-hidden />
                {soon} renewing soon
              </Badge>
            </Link>
          )}
          <PanelLink to={TOOLS_PATH}>View all</PanelLink>
        </div>
      }
      className={className}
    >
      {tools.isPending ? (
        <div className="space-y-2 p-4" role="status" aria-label="Loading department tools">
          {Array.from({ length: 4 }, (_, i) => (
            <Skeleton key={i} className="h-11" />
          ))}
        </div>
      ) : tools.isError ? (
        <ErrorState error={tools.error} title="Couldn't load the tools" onRetry={() => void tools.refetch()} />
      ) : tools.data.content.length === 0 ? (
        <EmptyState
          icon={AppWindow}
          title="No tools yet"
          description="Add the software your departments use to see their licences, costs and renewals here."
          action={<PanelLink to={TOOLS_PATH}>Open Tools & Licences</PanelLink>}
        />
      ) : (
        <ul className="divide-y" aria-label="Department tools">
          {tools.data.content.map((t) => (
            <li key={t.id} className="flex flex-wrap items-center gap-x-4 gap-y-1.5 px-6 py-3">
              <div className="min-w-0 flex-1">
                <Link to={toolHref(t.id)} className="flex items-center gap-1.5 truncate text-sm font-medium hover:underline">
                  {t.name}
                  {t.hasPassword && <KeyRound className="size-3 shrink-0 text-muted-foreground" aria-label="Password saved" />}
                </Link>
                <p className="truncate text-xs text-muted-foreground">
                  {[t.department?.name, t.planName, seatsLabel(t)].filter(Boolean).join(' · ')}
                </p>
              </div>
              <span className="text-sm whitespace-nowrap tabular-nums">{costLabel(t)}</span>
              <span className="flex flex-wrap gap-1">
                <LicenceRenewalBadge licence={t} />
                <RenewalDecisionBadge decision={t.renewalDecision} />
              </span>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}
