import { Ban } from 'lucide-react';
import { Suspense } from 'react';
import { Link, Outlet, useParams } from 'react-router';

import { EmptyState } from '@/components/common/EmptyState';
import { ErrorState } from '@/components/common/ErrorState';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Skeleton } from '@/components/ui/skeleton';

import { DEPARTMENT_SECTIONS } from './space-config';
import { DepartmentSpaceContext, useDepartmentSpaces } from './spaces';

/** Wraps every page of a department section (/departments/:code/*): the shared pages, limited to that department. */
export function DepartmentSpaceLayout() {
  const code = (useParams().code ?? '').toUpperCase();
  const spaces = useDepartmentSpaces();

  if (spaces.isPending) return <Skeleton className="h-96 rounded-xl" role="status" aria-label="Loading the department" />;
  if (spaces.isError) return <ErrorState error={spaces.error} title="Couldn't load this department" onRetry={() => void spaces.refetch()} />;

  const space = DEPARTMENT_SECTIONS.some((s) => s.code === code) ? spaces.data.find((s) => s.code === code) : undefined;
  if (!space) {
    return (
      <Card>
        <EmptyState
          icon={Ban}
          title="This department isn't available to you"
          description="You can open the departments you belong to or manage."
          action={
            <Button asChild variant="outline">
              <Link to="/dashboard">Back to dashboard</Link>
            </Button>
          }
        />
      </Card>
    );
  }

  return (
    <DepartmentSpaceContext.Provider value={space}>
      {/* A new department starts its pages afresh, so filters don't carry over. */}
      <div key={space.code} className="space-y-4">
        <p className="text-sm font-semibold text-primary">{space.name}</p>
        <Suspense fallback={<Skeleton className="h-96 rounded-xl" aria-label="Loading" />}>
          <Outlet />
        </Suspense>
      </div>
    </DepartmentSpaceContext.Provider>
  );
}
