import { useMutation, useQuery, useQueryClient, type QueryKey } from '@tanstack/react-query';

import { api } from '@/lib/api/client';
import { downloadFile } from '@/lib/api/download';
import type { UserSummary } from '@/lib/api/types';

/** Mirrors MarketingDtos.Period. */
export interface MarketingPeriod {
  month: number;
  year: number;
  label: string;
}

/** Mirrors MarketingDtos.MarketingContext: everything the filter bar needs, resolved by the server. */
export interface MarketingContext {
  /** Business "today" (APP_TIME_ZONE), never the browser clock. */
  today: string;
  currentPeriod: MarketingPeriod;
  years: number[];
  owners: UserSummary[];
  behindThresholdPct: number;
}

export type ProviderCategory = 'SEO_RANKINGS' | 'EMAIL_CAMPAIGNS' | 'PAID_CAMPAIGNS' | 'ANALYTICS' | 'LEADS';

/** Mirrors MarketingDataProvider.ProviderInfo. */
export interface ProviderInfo {
  code: string;
  name: string;
  category: ProviderCategory;
  automated: boolean;
  connected: boolean;
  description: string;
  planned: string[];
}

/** Shared rule outputs the marketing modules send (computed server-side, never stored). */
export type RankingStatus = 'TOP_10' | 'RANKING' | 'NOT_RANKED';
export type RankingMovement = 'IMPROVED' | 'DECLINED' | 'UNCHANGED' | 'NEW';
export interface RankingChange {
  value: number | null;
  movement: RankingMovement;
}
export type TargetStatus = 'ACHIEVED' | 'IN_PROGRESS' | 'BEHIND';

/** Mirrors com.teamops.common.csv.CsvColumn. */
export interface CsvColumn {
  name: string;
  required: boolean;
  description: string;
  example: string | null;
  /** Other header names accepted for the column (e.g. "Work Email"). */
  aliases?: string[];
}

/**
 * Mirrors ImportDtos.ImportOption: a choice made once for the whole file, sent as `option.<key>`. `choices` lists the
 * values of a CHOICE option; `defaultValue` applies when nothing is chosen.
 */
export interface ImportOption {
  key: string;
  label: string;
  kind: 'TEXT' | 'DATE' | 'CHOICE';
  required: boolean;
  description: string;
  defaultValue: string | null;
  choices: { value: string; label: string }[];
}

/** Mirrors ImportDtos.ImportDefinition. */
export interface ImportDefinition {
  type: string;
  label: string;
  description: string;
  columns: CsvColumn[];
  maxRows: number;
  /** Absent from older servers' responses. */
  options?: ImportOption[];
}

export interface CellError {
  /** null when the problem concerns the whole row (e.g. a duplicate). */
  column: string | null;
  message: string;
}

export interface PreviewRow {
  line: number;
  values: Record<string, string>;
  errors: CellError[];
  /** The sheet of a workbook with several sheets. */
  sheet?: string | null;
}

/** Mirrors ImportDtos.ImportPreview. Nothing has been saved yet. */
export interface ImportPreview {
  type: string;
  fileName: string;
  checksum: string;
  columns: string[];
  unknownColumns: string[];
  totalRows: number;
  validCount: number;
  invalidCount: number;
  validRows: PreviewRow[];
  invalidRows: PreviewRow[];
  /** The workbook sheets read, and those with none of the import's columns. Empty for a CSV. */
  sheets?: string[];
  ignoredSheets?: string[];
}

/** Mirrors ImportDtos.ResultFile: returned once with the commit (e.g. temporary passwords) and never stored. */
export interface ResultFile {
  fileName: string;
  content: string;
}

export interface ImportResult {
  type: string;
  imported: number;
  skipped: number;
  resultFile: ResultFile | null;
}

/** Where an import's endpoints live and which caches its commit refreshes. */
export interface ImportEndpoint {
  /** e.g. `/marketing/imports/keywords`; /template, /preview and /commit are appended. */
  path: (type: string) => string;
  invalidate: readonly QueryKey[];
}

export const marketingKeys = {
  all: ['marketing'] as const,
  context: () => [...marketingKeys.all, 'context'] as const,
  integrations: () => [...marketingKeys.all, 'integrations'] as const,
  imports: () => [...marketingKeys.all, 'imports'] as const,
};

export function useMarketingContext(enabled = true) {
  return useQuery({
    queryKey: marketingKeys.context(),
    queryFn: async () => (await api.get<MarketingContext>('/marketing/context')).data,
    staleTime: 5 * 60_000,
    enabled,
  });
}

export function useMarketingIntegrations() {
  return useQuery({
    queryKey: marketingKeys.integrations(),
    queryFn: async () => (await api.get<{ providers: ProviderInfo[] }>('/marketing/integrations')).data.providers,
    staleTime: 5 * 60_000,
  });
}

/** Imports the viewer may run (each needs its module's edit permission). */
export function useImportDefinitions(enabled = true) {
  return useQuery({
    queryKey: marketingKeys.imports(),
    queryFn: async () => (await api.get<ImportDefinition[]>('/marketing/imports')).data,
    staleTime: 5 * 60_000,
    enabled,
  });
}

/**
 * Marketing imports: every marketing figure may change, and so may celebrations and the calendar (employees and
 * important days import here too).
 */
export const MARKETING_IMPORTS: ImportEndpoint = {
  path: (type) => `/marketing/imports/${type}`,
  invalidate: [marketingKeys.all, ['celebrations'], ['calendar']],
};

/** The import's chosen options, by key. */
export type ImportOptionValues = Record<string, string>;

function fileForm(file: File, options: ImportOptionValues = {}): FormData {
  const form = new FormData();
  form.append('file', file);
  Object.entries(options).forEach(([key, value]) => {
    if (value) form.append(`option.${key}`, value);
  });
  return form;
}

export function usePreviewImport(type: string, endpoint: ImportEndpoint = MARKETING_IMPORTS) {
  return useMutation({
    mutationFn: async ({ file, options }: { file: File; options?: ImportOptionValues }) =>
      (await api.post<ImportPreview>(`${endpoint.path(type)}/preview`, fileForm(file, options))).data,
  });
}

/** Commits the previewed file and refreshes the caches the endpoint names. */
export function useCommitImport(type: string, endpoint: ImportEndpoint = MARKETING_IMPORTS) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ file, checksum, skipInvalid, options }: { file: File; checksum: string; skipInvalid: boolean; options?: ImportOptionValues }) =>
      (
        await api.post<ImportResult>(`${endpoint.path(type)}/commit`, fileForm(file, options), {
          params: { checksum, skipInvalid },
        })
      ).data,
    onSuccess: () => {
      endpoint.invalidate.forEach((queryKey) => void queryClient.invalidateQueries({ queryKey }));
    },
  });
}

export function downloadImportTemplate(type: string, endpoint: ImportEndpoint = MARKETING_IMPORTS): Promise<void> {
  return downloadFile(`${endpoint.path(type)}/template`, `${type}-template.csv`);
}
