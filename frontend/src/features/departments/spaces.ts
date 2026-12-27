import { useQuery } from '@tanstack/react-query';
import { createContext, useContext, useState } from 'react';

import type { DepartmentTool } from '@/features/modules/api';
import { api } from '@/lib/api/client';

/** Mirrors ModuleDtos.DepartmentSpace: a department section the signed-in user has, with the tools they may open there. */
export interface DepartmentSpace {
  id: number;
  name: string;
  code: string;
  tools: DepartmentTool[];
}

/** The user's departments (primary, memberships and managed); every active one for the Super Admin. */
export function useDepartmentSpaces(enabled = true) {
  return useQuery({
    queryKey: ['department-tools', 'spaces'],
    queryFn: async () => (await api.get<DepartmentSpace[]>('/department-spaces')).data,
    enabled,
    staleTime: 5 * 60_000,
  });
}

export const DepartmentSpaceContext = createContext<DepartmentSpace | null>(null);

/** The department section the page is shown in; null on the page's own route. */
export function useDepartmentSpace(): DepartmentSpace | null {
  return useContext(DepartmentSpaceContext);
}

/**
 * The department filter of a list page. In a department section it is fixed to that department and the page leaves out
 * its department picker ({@code space} is set).
 */
export function useDepartmentFilter(initial = '') {
  const space = useDepartmentSpace();
  const [chosen, setDepartmentId] = useState(initial);
  return { space, departmentId: space ? String(space.id) : chosen, setDepartmentId };
}
