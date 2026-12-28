import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import type { AttachmentFile } from '@/components/common/AttachmentList';
import { api } from '@/lib/api/client';
import { downloadFile } from '@/lib/api/download';
import { cleanParams, type PageResponse, type UserSummary } from '@/lib/api/types';

/** The server lets POC_VIEW holders read, POC_EDIT holders change, and only a Super Admin manage access. */
const BASE = '/poc-directory';

/** Mirrors com.teamops.poc.entity.PocType. */
export const POC_TYPES = [
  'ACCOUNT_MANAGER',
  'RELATIONSHIP_MANAGER',
  'SALES_CONTACT',
  'TECHNICAL_SUPPORT',
  'BILLING_CONTACT',
  'RENEWAL_CONTACT',
  'ESCALATION_CONTACT',
  'SENIOR_MANAGER',
  'OTHER',
] as const;
export type PocType = (typeof POC_TYPES)[number];

export const POC_TYPE_LABELS: Record<PocType, string> = {
  ACCOUNT_MANAGER: 'Account Manager',
  RELATIONSHIP_MANAGER: 'Relationship Manager',
  SALES_CONTACT: 'Sales Contact',
  TECHNICAL_SUPPORT: 'Technical Support',
  BILLING_CONTACT: 'Billing Contact',
  RENEWAL_CONTACT: 'Renewal Contact',
  ESCALATION_CONTACT: 'Escalation Contact',
  SENIOR_MANAGER: 'Senior Manager',
  OTHER: 'Other',
};

/** Mirrors PocDtos.ContactDto. */
export interface PocContact {
  id: number;
  companyName: string;
  serviceName: string | null;
  category: string | null;
  accountId: string | null;
  fullName: string;
  designation: string | null;
  pocType: PocType;
  email: string | null;
  alternateEmail: string | null;
  phone: string | null;
  alternatePhone: string | null;
  country: string | null;
  address: string | null;
  notes: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** Mirrors PocDtos.SaveContact. */
export type SavePocInput = Omit<PocContact, 'id' | 'version' | 'createdAt' | 'updatedAt'> & { version?: number };

/** Mirrors PocDtos.AttachmentDto. */
export interface PocAttachment extends AttachmentFile {
  contentType: string;
}

/** Mirrors PocDtos.OptionsDto: what is already used, so names are spelled the same way. */
export interface PocOptions {
  companies: string[];
  categories: string[];
}

export type AccessLevel = 'NONE' | 'VIEW' | 'EDIT';

/** Mirrors PocDtos.AccessEntry. `inherited` comes from the person's role or department and can't be taken away here. */
export interface AccessEntry {
  user: UserSummary;
  level: AccessLevel;
  inherited: AccessLevel;
  superAdmin: boolean;
}

export interface PocQuery {
  page?: number;
  size?: number;
  sort?: string;
  search?: string;
  category?: string;
  pocType?: PocType;
}

export const pocKeys = {
  all: ['poc-directory'] as const,
  list: (query: PocQuery) => [...pocKeys.all, 'list', query] as const,
  options: () => [...pocKeys.all, 'options'] as const,
  contact: (id: number) => [...pocKeys.all, 'detail', id] as const,
  attachments: (id: number) => [...pocKeys.all, 'attachments', id] as const,
  /** Outside `all`: a file never changes, so edits don't download it again. */
  image: (id: number, fileId: number) => ['poc-image', id, fileId] as const,
  access: () => [...pocKeys.all, 'access'] as const,
};

function useInvalidatePoc() {
  const queryClient = useQueryClient();
  return () => void queryClient.invalidateQueries({ queryKey: pocKeys.all });
}

export function usePocContacts(query: PocQuery) {
  return useQuery({
    queryKey: pocKeys.list(query),
    queryFn: async () => (await api.get<PageResponse<PocContact>>(BASE, { params: cleanParams(query) })).data,
    placeholderData: keepPreviousData,
  });
}

export function usePocOptions() {
  return useQuery({ queryKey: pocKeys.options(), queryFn: async () => (await api.get<PocOptions>(`${BASE}/options`)).data });
}

export function usePocContact(id: number) {
  return useQuery({ queryKey: pocKeys.contact(id), queryFn: async () => (await api.get<PocContact>(`${BASE}/${id}`)).data });
}

export function useSavePoc(id: number | null) {
  const queryClient = useQueryClient();
  const invalidate = useInvalidatePoc();
  return useMutation({
    mutationFn: async (input: SavePocInput) =>
      id === null ? (await api.post<PocContact>(BASE, input)).data : (await api.put<PocContact>(`${BASE}/${id}`, input)).data,
    onSuccess: (saved) => {
      queryClient.setQueryData(pocKeys.contact(saved.id), saved);
      invalidate();
    },
  });
}

export function useDeletePoc() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) => {
      await api.delete(`${BASE}/${id}`);
    },
    // The open drawer closes next; refetching the deleted contact meanwhile would only answer 404.
    onSuccess: (_, id) => queryClient.invalidateQueries({ queryKey: pocKeys.all, predicate: (q) => q.queryKey[2] !== id }),
  });
}

// --- attachments ------------------------------------------------------------------------------------------------

export function usePocAttachments(id: number) {
  return useQuery({ queryKey: pocKeys.attachments(id), queryFn: async () => (await api.get<PocAttachment[]>(`${BASE}/${id}/attachments`)).data });
}

export async function uploadPocAttachment(id: number, file: File): Promise<PocAttachment[]> {
  const form = new FormData();
  form.append('file', file);
  return (await api.post<PocAttachment[]>(`${BASE}/${id}/attachments`, form)).data;
}

export function useChangePocAttachments(id: number) {
  const queryClient = useQueryClient();
  const replace = (files: PocAttachment[]) => queryClient.setQueryData(pocKeys.attachments(id), files);
  const upload = useMutation({ mutationFn: (file: File) => uploadPocAttachment(id, file), onSuccess: replace });
  const remove = useMutation({
    mutationFn: async (fileId: number) => (await api.delete<PocAttachment[]>(`${BASE}/${id}/attachments/${fileId}`)).data,
    onSuccess: replace,
  });
  return { upload, remove };
}

export function downloadPocAttachment(id: number, file: AttachmentFile): Promise<void> {
  return downloadFile(`${BASE}/${id}/attachments/${file.fileId}`, file.fileName);
}

/** An image attachment as a blob, fetched with the login token (an <img> URL could not carry it). */
export function usePocImage(id: number, fileId: number) {
  return useQuery({
    queryKey: pocKeys.image(id, fileId),
    queryFn: async () => (await api.get<Blob>(`${BASE}/${id}/attachments/${fileId}`, { responseType: 'blob' })).data,
    staleTime: Infinity,
    retry: false,
  });
}

// --- access (Super Admin) ---------------------------------------------------------------------------------------

export function usePocAccess() {
  return useQuery({ queryKey: pocKeys.access(), queryFn: async () => (await api.get<AccessEntry[]>(`${BASE}/access`)).data });
}

export function useSetPocAccess() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ userId, level }: { userId: number; level: AccessLevel }) =>
      (await api.put<AccessEntry>(`${BASE}/access/${userId}`, { level })).data,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: pocKeys.access() });
      void queryClient.invalidateQueries({ queryKey: ['users'] });
    },
  });
}
