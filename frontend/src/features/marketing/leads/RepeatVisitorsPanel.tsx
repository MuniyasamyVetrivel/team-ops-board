import { ChevronDown, ChevronRight, Repeat } from 'lucide-react';
import { Fragment, useState } from 'react';

import { EmptyState } from '@/components/common/EmptyState';
import { ErrorState } from '@/components/common/ErrorState';
import { Pagination } from '@/components/common/Pagination';
import { Panel } from '@/components/common/Panel';
import { SearchInput } from '@/components/common/SearchInput';
import { Badge } from '@/components/ui/badge';
import { Skeleton } from '@/components/ui/skeleton';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { parseLocalDate } from '@/features/tasks/task-meta';
import { useDebouncedValue } from '@/lib/use-debounced-value';
import { cn } from '@/lib/utils';

import { useRepeatVisitors, type RepeatVisitor, type VisitWay } from './api';
import { EMAIL_ENGAGEMENT_LABELS } from './lead-meta';
import { sourceLabel } from './lead-sources';
import { formatCount } from '../marketing-format';

const dayFormat = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
const day = (value: string) => dayFormat.format(parseLocalDate(value));

/** "Email campaign (Opened)", or just the source. */
const wayLabel = ({ sourceType, engagement }: Pick<VisitWay, 'sourceType' | 'engagement'>) =>
  engagement ? `${sourceLabel(sourceType)} (${EMAIL_ENGAGEMENT_LABELS[engagement]})` : sourceLabel(sourceType);

/** People and companies that came more than once, whatever the month: how often, which ways, and each visit. */
export function RepeatVisitorsPanel({ ownerId, onOpen }: { ownerId?: number; onOpen: (leadId: number) => void }) {
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const debounced = useDebouncedValue(search.trim());
  const visitors = useRepeatVisitors({ search: debounced, ownerId, page, size: 10 });
  // While searching, the total is only the matches, not everyone who came back.
  const total = debounced || visitors.isPlaceholderData ? undefined : visitors.data?.totalElements;

  return (
    <Panel
      title="Repeat visitors"
      icon={Repeat}
      description={total ? `${formatCount(total)} came more than once, across all months. Click a name to see each date.` : 'People and companies that came more than once, across all months'}
      action={
        <div className="w-full sm:w-64">
          <SearchInput
            placeholder="Search name, company or email"
            aria-label="Search repeat visitors"
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(0);
            }}
          />
        </div>
      }
    >
      {visitors.isPending ? (
        <div className="space-y-3 p-4" role="status" aria-label="Loading repeat visitors">
          {Array.from({ length: 3 }, (_, i) => (
            <Skeleton key={i} className="h-12" />
          ))}
        </div>
      ) : visitors.isError ? (
        <ErrorState error={visitors.error} title="Couldn't load repeat visitors" onRetry={() => void visitors.refetch()} />
      ) : visitors.data.content.length === 0 ? (
        <EmptyState
          icon={Repeat}
          title={debounced ? 'No repeat visitors match this search' : 'No repeat visitors yet'}
          description={debounced ? undefined : 'Anyone who visits, opens or clicks a second time appears here.'}
        />
      ) : (
        <>
          <Table aria-label="Repeat visitors">
            <TableHeader>
              <TableRow>
                <TableHead>Visitor</TableHead>
                <TableHead>Contact</TableHead>
                <TableHead numeric>Times</TableHead>
                <TableHead>How they came</TableHead>
                <TableHead>First and last</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody className={cn(visitors.isPlaceholderData && 'opacity-60')}>
              {visitors.data.content.map((v) => (
                <VisitorRows key={v.visits[0]?.leadId} visitor={v} onOpen={onOpen} />
              ))}
            </TableBody>
          </Table>
          <Pagination {...visitors.data} onPageChange={setPage} />
        </>
      )}
    </Panel>
  );
}

function VisitorRows({ visitor: v, onOpen }: { visitor: RepeatVisitor; onOpen: (leadId: number) => void }) {
  const [open, setOpen] = useState(false);
  const Chevron = open ? ChevronDown : ChevronRight;
  const about = v.recordType === 'COMPANY' ? 'Company only' : [v.designation, v.company].filter(Boolean).join(' · ');

  return (
    <Fragment>
      <TableRow>
        <TableCell className="max-w-64">
          <button
            type="button"
            className="group flex w-full items-start gap-1.5 rounded-sm text-left outline-none focus-visible:ring-2 focus-visible:ring-ring"
            aria-expanded={open}
            aria-label={`${open ? 'Hide' : 'Show'} the visits of ${v.displayName}`}
            onClick={() => setOpen(!open)}
          >
            <Chevron className="mt-0.5 size-4 shrink-0 text-muted-foreground" aria-hidden />
            <span className="min-w-0">
              <span className="block truncate font-medium text-primary group-hover:underline">{v.displayName}</span>
              {about && <span className="block truncate text-xs text-muted-foreground">{about}</span>}
            </span>
          </button>
        </TableCell>
        <TableCell className="max-w-56 text-sm">
          {v.email && <p className="truncate">{v.email}</p>}
          {(v.phone || v.country) && <p className="truncate text-xs text-muted-foreground">{[v.phone, v.country].filter(Boolean).join(' · ')}</p>}
          {!v.email && !v.phone && !v.country && <span className="text-muted-foreground">—</span>}
        </TableCell>
        <TableCell numeric className="font-semibold">
          {v.visitCount}
        </TableCell>
        <TableCell>
          <div className="flex flex-wrap gap-1.5">
            {v.ways.map((way) => (
              <Badge key={`${way.sourceType}-${way.engagement}`} tone="neutral">
                {wayLabel(way)} × {way.visits}
              </Badge>
            ))}
          </div>
        </TableCell>
        <TableCell className="text-sm whitespace-nowrap">{v.firstDate === v.lastDate ? day(v.firstDate) : `${day(v.firstDate)} – ${day(v.lastDate)}`}</TableCell>
      </TableRow>
      {open && (
        <TableRow className="bg-muted/30">
          <TableCell colSpan={5}>
            <ol className="space-y-2 py-1 pl-6 text-sm" aria-label={`Visits of ${v.displayName}`}>
              {v.visits.map((visit) => (
                <li key={visit.leadId} className="flex flex-wrap items-baseline gap-x-3 gap-y-0.5">
                  <span className="w-36 shrink-0 tabular-nums">
                    {day(visit.date)}
                    {visit.time && <span className="ml-1 text-xs text-muted-foreground">{visit.time.slice(0, 5)}</span>}
                  </span>
                  <span>{wayLabel(visit)}</span>
                  {visit.campaignName && <span className="text-muted-foreground">{visit.campaignName}</span>}
                  <button type="button" className="rounded-sm font-mono text-xs text-primary outline-none hover:underline focus-visible:ring-2 focus-visible:ring-ring" aria-label={`Open ${visit.code}`} onClick={() => onOpen(visit.leadId)}>
                    {visit.code}
                  </button>
                  {visit.pagesVisited && <span className="w-full text-xs break-all whitespace-pre-line text-muted-foreground">{visit.pagesVisited}</span>}
                </li>
              ))}
            </ol>
          </TableCell>
        </TableRow>
      )}
    </Fragment>
  );
}
