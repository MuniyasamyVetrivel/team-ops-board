import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import type { DepartmentSummary } from '@/features/auth/types';
import { financeKeys, type BillingCycle, type BillingRegion, type Licence, type LicenceStatus, type RenewalDecision, type SaveLicenceInput } from '@/features/finance/api';
import { vendorKeys } from '@/features/vendors/api';
import { api } from '@/lib/api/client';
import { downloadFile } from '@/lib/api/download';
import { cleanParams, serializeParams, type PageResponse } from '@/lib/api/types';

/**
 * Tools & Licences for every department: the Finance Tracker's licences, scoped by the server to the departments the
 * user may see (their own; managers also the ones they manage; Super Admins and finance users all). Everyone adds and
 * edits their own department's tools; managers also delete them and reveal passwords. `canEdit` and `canManage` on each
 * tool and `canCreate` in the context come from the server.
 */
const BASE = '/tools-licences';

/** Mirrors ToolsLicenceService.ToolsContext. `departments` are the ones the user may add tools to. */
export interface ToolsContext {
  today: string;
  baseCurrency: string;
  defaultCurrency: string;
  currencies: string[];
  departments: DepartmentSummary[];
  canCreate: boolean;
  seesAllDepartments: boolean;
  /** False while the server has no TOOLS_SECRET_KEY: passwords can't be saved or shown. */
  passwordsAvailable: boolean;
}

export interface ToolQuery {
  page?: number;
  size?: number;
  sort?: string;
  search?: string;
  departmentId?: number;
  status?: LicenceStatus;
  billingCycle?: BillingCycle;
  billingRegion?: BillingRegion;
  renewalDecision?: RenewalDecision;
  autoRenewal?: boolean;
  renewalWithinDays?: number;
}

export const toolKeys = {
  all: ['tools-licences'] as const,
  context: () => [...toolKeys.all, 'context'] as const,
  list: (query: ToolQuery) => [...toolKeys.all, 'list', query] as const,
  tool: (id: number) => [...toolKeys.all, 'detail', id] as const,
};

/** The same records as the Finance Tracker's licences, so a change refreshes both, and the vendors' linked records. */
function useInvalidateTools() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: toolKeys.all });
    void queryClient.invalidateQueries({ queryKey: financeKeys.all });
    void queryClient.invalidateQueries({ queryKey: [...vendorKeys.vendors()] });
  };
}

export function useToolsContext() {
  return useQuery({
    queryKey: toolKeys.context(),
    queryFn: async () => (await api.get<ToolsContext>(`${BASE}/context`)).data,
    staleTime: 60_000,
  });
}

export function useTools(query: ToolQuery, enabled = true) {
  return useQuery({
    queryKey: toolKeys.list(query),
    queryFn: async () => (await api.get<PageResponse<Licence>>(BASE, { params: cleanParams(query) })).data,
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useToolLicence(id: number | null) {
  return useQuery({
    queryKey: toolKeys.tool(id ?? 0),
    queryFn: async () => (await api.get<Licence>(`${BASE}/${id}`)).data,
    enabled: id !== null,
  });
}

export function useSaveTool(id: number | null) {
  const queryClient = useQueryClient();
  const invalidate = useInvalidateTools();
  return useMutation({
    mutationFn: async (input: SaveLicenceInput) =>
      id === null ? (await api.post<Licence>(BASE, input)).data : (await api.put<Licence>(`${BASE}/${id}`, input)).data,
    onSuccess: (saved) => {
      queryClient.setQueryData(toolKeys.tool(saved.id), saved);
      invalidate();
    },
  });
}

export function useDeleteTool() {
  const invalidate = useInvalidateTools();
  return useMutation({
    mutationFn: async (id: number) => {
      await api.delete(`${BASE}/${id}`);
    },
    onSuccess: invalidate,
  });
}

/** The saved password, for the tool's editors. The server audits every call; the answer is never cached. */
export async function revealToolPassword(id: number): Promise<string> {
  return (await api.post<{ password: string }>(`${BASE}/${id}/password`)).data.password;
}

export function exportTools(query: Omit<ToolQuery, 'page' | 'size' | 'sort'>): Promise<void> {
  const search = serializeParams(cleanParams(query));
  return downloadFile(`${BASE}/export${search ? `?${search}` : ''}`, 'tools-and-licences.csv');
}

/** The page, with ?tool= opening one (renewal reminders link here, so every department lands on its own tools). */
export const TOOLS_PATH = '/tools-licences';

export function toolHref(id: number): string {
  return `${TOOLS_PATH}?tool=${id}`;
}
