import { AlarmClock, CircleCheck, ClipboardList, FolderKanban, KeyRound, LifeBuoy, Users } from 'lucide-react';
import { Link } from 'react-router';

import { ErrorState } from '@/components/common/ErrorState';
import { KpiCard, KpiGrid } from '@/components/common/KpiCard';
import { EmptyState } from '@/components/common/EmptyState';
import { PageHeader } from '@/components/common/PageHeader';
import { Panel, PanelLink } from '@/components/common/Panel';
import { Card } from '@/components/ui/card';
import { Skeleton } from '@/components/ui/skeleton';
import { hasPermission } from '@/features/auth/permissions';
import { useAuth } from '@/features/auth/use-auth';
import { moduleIcon, toolPath } from '@/features/modules/module-icons';
import { useProjects } from '@/features/projects/api';
import { useTasks } from '@/features/tasks/api';
import { TaskDrawer } from '@/features/tasks/TaskDrawer';
import { TaskTable } from '@/features/tasks/TaskTable';
import { ACTIVE_STATUSES } from '@/features/tasks/types';
import { useTaskParam } from '@/features/tasks/use-task-param';
import { useTeamDirectory } from '@/features/team/api';
import { useTickets } from '@/features/tickets/api';
import { OPEN_TICKET_STATUSES } from '@/features/tickets/types';
import { useTools } from '@/features/tools-licences/api';

import { spacePath } from './space-config';
import { useDepartmentSpace } from './spaces';

/** A department section's landing page: its open work, what is due next and its tools. Counts follow the viewer's access. */
export default function DepartmentOverviewPage() {
  const { user } = useAuth();
  const space = useDepartmentSpace();
  const [taskId, setTaskId] = useTaskParam();
  const departmentId = space?.id;
  const inSpace = space !== null;
  const canTasks = inSpace && hasPermission(user, 'TASK_VIEW');
  const canTickets = inSpace && hasPermission(user, 'TICKET_VIEW');
  const canProjects = inSpace && hasPermission(user, 'PROJECT_VIEW');
  const canTeam = inSpace && hasPermission(user, 'TEAM_VIEW');

  const next = useTasks({ departmentId, status: ACTIVE_STATUSES, sort: 'due,asc', size: 8 }, canTasks);
  const overdue = useTasks({ departmentId, due: 'OVERDUE', size: 1 }, canTasks);
  const tickets = useTickets({ departmentId, status: OPEN_TICKET_STATUSES, size: 1 }, canTickets);
  const projects = useProjects({ departmentId, status: ['PLANNING', 'ACTIVE', 'ON_HOLD'], size: 1 }, canProjects);
  const people = useTeamDirectory({ departmentId, status: 'ACTIVE', size: 1 }, canTeam);
  const renewals = useTools({ departmentId, renewalWithinDays: 30, size: 1 }, inSpace);

  if (!space) return null;
  const { code } = space;
  const overdueCount = overdue.data?.totalElements;

  return (
    <div className="space-y-6">
      <PageHeader title="Overview" description="The department's work you have access to, and what is due next." />
      <KpiGrid className="xl:grid-cols-3">
        {canTasks && <KpiCard label="Open tasks" icon={ClipboardList} value={next.data?.totalElements} loading={next.isPending} to={spacePath(code, 'tasks')} />}
        {canTasks && <KpiCard label="Overdue tasks" icon={AlarmClock} value={overdueCount} critical={Boolean(overdueCount)} loading={overdue.isPending} to={spacePath(code, 'tasks')} />}
        {canTickets && <KpiCard label="Open tickets" icon={LifeBuoy} value={tickets.data?.totalElements} loading={tickets.isPending} to={spacePath(code, 'tickets')} />}
        {canProjects && <KpiCard label="Projects in flight" icon={FolderKanban} value={projects.data?.totalElements} loading={projects.isPending} to={spacePath(code, 'projects')} />}
        {canTeam && <KpiCard label="People" icon={Users} value={people.data?.totalElements} loading={people.isPending} to={spacePath(code, 'team')} />}
        <KpiCard label="Tools renewing in 30 days" icon={KeyRound} value={renewals.data?.totalElements} loading={renewals.isPending} to={spacePath(code, 'tools')} />
      </KpiGrid>

      {space.tools.length > 0 && (
        <section aria-label="Department tools" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {space.tools.map((tool) => {
            const Icon = moduleIcon(tool.icon);
            return (
              <Link key={tool.key} to={toolPath(tool.key)} className="rounded-xl focus-visible:ring-[3px] focus-visible:ring-ring/40 focus-visible:outline-none">
                <Card className="flex h-full items-start gap-3 p-4 transition-colors hover:border-primary/40">
                  <Icon className="mt-0.5 size-5 shrink-0 text-primary" aria-hidden />
                  <span className="min-w-0">
                    <span className="block font-medium">{tool.name}</span>
                    <span className="block text-sm text-muted-foreground">{tool.description}</span>
                  </span>
                </Card>
              </Link>
            );
          })}
        </section>
      )}

      {canTasks && (
        <Panel title="Due next" action={<PanelLink to={spacePath(code, 'tasks')}>All tasks</PanelLink>}>
          {next.isPending ? (
            <div className="space-y-3 p-4" role="status" aria-label="Loading tasks">
              {Array.from({ length: 4 }, (_, i) => (
                <Skeleton key={i} className="h-12" />
              ))}
            </div>
          ) : next.isError ? (
            <ErrorState error={next.error} title="Couldn't load tasks" onRetry={() => void next.refetch()} />
          ) : next.data.content.length === 0 ? (
            <EmptyState icon={CircleCheck} title="No open tasks" />
          ) : (
            <TaskTable tasks={next.data.content} onOpen={(t) => setTaskId(t.id)} />
          )}
        </Panel>
      )}
      <TaskDrawer taskId={taskId} onClose={() => setTaskId(null)} />
    </div>
  );
}
