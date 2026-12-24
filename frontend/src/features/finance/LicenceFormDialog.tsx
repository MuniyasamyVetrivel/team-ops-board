import { zodResolver } from '@hookform/resolvers/zod';
import { LoaderCircle, Trash2 } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { toast } from 'sonner';

import { FormBanner, FormField } from '@/components/common/FormField';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { Textarea } from '@/components/ui/textarea';
import { toastDeleted } from '@/features/recycle-bin/undo-toast';
import { useDeleteTool, useSaveTool, useToolsContext } from '@/features/tools-licences/api';
import { errorMessage, toApiError } from '@/lib/api/errors';
import { applyServerErrors } from '@/lib/api/form-errors';

import {
  BILLING_CYCLES,
  BILLING_REGIONS,
  LICENCE_STATUSES,
  MFA_METHODS,
  RENEWAL_DECISIONS,
  useCurrentRates,
  useDeleteLicence,
  useFinanceContext,
  useSaveLicence,
  type Licence,
  type SaveLicenceInput,
} from './api';
import { BASE_CURRENCY, BILLING_LABELS, DECISION_META, formatMoney, LICENCE_STATUS_META, MFA_LABELS, parseAmount, REGION_LABELS } from './finance-meta';
import { useDepartmentChoices, useVendorChoices } from './finance-options';
import { makeLicenceSchema, MAX_SEATS, type LicenceValues } from './finance-schemas';
import { CurrencyInput, FormLoading, VendorField } from './FinanceFields';
import { PeoplePicker, type PickedPerson } from './PeoplePicker';

const SERVER_FIELDS = [
  'name',
  'businessPurpose',
  'planName',
  'billingRegion',
  'vendorId',
  'ownerId',
  'departmentId',
  'registeredEmail',
  'registeredPhone',
  'mfaMethod',
  'seatsPaid',
  'totalUsers',
  'billingCycle',
  'costPerLicence',
  'cost',
  'currency',
  'startDate',
  'renewalDate',
  'autoRenewal',
  'renewalDecision',
  'portalUrl',
  'loginEmail',
  'password',
  'billingEmail',
  'paymentMethod',
  'cardLast4',
  'status',
  'assignedUserIds',
  'notes',
] as const;

/** Business errors that belong to one field. */
const CODE_FIELDS: Record<string, (typeof SERVER_FIELDS)[number]> = {
  LICENCE_NAME_TAKEN: 'name',
  CARD_NUMBER_NOT_ALLOWED: 'paymentMethod',
  INVALID_CARD_LAST4: 'cardLast4',
  INVALID_DATES: 'renewalDate',
  INVALID_PORTAL_URL: 'portalUrl',
  UNKNOWN_VENDOR: 'vendorId',
  VENDOR_BLACKLISTED: 'vendorId',
  UNKNOWN_DEPARTMENT: 'departmentId',
  DEPARTMENT_REQUIRED: 'departmentId',
  TOOL_EDIT_FORBIDDEN: 'departmentId',
  TOOLS_SECRET_KEY_MISSING: 'password',
};

/**
 * Where the form saves: the Finance Tracker (every department, no passwords) or Tools & Licences (the departments the
 * user manages, a department required, and the tool's login password).
 */
export type LicenceFormMode = 'finance' | 'tools';

interface LicenceFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Edit this licence; create a new one when absent. */
  licence?: Licence;
  mode?: LicenceFormMode;
  /** Offer "Delete" on an edited licence (Tools & Licences: the department's managers only). */
  canDelete?: boolean;
  onSaved?: (id: number) => void;
  onDeleted?: () => void;
}

type FormProps = Omit<LicenceFormDialogProps, 'open' | 'onOpenChange' | 'mode'> & { onDone: () => void };

export function LicenceFormDialog({ open, onOpenChange, mode = 'finance', canDelete = true, ...props }: LicenceFormDialogProps) {
  const formProps = { ...props, canDelete, onDone: () => onOpenChange(false) };
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-3xl">{open && (mode === 'tools' ? <ToolForm {...formProps} /> : <FinanceLicenceForm {...formProps} />)}</DialogContent>
    </Dialog>
  );
}

function person(user: { id: number; fullName: string; jobTitle?: string | null; photoVersion?: number | null }): PickedPerson {
  return { id: user.id, fullName: user.fullName, detail: user.jobTitle ?? null, photoVersion: user.photoVersion ?? null };
}

function title(licence: Licence | undefined) {
  return licence ? 'Edit tool or licence' : 'New tool or licence';
}

/** Waits for the choices (currencies, vendors, departments) so every select mounts with its value among its options. */
function FinanceLicenceForm(props: FormProps) {
  const context = useFinanceContext();
  const vendorChoices = useVendorChoices(props.licence?.vendor);
  const departmentChoices = useDepartmentChoices(props.licence?.department?.id);
  const save = useSaveLicence(props.licence?.id ?? null);
  const remove = useDeleteLicence();
  if (context.isPending || vendorChoices.loading || departmentChoices.loading) return <FormLoading title={title(props.licence)} />;
  return (
    <LicenceFormBody
      {...props}
      currencies={context.data?.currencies}
      defaultCurrency={context.data?.defaultCurrency}
      vendorChoices={vendorChoices}
      departments={departmentChoices.departments}
      departmentRequired={false}
      passwords="hidden"
      showRates
      save={save.mutateAsync}
      remove={remove.mutateAsync}
      removing={remove.isPending}
    />
  );
}

/** Tools & Licences: the departments come from the server (those the user may add tools to), plus the tool's own. */
function ToolForm(props: FormProps) {
  const context = useToolsContext();
  const vendorChoices = useVendorChoices(props.licence?.vendor);
  const save = useSaveTool(props.licence?.id ?? null);
  const remove = useDeleteTool();
  if (context.isPending || vendorChoices.loading) return <FormLoading title={title(props.licence)} />;
  const departments = [...(context.data?.departments ?? [])];
  const own = props.licence?.department;
  if (own && !departments.some((d) => d.id === own.id)) departments.unshift(own);
  return (
    <LicenceFormBody
      {...props}
      currencies={context.data?.currencies}
      defaultCurrency={context.data?.defaultCurrency}
      vendorChoices={vendorChoices}
      departments={departments}
      departmentRequired
      passwords={context.data?.passwordsAvailable ? 'available' : 'unavailable'}
      showRates={false}
      save={save.mutateAsync}
      remove={remove.mutateAsync}
      removing={remove.isPending}
    />
  );
}

/** A titled group of fields. */
function Section({ title: heading, children }: { title: string; children: ReactNode }) {
  return (
    <fieldset className="space-y-3">
      <legend className="mb-1 text-xs font-semibold tracking-wide text-muted-foreground uppercase">{heading}</legend>
      <div className="grid gap-4 sm:grid-cols-2">{children}</div>
    </fieldset>
  );
}

const optionalNumber = (value: string) => (value.trim() === '' ? null : Number(value));
const optionalText = (value: string) => value.trim() || null;

function LicenceFormBody({
  licence,
  canDelete,
  onSaved,
  onDeleted,
  onDone,
  currencies,
  defaultCurrency,
  vendorChoices,
  departments,
  departmentRequired,
  passwords,
  showRates,
  save,
  remove,
  removing,
}: FormProps & {
  currencies: string[] | undefined;
  defaultCurrency: string | undefined;
  vendorChoices: ReturnType<typeof useVendorChoices>;
  departments: { id: number; name: string }[];
  departmentRequired: boolean;
  /** Tools & Licences saves passwords when the server has its key; the Finance Tracker never shows them. */
  passwords: 'hidden' | 'available' | 'unavailable';
  /** The missing-rate warning is the Finance Tracker's: Tools & Licences users may not read its exchange rates. */
  showRates: boolean;
  save: (input: SaveLicenceInput) => Promise<Licence>;
  remove: (id: number) => Promise<void>;
  removing: boolean;
}) {
  const editing = licence !== undefined;
  const rates = useCurrentRates(showRates);
  const [banner, setBanner] = useState<string | null>(null);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [owner, setOwner] = useState<PickedPerson[]>(licence?.owner ? [person(licence.owner)] : []);
  const [assigned, setAssigned] = useState<PickedPerson[]>((licence?.assignedUsers ?? []).map(person));

  const {
    register,
    control,
    handleSubmit,
    setError,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<LicenceValues>({
    resolver: zodResolver(makeLicenceSchema(departmentRequired)),
    defaultValues: {
      name: licence?.name ?? '',
      businessPurpose: licence?.businessPurpose ?? '',
      planName: licence?.planName ?? '',
      billingRegion: licence?.billingRegion ?? '',
      vendorId: licence?.vendorId != null ? String(licence.vendorId) : '',
      ownerId: licence?.owner ? String(licence.owner.id) : '',
      // A manager of one department starts in it.
      departmentId: licence?.department ? String(licence.department.id) : departmentRequired && departments.length === 1 ? String(departments[0]?.id) : '',
      registeredEmail: licence?.registeredEmail ?? '',
      registeredPhone: licence?.registeredPhone ?? '',
      mfaMethod: licence?.mfaMethod ?? '',
      seatsPaid: licence?.seatsPaid != null ? String(licence.seatsPaid) : '',
      totalUsers: licence?.totalUsers != null ? String(licence.totalUsers) : '',
      billingCycle: licence?.billingCycle ?? 'MONTHLY',
      costPerLicence: licence?.costPerLicence != null ? licence.costPerLicence.toFixed(2) : '',
      cost: licence?.cost != null ? licence.cost.toFixed(2) : '',
      // A new licence starts in the Finance default currency (Admin settings → Finance).
      currency: licence?.currency ?? defaultCurrency ?? BASE_CURRENCY,
      startDate: licence?.startDate ?? '',
      renewalDate: licence?.renewalDate ?? '',
      status: licence?.status ?? 'ACTIVE',
      autoRenewal: licence?.autoRenewal ?? false,
      renewalDecision: licence?.renewalDecision ?? 'PENDING_REVIEW',
      portalUrl: licence?.portalUrl ?? '',
      loginEmail: licence?.loginEmail ?? '',
      password: '',
      clearPassword: false,
      billingEmail: licence?.billingEmail ?? '',
      paymentMethod: licence?.paymentMethod ?? '',
      cardLast4: licence?.cardLast4 ?? '',
      assignedUserIds: licence?.assignedUsers.map((u) => u.id) ?? [],
      notes: licence?.notes ?? '',
    },
  });

  const [currency, status, seatsPaid, startDate, billingCycle, costPerLicence, cost, clearPassword] = useWatch({
    control,
    name: ['currency', 'status', 'seatsPaid', 'startDate', 'billingCycle', 'costPerLicence', 'cost', 'clearPassword'],
  });
  const code = currency.trim().toUpperCase();
  const free = billingCycle === 'FREE';
  const noRate = !free && code !== BASE_CURRENCY && /^[A-Z]{3}$/.test(code) && rates.data !== undefined && !rates.data.some((r) => r.currency === code);
  const paidSeats = /^\d+$/.test(seatsPaid) ? Number(seatsPaid) : null;
  // Only a preview of what the server computes (LicenceRules.totalCost) when the total is left empty.
  const perLicence = parseAmount(costPerLicence);
  const computedTotal = cost.trim() === '' && perLicence !== null && !Number.isNaN(perLicence) && paidSeats !== null ? perLicence * paidSeats : null;

  const onSubmit = handleSubmit(async (values) => {
    setBanner(null);
    try {
      const saved = await save({
        version: licence?.version,
        name: values.name.trim(),
        businessPurpose: optionalText(values.businessPurpose),
        planName: optionalText(values.planName),
        billingRegion: values.billingRegion || null,
        vendorId: values.vendorId ? Number(values.vendorId) : null,
        ownerId: owner[0]?.id ?? null,
        departmentId: values.departmentId ? Number(values.departmentId) : null,
        registeredEmail: optionalText(values.registeredEmail),
        registeredPhone: optionalText(values.registeredPhone),
        mfaMethod: values.mfaMethod || null,
        seatsPaid: optionalNumber(values.seatsPaid),
        totalUsers: optionalNumber(values.totalUsers),
        billingCycle: values.billingCycle,
        costPerLicence: parseAmount(values.costPerLicence),
        cost: parseAmount(values.cost),
        currency: values.currency.trim().toUpperCase(),
        startDate: values.startDate || null,
        renewalDate: values.renewalDate || null,
        autoRenewal: values.autoRenewal,
        renewalDecision: values.renewalDecision,
        portalUrl: optionalText(values.portalUrl),
        loginEmail: optionalText(values.loginEmail),
        // Empty keeps the saved password.
        password: passwords === 'available' && !values.clearPassword && values.password !== '' ? values.password : null,
        clearPassword: passwords === 'available' && values.clearPassword,
        billingEmail: optionalText(values.billingEmail),
        paymentMethod: optionalText(values.paymentMethod),
        cardLast4: optionalText(values.cardLast4),
        status: values.status,
        assignedUserIds: assigned.map((p) => p.id),
        notes: optionalText(values.notes),
      });
      toast.success(editing ? `${saved.name} updated` : `${saved.name} added`);
      onDone();
      onSaved?.(saved.id);
    } catch (error) {
      const message = applyServerErrors(error, setError, SERVER_FIELDS);
      const field = CODE_FIELDS[toApiError(error)?.code ?? ''];
      if (field) setError(field, { type: 'server', message });
      else setBanner(message);
    }
  });

  async function onDelete() {
    if (!licence) return;
    try {
      await remove(licence.id);
      toastDeleted(`${licence.name} deleted`, 'FINANCE_LICENCE', licence.id);
      onDone();
      onDeleted?.();
    } catch (error) {
      setConfirmingDelete(false);
      setBanner(errorMessage(error));
    }
  }

  const invalid = (name: keyof LicenceValues) => (errors[name] ? true : undefined);

  return (
    <form onSubmit={onSubmit} noValidate className="flex min-h-0 flex-1 flex-col">
      <DialogHeader>
        <DialogTitle>{title(licence)}</DialogTitle>
        <DialogDescription>Renewal reminders go out 30 and 7 days before the renewal date of active and trial tools, to the department's managers and the finance team.</DialogDescription>
      </DialogHeader>
      <DialogBody className="space-y-6">
        <FormBanner message={banner} />
        <Section title="Tool">
          <FormField id="licence-name" label="Tool or software name" required error={errors.name?.message}>
            <Input id="licence-name" placeholder="e.g. Jira Software" aria-invalid={invalid('name')} {...register('name')} />
          </FormField>
          <FormField id="licence-planName" label="Subscription / plan" error={errors.planName?.message}>
            <Input id="licence-planName" placeholder="e.g. Premium" aria-invalid={invalid('planName')} {...register('planName')} />
          </FormField>
          <FormField id="licence-departmentId" label="Department" required={departmentRequired} error={errors.departmentId?.message}>
            <Select id="licence-departmentId" aria-invalid={invalid('departmentId')} {...register('departmentId')}>
              <option value="">{departmentRequired ? 'Choose a department' : 'No department'}</option>
              {departments.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name}
                </option>
              ))}
            </Select>
          </FormField>
          <FormField id="licence-status" label="Status" error={errors.status?.message}>
            <Select id="licence-status" {...register('status')}>
              {LICENCE_STATUSES.map((s) => (
                <option key={s} value={s}>
                  {LICENCE_STATUS_META[s].label}
                </option>
              ))}
            </Select>
          </FormField>
          <FormField id="licence-businessPurpose" label="Business purpose" className="sm:col-span-2" error={errors.businessPurpose?.message}>
            <Textarea id="licence-businessPurpose" rows={2} placeholder="What the team uses it for" aria-invalid={invalid('businessPurpose')} {...register('businessPurpose')} />
          </FormField>
          <VendorField id="licence-vendorId" choices={vendorChoices} current={licence?.vendor ?? null} error={errors.vendorId?.message} {...register('vendorId')} />
          <FormField id="licence-owner" label="Owner" hint="Who looks after it">
            <PeoplePicker
              id="licence-owner"
              value={owner}
              onChange={(next) => {
                setOwner(next);
                setValue('ownerId', next[0] ? String(next[0].id) : '', { shouldDirty: true });
              }}
              invalid={errors.ownerId ? true : undefined}
            />
          </FormField>
        </Section>

        <Section title="Account and sign-in">
          <FormField id="licence-portalUrl" label="Tool / admin portal URL" error={errors.portalUrl?.message}>
            <Input id="licence-portalUrl" type="url" placeholder="https://" autoComplete="off" aria-invalid={invalid('portalUrl')} {...register('portalUrl')} />
          </FormField>
          <FormField id="licence-loginEmail" label="Login email or username" error={errors.loginEmail?.message}>
            <Input id="licence-loginEmail" autoComplete="off" aria-invalid={invalid('loginEmail')} {...register('loginEmail')} />
          </FormField>
          {passwords !== 'hidden' && (
            <FormField
              id="licence-password"
              label="Password"
              className="sm:col-span-2"
              hint={
                passwords === 'unavailable'
                  ? 'Passwords can’t be saved until the server’s encryption key (TOOLS_SECRET_KEY) is set.'
                  : licence?.hasPassword
                    ? 'A password is saved. Leave this empty to keep it, or type a new one to replace it.'
                    : 'Stored encrypted. Only the department’s managers can reveal it, and every reveal is logged.'
              }
              error={errors.password?.message}
            >
              <Input
                id="licence-password"
                type="password"
                autoComplete="new-password"
                disabled={passwords === 'unavailable' || clearPassword}
                aria-invalid={invalid('password')}
                {...register('password')}
              />
              {licence?.hasPassword && passwords === 'available' && (
                <label className="mt-2 flex items-center gap-2 text-sm">
                  <Checkbox {...register('clearPassword')} />
                  Remove the saved password
                </label>
              )}
            </FormField>
          )}
          <FormField id="licence-registeredEmail" label="Registered email" error={errors.registeredEmail?.message}>
            <Input id="licence-registeredEmail" type="email" autoComplete="off" aria-invalid={invalid('registeredEmail')} {...register('registeredEmail')} />
          </FormField>
          <FormField id="licence-registeredPhone" label="Registered phone number" error={errors.registeredPhone?.message}>
            <Input id="licence-registeredPhone" type="tel" autoComplete="off" aria-invalid={invalid('registeredPhone')} {...register('registeredPhone')} />
          </FormField>
          <FormField id="licence-mfaMethod" label="Authenticator / MFA" error={errors.mfaMethod?.message}>
            <Select id="licence-mfaMethod" {...register('mfaMethod')}>
              <option value="">Not recorded</option>
              {MFA_METHODS.map((m) => (
                <option key={m} value={m}>
                  {MFA_LABELS[m]}
                </option>
              ))}
            </Select>
          </FormField>
          <FormField id="licence-billingEmail" label="Billing registered email" error={errors.billingEmail?.message}>
            <Input id="licence-billingEmail" type="email" autoComplete="off" aria-invalid={invalid('billingEmail')} {...register('billingEmail')} />
          </FormField>
        </Section>

        <Section title="Licences and cost">
          <FormField id="licence-seatsPaid" label="Total licences" hint="Leave empty for a tool without seats" error={errors.seatsPaid?.message}>
            <Input id="licence-seatsPaid" type="number" min={0} max={MAX_SEATS} inputMode="numeric" aria-invalid={invalid('seatsPaid')} {...register('seatsPaid')} />
          </FormField>
          <FormField id="licence-totalUsers" label="Total users" hint="People using it, when they aren't all assigned below" error={errors.totalUsers?.message}>
            <Input id="licence-totalUsers" type="number" min={0} inputMode="numeric" aria-invalid={invalid('totalUsers')} {...register('totalUsers')} />
          </FormField>
          <FormField id="licence-billingCycle" label="Billing frequency" required error={errors.billingCycle?.message}>
            <Select id="licence-billingCycle" {...register('billingCycle')}>
              {BILLING_CYCLES.map((b) => (
                <option key={b} value={b}>
                  {BILLING_LABELS[b]}
                </option>
              ))}
            </Select>
          </FormField>
          <FormField id="licence-billingRegion" label="Billing region" error={errors.billingRegion?.message}>
            <Select id="licence-billingRegion" {...register('billingRegion')}>
              <option value="">Not recorded</option>
              {BILLING_REGIONS.map((r) => (
                <option key={r} value={r}>
                  {REGION_LABELS[r]}
                </option>
              ))}
            </Select>
          </FormField>
          {!free && (
            <>
              <FormField id="licence-costPerLicence" label="Cost per licence" hint="Per billing period" error={errors.costPerLicence?.message}>
                <Input id="licence-costPerLicence" inputMode="decimal" placeholder="e.g. 12.00" aria-invalid={invalid('costPerLicence')} {...register('costPerLicence')} />
              </FormField>
              <div className="grid grid-cols-[1fr_7rem] gap-3">
                <FormField
                  id="licence-cost"
                  label="Total subscription cost"
                  hint={computedTotal !== null ? `Empty: ${formatMoney(computedTotal, code || BASE_CURRENCY)} (per licence × licences)` : 'Per billing period'}
                  error={errors.cost?.message}
                >
                  <Input id="licence-cost" inputMode="decimal" placeholder="e.g. 120.00" aria-invalid={invalid('cost')} {...register('cost')} />
                </FormField>
                <FormField id="licence-currency" label="Currency" required error={errors.currency?.message}>
                  <CurrencyInput id="licence-currency" choices={currencies} aria-invalid={invalid('currency')} {...register('currency')} />
                </FormField>
              </div>
            </>
          )}
        </Section>
        {noRate && (
          <p className="rounded-md border border-status-warning/40 bg-status-warning/5 px-3 py-2 text-sm text-status-warning">
            There is no {code} exchange rate yet, so this tool is left out of the annualised AUD cost until one is added.
          </p>
        )}

        <Section title="Renewal">
          <FormField id="licence-startDate" label="Start date" error={errors.startDate?.message}>
            <Input id="licence-startDate" type="date" aria-invalid={invalid('startDate')} {...register('startDate')} />
          </FormField>
          <FormField id="licence-renewalDate" label={status === 'TRIAL' ? 'Trial ends' : 'Expiry / renewal date'} error={errors.renewalDate?.message}>
            <Input id="licence-renewalDate" type="date" min={startDate || undefined} aria-invalid={invalid('renewalDate')} {...register('renewalDate')} />
          </FormField>
          <FormField id="licence-renewalDecision" label="Renewal decision" error={errors.renewalDecision?.message}>
            <Select id="licence-renewalDecision" {...register('renewalDecision')}>
              {RENEWAL_DECISIONS.map((d) => (
                <option key={d} value={d}>
                  {DECISION_META[d].label}
                </option>
              ))}
            </Select>
          </FormField>
          <div className="flex items-end pb-2">
            <label className="flex items-center gap-2 text-sm">
              <Checkbox id="licence-autoRenewal" {...register('autoRenewal')} />
              Renews automatically
            </label>
          </div>
        </Section>

        {!free && (
          <Section title="Payment">
            <FormField id="licence-paymentMethod" label="Payment method" hint="A label only, e.g. Corporate Amex. Never a card number." error={errors.paymentMethod?.message}>
              <Input id="licence-paymentMethod" autoComplete="off" aria-invalid={invalid('paymentMethod')} {...register('paymentMethod')} />
            </FormField>
            <FormField id="licence-cardLast4" label="Card last 4 digits" error={errors.cardLast4?.message}>
              <Input id="licence-cardLast4" inputMode="numeric" maxLength={4} autoComplete="off" placeholder="4242" aria-invalid={invalid('cardLast4')} {...register('cardLast4')} />
            </FormField>
          </Section>
        )}

        <FormField
          id="licence-assigned"
          label="Assigned users"
          hint={paidSeats !== null ? `${assigned.length} of ${paidSeats} licences assigned${assigned.length > paidSeats ? ': more users than licences' : ''}` : `${assigned.length} assigned. Each one uses a licence.`}
          error={errors.assignedUserIds?.message}
        >
          <PeoplePicker
            id="licence-assigned"
            multiple
            value={assigned}
            onChange={(next) => {
              setAssigned(next);
              setValue('assignedUserIds', next.map((p) => p.id), { shouldDirty: true });
            }}
            placeholder="Add people by name or email"
          />
        </FormField>
        <FormField id="licence-notes" label="Notes" error={errors.notes?.message}>
          <Textarea id="licence-notes" rows={3} aria-invalid={invalid('notes')} {...register('notes')} />
        </FormField>
      </DialogBody>
      <DialogFooter>
        {editing && canDelete && (
          <Button type="button" variant="ghost" className="mr-auto text-destructive" disabled={removing} onClick={() => (confirmingDelete ? void onDelete() : setConfirmingDelete(true))}>
            <Trash2 aria-hidden />
            {confirmingDelete ? 'Confirm delete' : 'Delete'}
          </Button>
        )}
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting && <LoaderCircle className="animate-spin" aria-hidden />}
          {editing ? 'Save changes' : 'Add tool'}
        </Button>
      </DialogFooter>
    </form>
  );
}
