import { zodResolver } from '@hookform/resolvers/zod';
import { BriefcaseBusiness, Building, LoaderCircle, Lock, Megaphone, Trash2, User, UserSearch, type LucideIcon } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { toast } from 'sonner';
import { z } from 'zod';

import { FormBanner, FormField } from '@/components/common/FormField';
import { SearchInput } from '@/components/common/SearchInput';
import { Button } from '@/components/ui/button';
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { Skeleton } from '@/components/ui/skeleton';
import { Textarea } from '@/components/ui/textarea';
import { useAuth } from '@/features/auth/use-auth';
import { useDepartments } from '@/features/departments/api';
import { parseLocalDate } from '@/features/tasks/task-meta';
import { toastDeleted } from '@/features/recycle-bin/undo-toast';
import { applyServerErrors } from '@/lib/api/form-errors';
import { errorMessage } from '@/lib/api/errors';
import { useDebouncedValue } from '@/lib/use-debounced-value';
import { cn } from '@/lib/utils';

import { useMarketingContext } from '../api';
import { EMAIL_ENGAGEMENTS, LEAD_FOLLOW_UP_STATUSES, LEAD_STATUSES, LEAD_TYPES, useCreateLead, useDeleteLead, useLeadLinkOptions, useUpdateLead, type Lead, type LeadRecordType, type LeadType, type LinkKind, type LinkOption, type SaveLeadInput } from './api';
import { EMAIL_ENGAGEMENT_LABELS, LEAD_FOLLOW_UP_LABELS, LEAD_RECORD_TYPE_LABELS, LEAD_STATUS_LABELS, LEAD_TYPE_HINTS, LEAD_TYPE_LABELS, LINK_KIND_HINTS, LINK_KIND_LABELS, linkFields } from './lead-meta';
import { LEAD_SOURCE_GROUPS, LEAD_SOURCE_TYPES, linkFits, linkKindFor, SOURCE_FIELD_KEYS, SOURCE_FIELD_META, sourceFieldsFor, sourceLabel, type LeadSourceType, type SourceFieldKey } from './lead-sources';

const SERVER_FIELDS = [
  'leadType',
  'recordType',
  'name',
  'designation',
  'company',
  'email',
  'phone',
  'linkedinUrl',
  'companyWebsite',
  'companyLinkedinUrl',
  'country',
  'location',
  'industry',
  'companySize',
  'companyLocation',
  'sourceType',
  'emailEngagement',
  'leadDate',
  'receivedTime',
  'status',
  'followUpStatus',
  'lastContactedAt',
  'ownerId',
  'departmentId',
  'notes',
  'salesUpdate',
  ...SOURCE_FIELD_KEYS.map((key) => `sourceFields.${key}` as const),
] as const;

/**
 * Form grids: every cell may shrink to its column (a grid item is otherwise as wide as its content), and a select
 * fills its cell instead of growing to its longest option, so nothing in the form overlaps the next field.
 */
const GRID = 'grid gap-x-4 gap-y-4 sm:grid-cols-2 [&>*]:min-w-0';
const FIT = 'min-w-0 sm:min-w-0 [&>select]:w-full sm:[&>select]:w-full [&>select]:truncate';

const LEAD_TYPE_ICONS: Record<LeadType, LucideIcon> = { PROSPECTIVE: UserSearch, PROMOTIONAL_ENQUIRY: Megaphone, JOB_ENQUIRY: BriefcaseBusiness };

const COUNTRIES = ['Australia', 'India', 'New Zealand', 'Singapore', 'United Arab Emirates', 'United Kingdom', 'United States'];

const dayFormat = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric' });

const SOURCE_TYPES = Object.keys(LEAD_SOURCE_TYPES) as [LeadSourceType, ...LeadSourceType[]];

const text = (max: number) => z.string().max(max, `At most ${max} characters`);

/**
 * Mirrors LeadDtos.SaveLead; `today` is the business date (a lead cannot be dated in the future). An individual needs
 * a full name, a company-only lead a company name.
 */
function leadSchema(today: string) {
  return z
    .object({
      leadType: z.enum(['PROSPECTIVE', 'PROMOTIONAL_ENQUIRY', 'JOB_ENQUIRY']),
      recordType: z.enum(['INDIVIDUAL', 'COMPANY']),
      name: text(200),
      designation: text(200),
      company: text(200),
      email: z
        .string()
        .trim()
        .max(255, 'At most 255 characters')
        .refine((v) => v === '' || z.email().safeParse(v).success, 'Enter a valid email address'),
      phone: text(50),
      linkedinUrl: text(500),
      companyWebsite: text(500),
      companyLinkedinUrl: text(500),
      country: text(100),
      location: text(200),
      industry: text(200),
      companySize: text(50),
      companyLocation: text(200),
      sourceType: z.enum(SOURCE_TYPES),
      emailEngagement: z.enum(['', 'OPENED', 'CLICKED']),
      sourceFields: z.object(Object.fromEntries(SOURCE_FIELD_KEYS.map((key) => [key, text(SOURCE_FIELD_META[key].max)])) as Record<SourceFieldKey, z.ZodString>),
      linkId: z.string(),
      leadDate: z
        .string()
        .min(1, 'Date received is required')
        .refine((v) => v === '' || v <= today, 'A lead cannot be dated in the future'),
      receivedTime: z.string(),
      status: z.enum(['NEW', 'CONTACTED', 'QUALIFIED', 'CONVERTED', 'LOST', 'DISQUALIFIED', 'SPAM']),
      followUpStatus: z.enum(['NOT_STARTED', 'PENDING', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'OVERDUE', 'NOT_REQUIRED']),
      lastContactedAt: z.string(),
      ownerId: z.string(),
      departmentId: z.string(),
      notes: text(2000),
      salesUpdate: text(2000),
    })
    .superRefine((values, ctx) => {
      if (values.recordType === 'INDIVIDUAL' && !values.name.trim()) ctx.addIssue({ code: 'custom', path: ['name'], message: 'Full name is required' });
      if (values.recordType === 'COMPANY' && !values.company.trim()) ctx.addIssue({ code: 'custom', path: ['company'], message: 'Company name is required' });
    });
}

type Values = z.infer<ReturnType<typeof leadSchema>>;

/** An instant as the browser's local "YYYY-MM-DDTHH:mm" for a datetime-local input. */
function toLocalDateTime(iso: string | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** A datetime-local value (browser time) as an ISO instant. */
function fromLocalDateTime(value: string): string | null {
  return value ? new Date(value).toISOString() : null;
}

const blank = (value: string) => value.trim() || null;

/** The request body from the form's values; a company-only lead sends no personal fields. */
function toSaveLead(values: Values): SaveLeadInput {
  const individual = values.recordType === 'INDIVIDUAL';
  const linkKind = linkKindFor(values.sourceType);
  const link = linkKind && values.linkId ? Number(values.linkId) : null;
  return {
    leadType: values.leadType,
    recordType: values.recordType,
    name: individual ? blank(values.name) : null,
    designation: individual ? blank(values.designation) : null,
    company: blank(values.company),
    email: individual ? blank(values.email) : null,
    phone: individual ? blank(values.phone) : null,
    linkedinUrl: individual ? blank(values.linkedinUrl) : null,
    companyWebsite: blank(values.companyWebsite),
    companyLinkedinUrl: blank(values.companyLinkedinUrl),
    country: blank(values.country),
    location: blank(values.location),
    industry: blank(values.industry),
    companySize: blank(values.companySize),
    companyLocation: blank(values.companyLocation),
    sourceType: values.sourceType,
    sourceFields: sourceFieldsFor(values.sourceType, values.sourceFields),
    emailEngagement: values.sourceType === 'EMAIL_CAMPAIGN' && values.emailEngagement ? values.emailEngagement : null,
    ...linkFields(linkKind, link),
    departmentId: values.departmentId ? Number(values.departmentId) : null,
    leadDate: values.leadDate,
    receivedTime: values.receivedTime || null,
    status: values.status,
    followUpStatus: values.followUpStatus,
    lastContactedAt: fromLocalDateTime(values.lastContactedAt),
    ownerId: values.ownerId ? Number(values.ownerId) : null,
    notes: blank(values.notes),
    salesUpdate: blank(values.salesUpdate),
  };
}

interface LeadFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Edit this lead; create a new one when absent. */
  lead?: Lead;
  onCreated?: (id: number) => void;
  onDeleted?: () => void;
}

export function LeadFormDialog({ open, onOpenChange, lead, onCreated, onDeleted }: LeadFormDialogProps) {
  // "Today" (default and latest lead date) and the owner list come from the marketing context.
  const context = useMarketingContext();
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-3xl">
        {open && !context.data && (
          <div className="space-y-3 p-6" role="status" aria-label="Loading the form">
            <Skeleton className="h-8 w-1/2" />
            <Skeleton className="h-40" />
          </div>
        )}
        {open && context.data && <LeadForm lead={lead} today={context.data.today} onDone={() => onOpenChange(false)} onCreated={onCreated} onDeleted={onDeleted} />}
      </DialogContent>
    </Dialog>
  );
}

interface LeadFormProps {
  lead?: Lead;
  today: string;
  onDone: () => void;
  onCreated?: (id: number) => void;
  onDeleted?: () => void;
}

function LeadForm({ lead, today, onDone, onCreated, onDeleted }: LeadFormProps) {
  const { user } = useAuth();
  const context = useMarketingContext();
  const departments = useDepartments();
  const create = useCreateLead();
  const update = useUpdateLead(lead?.id ?? 0);
  const remove = useDeleteLead();
  const [banner, setBanner] = useState<string | null>(null);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  // The picked campaign or content, for its date (a lead cannot come in before it).
  const [picked, setPicked] = useState<LinkOption | null>(lead?.link ? { ...lead.link, detail: null } : null);
  const editing = lead !== undefined;
  const locked = lead?.countLocked ?? false;

  const owners = context.data?.owners ?? [];
  const ownerOptions = lead?.owner && !owners.some((o) => o.id === lead.owner?.id) ? [...owners, lead.owner] : owners;
  const activeDepartments = (departments.data ?? []).filter((d) => d.status === 'ACTIVE' || d.id === lead?.department?.id);
  const defaultDepartment = editing ? lead.department?.id : user?.department.id;

  const { register, control, handleSubmit, setError, setValue, formState: { errors, isSubmitting } } = useForm<Values>({
    resolver: zodResolver(leadSchema(today)),
    defaultValues: {
      leadType: lead?.leadType ?? 'PROSPECTIVE',
      recordType: lead?.recordType ?? 'INDIVIDUAL',
      name: lead?.name ?? '',
      designation: lead?.designation ?? '',
      company: lead?.company ?? '',
      email: lead?.email ?? '',
      phone: lead?.phone ?? '',
      linkedinUrl: lead?.linkedinUrl ?? '',
      companyWebsite: lead?.companyWebsite ?? '',
      companyLinkedinUrl: lead?.companyLinkedinUrl ?? '',
      country: lead?.country ?? '',
      location: lead?.location ?? '',
      industry: lead?.industry ?? '',
      companySize: lead?.companySize ?? '',
      companyLocation: lead?.companyLocation ?? '',
      sourceType: lead?.sourceType ?? 'WEBSITE_FORM_SUBMISSION',
      emailEngagement: lead?.emailEngagement ?? '',
      sourceFields: Object.fromEntries(SOURCE_FIELD_KEYS.map((key) => [key, lead?.sourceFields[key] ?? ''])) as Record<SourceFieldKey, string>,
      linkId: lead?.link ? String(lead.link.id) : '',
      leadDate: lead?.leadDate ?? today,
      receivedTime: lead?.receivedTime?.slice(0, 5) ?? '',
      status: lead?.status ?? 'NEW',
      followUpStatus: lead?.followUpStatus ?? 'NOT_STARTED',
      lastContactedAt: toLocalDateTime(lead?.lastContactedAt ?? null),
      ownerId: String(lead ? (lead.owner?.id ?? '') : owners.some((o) => o.id === user?.id) ? user?.id : ''),
      departmentId: defaultDepartment ? String(defaultDepartment) : '',
      notes: lead?.notes ?? '',
      salesUpdate: lead?.salesUpdate ?? '',
    },
  });
  const leadType = useWatch({ control, name: 'leadType' });
  const recordType = useWatch({ control, name: 'recordType' });
  const sourceType = useWatch({ control, name: 'sourceType' });
  const linkId = useWatch({ control, name: 'linkId' });
  const kind = linkKindFor(sourceType);
  const individual = recordType === 'INDIVIDUAL';

  const onSubmit = handleSubmit(async (values) => {
    setBanner(null);
    const body = toSaveLead(values);
    const linked = body.emailCampaignId ?? body.paidCampaignId ?? body.contentItemId;
    if (linked !== null && picked?.date && values.leadDate < picked.date) {
      setError('leadDate', { type: 'validate', message: `The lead cannot be dated before ${picked.name} (${dayFormat.format(parseLocalDate(picked.date))})` });
      return;
    }
    try {
      if (editing) {
        await update.mutateAsync({ ...body, version: lead.version });
        toast.success('Lead updated');
        onDone();
      } else {
        const created = await create.mutateAsync(body);
        toast.success(`${body.name ?? body.company} added`);
        onDone();
        if (typeof created !== 'number') onCreated?.(created.id);
      }
    } catch (error) {
      setBanner(applyServerErrors(error, setError, SERVER_FIELDS));
    }
  });

  async function onDelete() {
    if (!lead) return;
    try {
      await remove.mutateAsync(lead.id);
      toastDeleted(`${lead.code} deleted`, 'MARKETING_LEAD', lead.id);
      onDone();
      onDeleted?.();
    } catch (error) {
      setConfirmingDelete(false);
      setBanner(errorMessage(error));
    }
  }

  const field = (name: keyof Values, id: string) => ({
    id,
    'aria-invalid': errors[name] ? true : undefined,
    'aria-describedby': `${id}-message`,
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex min-h-0 flex-1 flex-col">
      <DialogHeader>
        <DialogTitle>{editing ? `Edit ${lead.code}` : 'New lead'}</DialogTitle>
        <DialogDescription>A prospective lead counts towards the Website Leads target and its channel&apos;s target in the month it was received. Promotional and job enquiries, and spam, count nowhere.</DialogDescription>
      </DialogHeader>
      <DialogBody className="space-y-6">
        <FormBanner message={banner} />

        <fieldset className="space-y-2" disabled={locked}>
          <legend className="text-sm font-medium">Lead type</legend>
          <div role="radiogroup" aria-label="Lead type" className="grid gap-2 sm:grid-cols-3">
            {LEAD_TYPES.map((type) => {
              const Icon = LEAD_TYPE_ICONS[type];
              const checked = leadType === type;
              return (
                <label
                  key={type}
                  className={cn(
                    'flex min-w-0 cursor-pointer items-start gap-3 rounded-lg border px-3 py-2.5 text-sm transition-colors has-focus-visible:ring-2 has-focus-visible:ring-ring has-disabled:cursor-not-allowed has-disabled:opacity-60',
                    checked ? 'border-primary bg-primary/5 font-medium' : 'hover:bg-muted/50',
                  )}
                >
                  <input type="radio" value={type} className="sr-only" {...register('leadType')} />
                  <Icon className={cn('mt-0.5 size-4 shrink-0', checked ? 'text-primary' : 'text-muted-foreground')} aria-hidden />
                  <span className="min-w-0">
                    {LEAD_TYPE_LABELS[type]}
                    <span className="block text-xs font-normal text-muted-foreground">{LEAD_TYPE_HINTS[type]}</span>
                  </span>
                </label>
              );
            })}
          </div>
        </fieldset>

        <fieldset className="space-y-2">
          <legend className="text-sm font-medium">Record type</legend>
          <div role="radiogroup" aria-label="Record type" className="grid gap-2 sm:grid-cols-2">
            {(['INDIVIDUAL', 'COMPANY'] as LeadRecordType[]).map((type) => {
              const Icon = type === 'INDIVIDUAL' ? User : Building;
              const checked = recordType === type;
              return (
                <label
                  key={type}
                  className={cn(
                    'flex cursor-pointer items-center gap-3 rounded-lg border px-3 py-2.5 text-sm transition-colors has-focus-visible:ring-2 has-focus-visible:ring-ring',
                    checked ? 'border-primary bg-primary/5 font-medium' : 'hover:bg-muted/50',
                  )}
                >
                  <input type="radio" value={type} className="sr-only" {...register('recordType')} />
                  <Icon className={cn('size-4', checked ? 'text-primary' : 'text-muted-foreground')} aria-hidden />
                  <span>
                    {LEAD_RECORD_TYPE_LABELS[type]}
                    <span className="block text-xs font-normal text-muted-foreground">{type === 'INDIVIDUAL' ? 'A named person at a company' : 'A company with no named contact yet'}</span>
                  </span>
                </label>
              );
            })}
          </div>
        </fieldset>

        <Section title={individual ? 'Contact' : 'Company'}>
          <div className={GRID}>
            {individual && (
              <>
                <FormField id="lead-name" label="Full name" required error={errors.name?.message}>
                  <Input autoFocus {...field('name', 'lead-name')} {...register('name')} />
                </FormField>
                <FormField id="lead-designation" label="Designation" error={errors.designation?.message}>
                  <Input {...field('designation', 'lead-designation')} {...register('designation')} />
                </FormField>
                <FormField id="lead-email" label="Email address" error={errors.email?.message}>
                  <Input type="email" {...field('email', 'lead-email')} {...register('email')} />
                </FormField>
                <FormField id="lead-phone" label="Contact number" error={errors.phone?.message}>
                  <Input type="tel" {...field('phone', 'lead-phone')} {...register('phone')} />
                </FormField>
                <FormField id="lead-linkedin" label="LinkedIn profile" error={errors.linkedinUrl?.message} className="sm:col-span-2">
                  <Input type="url" placeholder="https://www.linkedin.com/in/…" {...field('linkedinUrl', 'lead-linkedin')} {...register('linkedinUrl')} />
                </FormField>
              </>
            )}
            <FormField id="lead-company" label="Company name" required={!individual} error={errors.company?.message}>
              <Input autoFocus={!individual} {...field('company', 'lead-company')} {...register('company')} />
            </FormField>
            <FormField id="lead-country" label="Country" error={errors.country?.message}>
              <Input list="lead-countries" {...field('country', 'lead-country')} {...register('country')} />
              <datalist id="lead-countries">
                {COUNTRIES.map((c) => (
                  <option key={c} value={c} />
                ))}
              </datalist>
            </FormField>
            <FormField id="lead-company-website" label="Company website" error={errors.companyWebsite?.message}>
              <Input type="url" placeholder="https://…" {...field('companyWebsite', 'lead-company-website')} {...register('companyWebsite')} />
            </FormField>
            <FormField id="lead-company-linkedin" label="Company LinkedIn page" error={errors.companyLinkedinUrl?.message}>
              <Input type="url" placeholder="https://www.linkedin.com/company/…" {...field('companyLinkedinUrl', 'lead-company-linkedin')} {...register('companyLinkedinUrl')} />
            </FormField>
            <FormField id="lead-industry" label="Industry" error={errors.industry?.message}>
              <Input {...field('industry', 'lead-industry')} {...register('industry')} />
            </FormField>
            <FormField id="lead-company-size" label="Employees count" error={errors.companySize?.message}>
              <Input placeholder="51-200" {...field('companySize', 'lead-company-size')} {...register('companySize')} />
            </FormField>
            <FormField id="lead-company-location" label="Company location" error={errors.companyLocation?.message}>
              <Input {...field('companyLocation', 'lead-company-location')} {...register('companyLocation')} />
            </FormField>
            <FormField id="lead-location" label={individual ? 'Contact location' : 'Visitor location'} error={errors.location?.message}>
              <Input placeholder="City, state" {...field('location', 'lead-location')} {...register('location')} />
            </FormField>
          </div>
        </Section>

        <Section title="Lead source">
          {locked && (
            <p className="flex items-start gap-2 rounded-lg border bg-muted/40 px-3 py-2.5 text-sm text-muted-foreground">
              <Lock className="mt-0.5 size-4 shrink-0" aria-hidden />
              The lead&apos;s month is closed, so its type, date and source stay as counted. Everything else can still change.
            </p>
          )}
          <div className={GRID}>
            <FormField id="lead-source" label="Lead source" required error={errors.sourceType?.message} className="sm:col-span-2">
              <Select
                id="lead-source"
                className={FIT}
                disabled={locked}
                {...register('sourceType', {
                  // Each source takes its own kind of link, so a change of source starts the link again.
                  onChange: () => {
                    setValue('linkId', '');
                    setPicked(null);
                  },
                })}
              >
                {LEAD_SOURCE_GROUPS.map((group) => (
                  <optgroup key={group.label} label={group.label}>
                    {group.sources.map((s) => (
                      <option key={s} value={s}>
                        {sourceLabel(s)}
                      </option>
                    ))}
                  </optgroup>
                ))}
              </Select>
            </FormField>
            <FormField id="lead-date" label="Date received" required error={errors.leadDate?.message}>
              <Input type="date" max={today} disabled={locked} {...field('leadDate', 'lead-date')} {...register('leadDate')} />
            </FormField>
            <FormField id="lead-time" label="Time received" error={errors.receivedTime?.message}>
              <Input type="time" {...field('receivedTime', 'lead-time')} {...register('receivedTime')} />
            </FormField>
          </div>
          <div className={GRID}>
            {sourceType === 'EMAIL_CAMPAIGN' && (
              <FormField id="lead-engagement" label="Email engagement">
                <Select id="lead-engagement" className={FIT} {...register('emailEngagement')}>
                  <option value="">Not recorded</option>
                  {EMAIL_ENGAGEMENTS.map((e) => (
                    <option key={e} value={e}>
                      {EMAIL_ENGAGEMENT_LABELS[e]}
                    </option>
                  ))}
                </Select>
              </FormField>
            )}
            {LEAD_SOURCE_TYPES[sourceType].fields.map((key) => {
              const meta = SOURCE_FIELD_META[key];
              const id = `lead-source-${key}`;
              const error = errors.sourceFields?.[key]?.message;
              const props = { id, placeholder: meta.placeholder, 'aria-invalid': error ? true : undefined, 'aria-describedby': `${id}-message`, ...register(`sourceFields.${key}`) };
              return (
                <FormField key={key} id={id} label={meta.label} error={error} className={meta.multiline ? 'sm:col-span-2' : undefined}>
                  {meta.multiline ? <Textarea rows={2} {...props} /> : <Input {...props} />}
                </FormField>
              );
            })}
          </div>
          {kind && (
            <LinkField
              kind={kind}
              source={sourceType}
              value={linkId}
              current={lead?.link && lead.link.kind === kind ? lead.link : null}
              onChange={(option) => {
                setValue('linkId', option ? String(option.id) : '');
                setPicked(option);
              }}
            />
          )}
        </Section>

        <Section title="Status and follow-up">
          <div className={GRID}>
            <FormField id="lead-status" label="Lead status" required>
              <Select id="lead-status" className={FIT} {...register('status')}>
                {LEAD_STATUSES.map((s) => (
                  <option key={s} value={s}>
                    {LEAD_STATUS_LABELS[s]}
                  </option>
                ))}
              </Select>
            </FormField>
            <FormField id="lead-follow-up" label="Follow-up status" required>
              <Select id="lead-follow-up" className={FIT} {...register('followUpStatus')}>
                {LEAD_FOLLOW_UP_STATUSES.map((s) => (
                  <option key={s} value={s}>
                    {LEAD_FOLLOW_UP_LABELS[s]}
                  </option>
                ))}
              </Select>
            </FormField>
            <FormField id="lead-last-contacted" label="Last contacted" error={errors.lastContactedAt?.message}>
              <Input type="datetime-local" {...field('lastContactedAt', 'lead-last-contacted')} {...register('lastContactedAt')} />
            </FormField>
            <FormField id="lead-owner" label="Owner" error={errors.ownerId?.message}>
              <Select id="lead-owner" className={FIT} {...register('ownerId')}>
                <option value="">No owner</option>
                {ownerOptions.map((o) => (
                  <option key={o.id} value={o.id}>
                    {o.fullName}
                  </option>
                ))}
              </Select>
            </FormField>
            <FormField id="lead-department" label="Department" error={errors.departmentId?.message}>
              <Select id="lead-department" className={FIT} disabled={departments.isPending} {...register('departmentId')}>
                <option value="">No department</option>
                {activeDepartments.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name}
                  </option>
                ))}
              </Select>
            </FormField>
          </div>
        </Section>

        <div className={GRID}>
          <FormField id="lead-notes" label="M-Team notes" hint="Marketing team" error={errors.notes?.message}>
            <Textarea rows={3} {...field('notes', 'lead-notes')} {...register('notes')} />
          </FormField>
          <FormField id="lead-sales-update" label="S-Team update" hint="Sales team" error={errors.salesUpdate?.message}>
            <Textarea rows={3} {...field('salesUpdate', 'lead-sales-update')} {...register('salesUpdate')} />
          </FormField>
        </div>
      </DialogBody>
      <DialogFooter>
        {editing && !lead.deleteLocked && (
          <Button type="button" variant="ghost" className="mr-auto text-destructive" disabled={remove.isPending} onClick={() => (confirmingDelete ? void onDelete() : setConfirmingDelete(true))}>
            <Trash2 aria-hidden />
            {confirmingDelete ? 'Confirm delete' : 'Delete lead'}
          </Button>
        )}
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting && <LoaderCircle className="animate-spin" aria-hidden />}
          {editing ? 'Save changes' : 'Save lead'}
        </Button>
      </DialogFooter>
    </form>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="space-y-3">
      <h3 className="text-sm font-semibold">{title}</h3>
      {children}
    </section>
  );
}

interface LinkFieldProps {
  kind: LinkKind;
  source: LeadSourceType;
  /** The picked id, '' for none. */
  value: string;
  /** The lead's saved link, kept as an option even when the search no longer finds it. */
  current: { id: number; name: string; date: string | null } | null;
  onChange: (option: LinkOption | null) => void;
}

/** The campaign or content of the lead's source: a server search of the newest matches, narrowed to what fits. */
function LinkField({ kind, source, value, current, onChange }: LinkFieldProps) {
  const [search, setSearch] = useState('');
  const debounced = useDebouncedValue(search.trim());
  const options = useLeadLinkOptions(kind, debounced);
  const fitting = (options.data ?? []).filter((o) => linkFits(source, o));
  const choices: LinkOption[] = current && !fitting.some((o) => o.id === current.id) ? [{ kind, id: current.id, name: current.name, date: current.date, detail: null }, ...fitting] : fitting;
  const label = `Linked ${LINK_KIND_LABELS[kind].toLowerCase()}`;
  const linkedin = LEAD_SOURCE_TYPES[source].channel === 'LINKEDIN';

  return (
    <div className="grid items-end gap-3 rounded-lg border p-3 sm:grid-cols-2 [&>*]:min-w-0">
      <SearchInput placeholder={`Search ${LINK_KIND_HINTS[kind].toLowerCase()}`} aria-label={`Search ${LINK_KIND_LABELS[kind].toLowerCase()}s`} value={search} onChange={(e) => setSearch(e.target.value)} />
      <FormField id="lead-link" label={label} hint={linkedin ? 'LinkedIn campaigns only (optional)' : `${LINK_KIND_HINTS[kind]} (optional)`}>
        <Select id="lead-link" className={FIT} value={value} disabled={options.isPending} onChange={(e) => onChange(choices.find((o) => String(o.id) === e.target.value) ?? null)}>
          <option value="">{options.isPending ? 'Loading…' : `No ${LINK_KIND_LABELS[kind].toLowerCase()}`}</option>
          {choices.map((o) => (
            <option key={o.id} value={o.id}>
              {o.name}
              {o.date ? ` · ${dayFormat.format(parseLocalDate(o.date))}` : ''}
            </option>
          ))}
        </Select>
      </FormField>
    </div>
  );
}
