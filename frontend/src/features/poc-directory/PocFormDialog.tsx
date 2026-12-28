import { zodResolver } from '@hookform/resolvers/zod';
import { LoaderCircle, Paperclip, Trash2, X } from 'lucide-react';
import { useRef, useState, type ComponentProps, type ReactNode } from 'react';
import { useForm } from 'react-hook-form';
import { toast } from 'sonner';

import { FormBanner, FormField } from '@/components/common/FormField';
import { Button } from '@/components/ui/button';
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { Textarea } from '@/components/ui/textarea';
import { toastDeleted } from '@/features/recycle-bin/undo-toast';
import { errorMessage } from '@/lib/api/errors';
import { applyServerErrors } from '@/lib/api/form-errors';
import { formatBytes } from '@/lib/format';
import { ACCEPTED_UPLOADS } from '@/lib/uploads';

import { POC_TYPE_LABELS, POC_TYPES, uploadPocAttachment, useDeletePoc, usePocOptions, useSavePoc, type PocContact, type PocType } from './api';
import { pocSchema, type PocValues } from './poc-schema';

/** Mirrors PocDirectoryService.MAX_ATTACHMENTS. */
const MAX_ATTACHMENTS = 20;

const FIELDS = [
  'companyName',
  'serviceName',
  'category',
  'accountId',
  'fullName',
  'designation',
  'pocType',
  'email',
  'alternateEmail',
  'phone',
  'alternatePhone',
  'country',
  'address',
  'notes',
] as const;

interface PocFormProps {
  /** Edit this contact; add a new one when absent. */
  contact?: PocContact;
  onSaved?: (id: number) => void;
  onDeleted?: () => void;
}

export function PocFormDialog({ open, onOpenChange, ...props }: PocFormProps & { open: boolean; onOpenChange: (open: boolean) => void }) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-3xl">{open && <PocForm {...props} onDone={() => onOpenChange(false)} />}</DialogContent>
    </Dialog>
  );
}

function PocForm({ contact, onSaved, onDeleted, onDone }: PocFormProps & { onDone: () => void }) {
  const save = useSavePoc(contact?.id ?? null);
  const remove = useDeletePoc();
  const options = usePocOptions();
  const [banner, setBanner] = useState<string | null>(null);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [files, setFiles] = useState<File[]>([]);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<PocValues>({
    resolver: zodResolver(pocSchema),
    defaultValues: Object.fromEntries(FIELDS.map((f) => [f, contact?.[f] ?? ''])) as PocValues,
  });

  const onSubmit = handleSubmit(async (values) => {
    setBanner(null);
    const optional = (value: string) => value || null;
    let saved: PocContact;
    try {
      saved = await save.mutateAsync({
        version: contact?.version,
        companyName: values.companyName,
        serviceName: optional(values.serviceName),
        category: optional(values.category),
        accountId: optional(values.accountId),
        fullName: values.fullName,
        designation: optional(values.designation),
        pocType: values.pocType as PocType,
        email: optional(values.email),
        alternateEmail: optional(values.alternateEmail),
        phone: optional(values.phone),
        alternatePhone: optional(values.alternatePhone),
        country: optional(values.country),
        address: optional(values.address),
        notes: optional(values.notes),
      });
    } catch (error) {
      setBanner(applyServerErrors(error, setError, FIELDS));
      return;
    }
    // The contact exists now, so a file that fails is reported and can be added again from the contact.
    for (const file of files) {
      try {
        await uploadPocAttachment(saved.id, file);
      } catch (error) {
        toast.error(`${file.name} was not attached: ${errorMessage(error)}`);
      }
    }
    toast.success(contact ? 'Contact updated' : `${saved.fullName} added`);
    onDone();
    onSaved?.(saved.id);
  });

  async function onDelete() {
    if (!contact) return;
    try {
      await remove.mutateAsync(contact.id);
      toastDeleted('Contact deleted', 'POINT_OF_CONTACT', contact.id);
      onDone();
      onDeleted?.();
    } catch (error) {
      setConfirmingDelete(false);
      setBanner(errorMessage(error));
    }
  }

  const input = (name: (typeof FIELDS)[number], label: string, props: ComponentProps<'input'> = {}) => (
    <FormField id={`poc-${name}`} label={label} required={props.required} error={errors[name]?.message}>
      <Input id={`poc-${name}`} {...props} required={undefined} aria-invalid={errors[name] ? true : undefined} {...register(name)} />
    </FormField>
  );

  return (
    <form onSubmit={onSubmit} noValidate className="flex min-h-0 flex-1 flex-col">
      <DialogHeader>
        <DialogTitle>{contact ? `Edit ${contact.fullName}` : 'New contact'}</DialogTitle>
        <DialogDescription>Who to reach at a service provider, and for what.</DialogDescription>
      </DialogHeader>
      <DialogBody className="space-y-6">
        <FormBanner message={banner} />
        <Group title="Service provider">
          {input('companyName', 'Service provider / company name', { required: true, list: 'poc-companies' })}
          {input('serviceName', 'Tool / item / service name')}
          {input('category', 'Category', { list: 'poc-categories', placeholder: 'e.g. Software, Internet, Hardware' })}
          {input('accountId', 'Customer / account ID')}
          <datalist id="poc-companies">
            {options.data?.companies.map((c) => (
              <option key={c} value={c} />
            ))}
          </datalist>
          <datalist id="poc-categories">
            {options.data?.categories.map((c) => (
              <option key={c} value={c} />
            ))}
          </datalist>
        </Group>
        <Group title="Contact person">
          {input('fullName', 'Full name', { required: true })}
          {input('designation', 'Designation')}
          <FormField id="poc-pocType" label="POC type" required error={errors.pocType?.message}>
            <Select id="poc-pocType" aria-invalid={errors.pocType ? true : undefined} {...register('pocType')}>
              <option value="">Choose a type</option>
              {POC_TYPES.map((t) => (
                <option key={t} value={t}>
                  {POC_TYPE_LABELS[t]}
                </option>
              ))}
            </Select>
          </FormField>
          {input('country', 'Country')}
          {input('email', 'Email address', { type: 'email' })}
          {input('alternateEmail', 'Alternate email address', { type: 'email' })}
          {input('phone', 'Phone number', { type: 'tel' })}
          {input('alternatePhone', 'Alternate phone number', { type: 'tel' })}
          <FormField id="poc-address" label="Address" error={errors.address?.message} className="sm:col-span-2">
            <Textarea id="poc-address" rows={2} aria-invalid={errors.address ? true : undefined} {...register('address')} />
          </FormField>
          <FormField id="poc-notes" label="Notes" error={errors.notes?.message} className="sm:col-span-2">
            <Textarea id="poc-notes" rows={3} aria-invalid={errors.notes ? true : undefined} {...register('notes')} />
          </FormField>
        </Group>
        {/* An existing contact's files are managed in its drawer. */}
        {!contact && <NewFiles files={files} onChange={setFiles} />}
      </DialogBody>
      <DialogFooter>
        {contact && (
          <Button type="button" variant="ghost" className="mr-auto text-destructive" disabled={remove.isPending} onClick={() => (confirmingDelete ? void onDelete() : setConfirmingDelete(true))}>
            <Trash2 aria-hidden />
            {confirmingDelete ? 'Confirm delete' : 'Delete contact'}
          </Button>
        )}
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting && <LoaderCircle className="animate-spin" aria-hidden />}
          {contact ? 'Save changes' : 'Add contact'}
        </Button>
      </DialogFooter>
    </form>
  );
}

function Group({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section aria-label={title} className="space-y-3">
      <h3 className="text-sm font-medium">{title}</h3>
      <div className="grid gap-4 sm:grid-cols-2">{children}</div>
    </section>
  );
}

/** Files chosen for a contact that doesn't exist yet; they are uploaded right after it is saved. */
function NewFiles({ files, onChange }: { files: File[]; onChange: (files: File[]) => void }) {
  const picker = useRef<HTMLInputElement>(null);
  return (
    <section aria-label="Images and attachments" className="space-y-3">
      <h3 className="text-sm font-medium">Images / attachments</h3>
      {files.length > 0 && (
        <ul className="divide-y rounded-lg border">
          {files.map((file, index) => (
            <li key={`${file.name}-${index}`} className="flex items-center gap-3 px-3 py-2 text-sm">
              <span className="min-w-0 flex-1 truncate">{file.name}</span>
              <span className="text-xs text-muted-foreground">{formatBytes(file.size)}</span>
              <Button type="button" variant="ghost" size="icon" className="size-8" aria-label={`Remove ${file.name}`} onClick={() => onChange(files.filter((_, i) => i !== index))}>
                <X />
              </Button>
            </li>
          ))}
        </ul>
      )}
      <input
        ref={picker}
        type="file"
        multiple
        className="hidden"
        data-testid="poc-files"
        accept={ACCEPTED_UPLOADS}
        onChange={(event) => {
          onChange([...files, ...Array.from(event.target.files ?? [])].slice(0, MAX_ATTACHMENTS));
          event.target.value = '';
        }}
      />
      <div className="flex flex-wrap items-center gap-3">
        <Button type="button" variant="outline" size="sm" disabled={files.length >= MAX_ATTACHMENTS} onClick={() => picker.current?.click()}>
          <Paperclip aria-hidden />
          Choose files
        </Button>
        <p className="text-xs text-muted-foreground">Business cards, support plans, contracts. Up to 20 MB each.</p>
      </div>
    </section>
  );
}
