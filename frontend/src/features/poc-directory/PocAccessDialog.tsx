import { ShieldCheck } from 'lucide-react';
import { useState } from 'react';
import { toast } from 'sonner';

import { ErrorState } from '@/components/common/ErrorState';
import { FormField } from '@/components/common/FormField';
import { UserAvatar } from '@/components/common/UserAvatar';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Select } from '@/components/ui/select';
import { Skeleton } from '@/components/ui/skeleton';
import { PeoplePicker, type PickedPerson } from '@/features/finance/PeoplePicker';
import { errorMessage } from '@/lib/api/errors';

import { usePocAccess, useSetPocAccess, type AccessEntry, type AccessLevel } from './api';

const LEVELS: AccessLevel[] = ['NONE', 'VIEW', 'EDIT'];
const LEVEL_LABELS: Record<AccessLevel, string> = { NONE: 'No access', VIEW: 'Can view', EDIT: 'Can view and edit' };

/** The Super Admin chooses who may view or edit the directory. Changes save at once and apply on the next request. */
export function PocAccessDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-xl">{open && <AccessBody />}</DialogContent>
    </Dialog>
  );
}

function AccessBody() {
  const access = usePocAccess();
  const setAccess = useSetPocAccess();
  const [people, setPeople] = useState<PickedPerson[]>([]);
  const [level, setLevel] = useState<AccessLevel>('VIEW');

  async function change(userId: number, name: string, next: AccessLevel): Promise<boolean> {
    try {
      await setAccess.mutateAsync({ userId, level: next });
      toast.success(`${name}: ${LEVEL_LABELS[next].toLowerCase()}`);
      return true;
    } catch (error) {
      toast.error(errorMessage(error));
      return false;
    }
  }

  async function give() {
    const person = people[0];
    if (person && (await change(person.id, person.fullName, level))) setPeople([]);
  }

  return (
    <>
      <DialogHeader>
        <DialogTitle>Manage access</DialogTitle>
        <DialogDescription>Only Super Admins see the POC Directory unless you give someone access here. You can change or remove it at any time.</DialogDescription>
      </DialogHeader>
      <DialogBody className="space-y-6">
        <section aria-label="Give access" className="space-y-3 rounded-lg border p-4">
          <FormField id="poc-access-person" label="Give access to">
            <PeoplePicker id="poc-access-person" value={people} onChange={setPeople} />
          </FormField>
          <div className="flex items-end gap-3">
            <FormField id="poc-access-level" label="They" className="flex-1">
              <Select id="poc-access-level" value={level} onChange={(e) => setLevel(e.target.value as AccessLevel)}>
                {LEVELS.filter((l) => l !== 'NONE').map((l) => (
                  <option key={l} value={l}>
                    {LEVEL_LABELS[l]}
                  </option>
                ))}
              </Select>
            </FormField>
            <Button disabled={people.length === 0 || setAccess.isPending} onClick={() => void give()}>
              Give access
            </Button>
          </div>
        </section>
        <section aria-label="People with access" className="space-y-3">
          <h3 className="text-sm font-medium">People with access</h3>
          {access.isPending ? (
            <Skeleton className="h-32" role="status" aria-label="Loading access" />
          ) : access.isError ? (
            <ErrorState error={access.error} title="Couldn't load who has access" onRetry={() => void access.refetch()} />
          ) : (
            <ul className="divide-y rounded-lg border">
              {access.data.map((entry) => (
                <AccessRow key={entry.user.id} entry={entry} disabled={setAccess.isPending} onChange={(next) => void change(entry.user.id, entry.user.fullName, next)} />
              ))}
            </ul>
          )}
        </section>
      </DialogBody>
    </>
  );
}

function AccessRow({ entry, disabled, onChange }: { entry: AccessEntry; disabled: boolean; onChange: (level: AccessLevel) => void }) {
  const { user, level, inherited, superAdmin } = entry;
  // A role or department can give access too; that part is changed in Settings, not here.
  const choices = LEVELS.slice(LEVELS.indexOf(inherited));
  return (
    <li className="flex items-center gap-3 px-3 py-2.5">
      <UserAvatar name={user.fullName} user={user} size="sm" />
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-medium">{user.fullName}</p>
        <p className="truncate text-xs text-muted-foreground">{!superAdmin && inherited !== 'NONE' ? `${LEVEL_LABELS[inherited]} through their role or department` : (user.jobTitle ?? user.email)}</p>
      </div>
      {superAdmin ? (
        <Badge tone="primary">
          <ShieldCheck aria-hidden />
          Super Admin
        </Badge>
      ) : (
        <Select aria-label={`Access for ${user.fullName}`} className="w-44" value={level} disabled={disabled || choices.length === 1} onChange={(e) => onChange(e.target.value as AccessLevel)}>
          {choices.map((l) => (
            <option key={l} value={l}>
              {LEVEL_LABELS[l]}
            </option>
          ))}
        </Select>
      )}
    </li>
  );
}
