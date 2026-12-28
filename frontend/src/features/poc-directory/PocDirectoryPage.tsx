import { ContactRound, Plus, ShieldCheck } from 'lucide-react';
import { useState } from 'react';

import { EmptyState } from '@/components/common/EmptyState';
import { ErrorState } from '@/components/common/ErrorState';
import { PageHeader } from '@/components/common/PageHeader';
import { Pagination } from '@/components/common/Pagination';
import { SearchInput } from '@/components/common/SearchInput';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Select } from '@/components/ui/select';
import { Skeleton } from '@/components/ui/skeleton';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { hasPermission, isSuperAdmin } from '@/features/auth/permissions';
import { useAuth } from '@/features/auth/use-auth';
import { useDebouncedValue } from '@/lib/use-debounced-value';
import { useIdParam } from '@/lib/use-id-param';
import { useInitialSearch } from '@/lib/use-initial-search';
import { cn } from '@/lib/utils';

import { POC_TYPE_LABELS, POC_TYPES, usePocContacts, usePocOptions, type PocContact, type PocType } from './api';
import { PocAccessDialog } from './PocAccessDialog';
import { PocFormDialog } from './PocFormDialog';
import { EmailLink, PhoneLink, PocSheet } from './PocSheet';

const SORTS = [
  { value: 'company,asc', label: 'Company' },
  { value: 'name,asc', label: 'Contact name' },
  { value: 'category,asc', label: 'Category' },
  { value: 'type,asc', label: 'POC type' },
  { value: 'updated,desc', label: 'Recently updated' },
];

/**
 * Who to reach at every service provider. Super Admins only, until they give someone view or edit access with "Manage
 * access" (POC_VIEW, POC_EDIT; the server enforces both). Opens a contact from ?contact=12.
 */
export default function PocDirectoryPage() {
  const { user } = useAuth();
  const canEdit = hasPermission(user, 'POC_EDIT');
  const [openId, setOpenId] = useIdParam('contact');
  const [adding, setAdding] = useState(false);
  const [managing, setManaging] = useState(false);
  const [search, setSearch] = useState(useInitialSearch());
  const [category, setCategory] = useState('');
  const [pocType, setPocType] = useState<PocType | ''>('');
  const [sort, setSort] = useState(SORTS[0]!.value);
  const [page, setPage] = useState(0);
  const debounced = useDebouncedValue(search.trim());
  const options = usePocOptions();
  const contacts = usePocContacts({ search: debounced, category: category || undefined, pocType: pocType || undefined, sort, page, size: 25 });
  const filtered = Boolean(debounced || category || pocType);

  function filter<T>(setter: (value: T) => void) {
    return (value: T) => {
      setter(value);
      setPage(0);
    };
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title="POC Directory"
        description="Who to reach at every service provider: account managers, support, billing and escalation contacts."
        actions={
          <>
            {isSuperAdmin(user) && (
              <Button variant="outline" onClick={() => setManaging(true)}>
                <ShieldCheck aria-hidden />
                Manage access
              </Button>
            )}
            {canEdit && (
              <Button onClick={() => setAdding(true)}>
                <Plus aria-hidden />
                New contact
              </Button>
            )}
          </>
        }
      />
      <Card>
        <div className="flex flex-col gap-3 border-b px-6 py-4 sm:flex-row sm:flex-wrap sm:items-center sm:*:w-auto! sm:*:min-w-40 sm:[&>*:first-child]:min-w-64 sm:[&>*:first-child]:flex-1">
          <SearchInput placeholder="Search company, service, person, email, phone or account ID" aria-label="Search contacts" value={search} onChange={(e) => filter(setSearch)(e.target.value)} />
          <Select aria-label="Category" value={category} onChange={(e) => filter(setCategory)(e.target.value)}>
            <option value="">All categories</option>
            {options.data?.categories.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </Select>
          <Select aria-label="POC type" value={pocType} onChange={(e) => filter(setPocType)(e.target.value as PocType | '')}>
            <option value="">All POC types</option>
            {POC_TYPES.map((t) => (
              <option key={t} value={t}>
                {POC_TYPE_LABELS[t]}
              </option>
            ))}
          </Select>
          <Select aria-label="Sort contacts" value={sort} onChange={(e) => filter(setSort)(e.target.value)}>
            {SORTS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </Select>
        </div>
        {contacts.isPending ? (
          <div className="space-y-3 p-4" role="status" aria-label="Loading contacts">
            {Array.from({ length: 5 }, (_, i) => (
              <Skeleton key={i} className="h-12" />
            ))}
          </div>
        ) : contacts.isError ? (
          <ErrorState error={contacts.error} title="Couldn't load the contacts" onRetry={() => void contacts.refetch()} />
        ) : contacts.data.content.length === 0 ? (
          <EmptyState
            icon={ContactRound}
            title={filtered ? 'No contacts match these filters' : 'No contacts yet'}
            description={!filtered && canEdit ? 'Add the people you call at your service providers.' : undefined}
          />
        ) : (
          <>
            <ContactsTable contacts={contacts.data.content} onOpen={setOpenId} dimmed={contacts.isPlaceholderData} />
            <Pagination {...contacts.data} onPageChange={setPage} />
          </>
        )}
      </Card>
      <PocSheet contactId={openId} canEdit={canEdit} onClose={() => setOpenId(null)} />
      {canEdit && <PocFormDialog open={adding} onOpenChange={setAdding} onSaved={setOpenId} />}
      {isSuperAdmin(user) && <PocAccessDialog open={managing} onOpenChange={setManaging} />}
    </div>
  );
}

function ContactsTable({ contacts, onOpen, dimmed }: { contacts: PocContact[]; onOpen: (id: number) => void; dimmed: boolean }) {
  const none = <span className="text-muted-foreground">—</span>;
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>Contact</TableHead>
          <TableHead>Company</TableHead>
          <TableHead>Category</TableHead>
          <TableHead>POC type</TableHead>
          <TableHead>Email</TableHead>
          <TableHead>Phone</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody className={cn(dimmed && 'opacity-60')}>
        {contacts.map((c) => (
          <TableRow key={c.id}>
            <TableCell className="max-w-56">
              <button type="button" className="block max-w-full truncate text-left font-medium hover:underline" onClick={() => onOpen(c.id)}>
                {c.fullName}
              </button>
              <span className="block truncate text-xs text-muted-foreground">{c.designation}</span>
            </TableCell>
            <TableCell className="max-w-56 text-sm">
              <span className="block truncate">{c.companyName}</span>
              <span className="block truncate text-xs text-muted-foreground">{c.serviceName}</span>
            </TableCell>
            <TableCell className="text-sm">{c.category ?? none}</TableCell>
            <TableCell>
              <Badge>{POC_TYPE_LABELS[c.pocType]}</Badge>
            </TableCell>
            <TableCell className="max-w-56 text-sm">{c.email ? <EmailLink value={c.email} /> : none}</TableCell>
            <TableCell className="text-sm">{c.phone ? <PhoneLink value={c.phone} /> : none}</TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}
