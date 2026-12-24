import { Copy, CreditCard, ExternalLink, Eye, EyeOff, KeyRound, LoaderCircle, Pencil, RefreshCw, Users } from 'lucide-react';
import { useContext, useEffect, useState } from 'react';
import { toast } from 'sonner';

import { ErrorState } from '@/components/common/ErrorState';
import { UserCell } from '@/components/common/UserAvatar';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Dialog, DialogDescription, DialogHeader, DialogTitle, SheetContent } from '@/components/ui/dialog';
import { Skeleton } from '@/components/ui/skeleton';
import { Detail, Muted } from '@/features/celebrations/Details';
import { DetailsWithHistory } from '@/features/history/DetailsWithHistory';
import { ToolContext } from '@/features/modules/tool-context';
import { revealToolPassword, useToolLicence } from '@/features/tools-licences/api';
import { errorMessage } from '@/lib/api/errors';
import { formatLocalDate } from '@/lib/format';

import { useLicence, type Licence } from './api';
import { FinanceErrorState, LicenceRenewalBadge, LicenceStatusBadge, RenewalDecisionBadge, SeatUsage } from './FinanceBadges';
import { BILLING_LABELS, costLabel, formatAud, formatMoney, formatRate, hasNoAnnualCost, MFA_LABELS, paymentLabel, perLicenceLabel, REGION_LABELS } from './finance-meta';
import { LicenceFormDialog, type LicenceFormMode } from './LicenceFormDialog';

/**
 * One tool or licence: what it is for, its account and sign-in, licences and who has them, cost (with its AUD at
 * today's rate) and renewal; with its History. In Tools & Licences its editors can also reveal the saved password.
 */
export function LicenceSheet({ licenceId, onClose, mode = 'finance' }: { licenceId: number | null; onClose: () => void; mode?: LicenceFormMode }) {
  return (
    <Dialog open={licenceId !== null} onOpenChange={(open) => !open && onClose()}>
      <SheetContent className="sm:max-w-xl">{licenceId !== null && <LicenceBody licenceId={licenceId} onClose={onClose} mode={mode} />}</SheetContent>
    </Dialog>
  );
}

function LicenceBody({ licenceId, onClose, mode }: { licenceId: number; onClose: () => void; mode: LicenceFormMode }) {
  const financeTool = useContext(ToolContext);
  const financeLicence = useLicence(mode === 'finance' ? licenceId : null);
  const toolLicence = useToolLicence(mode === 'tools' ? licenceId : null);
  const licence = mode === 'tools' ? toolLicence : financeLicence;
  const [editing, setEditing] = useState(false);

  if (licence.isPending) {
    return (
      <div className="space-y-4 p-6" role="status" aria-label="Loading the tool">
        <Skeleton className="h-12 w-2/3" />
        <Skeleton className="h-48" />
      </div>
    );
  }
  if (licence.isError) {
    const retry = () => void licence.refetch();
    return mode === 'tools' ? (
      <ErrorState error={licence.error} title="Couldn't load the tool" onRetry={retry} />
    ) : (
      <FinanceErrorState error={licence.error} title="Couldn't load the tool" onRetry={retry} />
    );
  }

  const l = licence.data;
  // Tools & Licences: the server says per tool (employees edit, managers also delete and reveal passwords); the
  // Finance Tracker: FINANCE_EDIT through the module.
  const canEdit = mode === 'tools' ? l.canEdit : (financeTool?.canEdit ?? false);
  const canManage = mode === 'tools' ? l.canManage : canEdit;
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <DialogHeader className="pr-12">
        <DialogTitle>{l.name}</DialogTitle>
        <DialogDescription>{[l.planName, l.vendor?.name ?? (l.vendorId !== null ? 'Vendor in the recycle bin' : null), l.department?.name].filter(Boolean).join(' · ') || 'No vendor'}</DialogDescription>
        <div className="flex flex-wrap items-center gap-2">
          <LicenceStatusBadge status={l.status} />
          <LicenceRenewalBadge licence={l} />
          <RenewalDecisionBadge decision={l.renewalDecision} />
          {l.autoRenewal && (
            <Badge tone="neutral">
              <RefreshCw aria-hidden />
              Auto-renews
            </Badge>
          )}
          {canEdit && (
            <Button variant="outline" size="sm" onClick={() => setEditing(true)}>
              <Pencil aria-hidden />
              Edit
            </Button>
          )}
        </div>
      </DialogHeader>
      <DetailsWithHistory type="FINANCE_LICENCE" id={l.id}>
        <div className="min-h-0 flex-1 space-y-6 overflow-y-auto px-6 pb-6">
          {l.businessPurpose && <Detail label="Business purpose">{<span className="whitespace-pre-wrap">{l.businessPurpose}</span>}</Detail>}
          <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2">
            <Detail label="Total subscription cost">{costLabel(l)}</Detail>
            <Detail label="Billing frequency">{BILLING_LABELS[l.billingCycle]}</Detail>
            <Detail label="Cost per licence">{perLicenceLabel(l) ?? <Muted>—</Muted>}</Detail>
            <Detail label="Annual cost">
              <AnnualCost licence={l} />
            </Detail>
            <Detail label="Department">{l.department?.name ?? <Muted>None</Muted>}</Detail>
            <Detail label="Billing region">{l.billingRegion ? REGION_LABELS[l.billingRegion] : <Muted>Not recorded</Muted>}</Detail>
            <Detail label="Start date">{l.startDate ? formatLocalDate(l.startDate) : <Muted>Not recorded</Muted>}</Detail>
            <Detail label={l.status === 'TRIAL' ? 'Trial ends' : 'Expiry / renewal date'}>{l.renewalDate ? formatLocalDate(l.renewalDate) : <Muted>None</Muted>}</Detail>
            <Detail label="Owner">{l.owner ? <UserCell name={l.owner.fullName} detail={l.owner.jobTitle} user={l.owner} /> : <Muted>No owner</Muted>}</Detail>
            <Detail label="Payment method">
              {paymentLabel(l) ? (
                <span className="inline-flex items-center gap-1.5">
                  <CreditCard className="size-3.5 text-muted-foreground" aria-hidden />
                  {paymentLabel(l)}
                </span>
              ) : (
                <Muted>Not recorded</Muted>
              )}
            </Detail>
          </dl>
          <section aria-label="Account and sign-in" className="space-y-3">
            <h3 className="text-sm font-medium">Account and sign-in</h3>
            <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2">
              <Detail label="Portal">
                {l.portalUrl ? (
                  <a href={l.portalUrl} target="_blank" rel="noopener noreferrer" className="inline-flex items-center gap-1 break-all text-primary hover:underline">
                    {l.portalUrl}
                    <ExternalLink className="size-3.5 shrink-0" aria-hidden />
                    <span className="sr-only">(opens in a new tab)</span>
                  </a>
                ) : (
                  <Muted>Not recorded</Muted>
                )}
              </Detail>
              <Detail label="Login">{l.loginEmail ?? <Muted>Not recorded</Muted>}</Detail>
              {mode === 'tools' && (
                <Detail label="Password">
                  <PasswordField licence={l} canReveal={canManage} />
                </Detail>
              )}
              <Detail label="Authenticator / MFA">{l.mfaMethod ? MFA_LABELS[l.mfaMethod] : <Muted>Not recorded</Muted>}</Detail>
              <Detail label="Registered email">{l.registeredEmail ?? <Muted>Not recorded</Muted>}</Detail>
              <Detail label="Registered phone">{l.registeredPhone ?? <Muted>Not recorded</Muted>}</Detail>
              <Detail label="Billing email">{l.billingEmail ?? <Muted>Not recorded</Muted>}</Detail>
            </dl>
          </section>
          {l.notes && <Detail label="Notes">{<span className="whitespace-pre-wrap">{l.notes}</span>}</Detail>}
          <section aria-label="Licences" className="space-y-3">
            <div className="flex items-center justify-between gap-3">
              <h3 className="text-sm font-medium">Licences and users</h3>
              {l.seatsFree !== null && <span className="text-xs text-muted-foreground">{l.seatsFree === 1 ? '1 licence free' : `${Math.max(0, l.seatsFree)} licences free`}</span>}
            </div>
            <SeatUsage licence={l} className="max-w-sm" />
            {l.totalUsers !== null && <p className="text-xs text-muted-foreground">{l.totalUsers === 1 ? '1 user' : `${l.totalUsers} users`} recorded in total</p>}
            {l.assignedUsers.length === 0 ? (
              <p className="flex items-center gap-2 rounded-lg border border-dashed px-4 py-3 text-sm text-muted-foreground">
                <Users className="size-4" aria-hidden />
                Nobody is assigned yet{canEdit ? '. Edit the tool to assign the people who use it.' : '.'}
              </p>
            ) : (
              <ul className="divide-y rounded-lg border" aria-label="Assigned users">
                {l.assignedUsers.map((u) => (
                  <li key={u.id} className="px-4 py-2.5">
                    <UserCell name={u.fullName} detail={u.status === 'DISABLED' ? 'Disabled account' : u.jobTitle} user={u} />
                  </li>
                ))}
              </ul>
            )}
          </section>
        </div>
      </DetailsWithHistory>
      <LicenceFormDialog open={editing} onOpenChange={setEditing} licence={l} mode={mode} canDelete={canManage} onDeleted={onClose} />
    </div>
  );
}

/** How long a revealed password stays on screen. */
const REVEAL_SECONDS = 30;

/**
 * The saved password stays on the server until an editor asks for it (each request is audited); it is then shown for
 * {@link REVEAL_SECONDS} seconds and never cached.
 */
function PasswordField({ licence, canReveal }: { licence: Licence; canReveal: boolean }) {
  const [password, setPassword] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (password === null) return;
    const timer = window.setTimeout(() => setPassword(null), REVEAL_SECONDS * 1000);
    return () => window.clearTimeout(timer);
  }, [password]);

  if (!licence.hasPassword) return <Muted>Not saved</Muted>;
  if (!canReveal) {
    return (
      <span className="inline-flex items-center gap-1.5 text-muted-foreground">
        <KeyRound className="size-3.5" aria-hidden />
        Saved. Ask the department’s manager.
      </span>
    );
  }

  async function fetchPassword(): Promise<string | null> {
    setLoading(true);
    try {
      return await revealToolPassword(licence.id);
    } catch (error) {
      toast.error(errorMessage(error));
      return null;
    } finally {
      setLoading(false);
    }
  }

  async function copy() {
    const value = password ?? (await fetchPassword());
    if (value === null) return;
    try {
      await navigator.clipboard.writeText(value);
      toast.success('Password copied');
    } catch {
      toast.error('Couldn’t copy. Reveal the password and copy it by hand.');
    }
  }

  return (
    <span className="flex flex-wrap items-center gap-1.5">
      <code className="rounded bg-muted px-1.5 py-0.5 font-mono text-xs" aria-live="polite">
        {password ?? '••••••••'}
      </code>
      <Button
        type="button"
        variant="ghost"
        size="sm"
        disabled={loading}
        onClick={() => {
          if (password !== null) setPassword(null);
          else void fetchPassword().then((value) => value !== null && setPassword(value));
        }}
      >
        {loading ? <LoaderCircle className="animate-spin" aria-hidden /> : password !== null ? <EyeOff aria-hidden /> : <Eye aria-hidden />}
        {password !== null ? 'Hide' : 'Reveal'}
      </Button>
      <Button type="button" variant="ghost" size="sm" disabled={loading} onClick={() => void copy()}>
        <Copy aria-hidden />
        Copy
      </Button>
    </span>
  );
}

/** The cost per year in its currency and in AUD at today's rate; one-off and multi-year costs have none. */
function AnnualCost({ licence }: { licence: Licence }) {
  if (licence.billingCycle === 'FREE') return <span>Free</span>;
  if (hasNoAnnualCost(licence.billingCycle)) return <Muted>None ({licence.billingCycle === 'ONE_OFF' ? 'one-time purchase' : 'multi-year'})</Muted>;
  if (licence.annualCost === null) return <Muted>—</Muted>;
  return (
    <span>
      {formatMoney(licence.annualCost, licence.currency)}
      {licence.currency !== 'AUD' && (
        <span className="block text-xs text-muted-foreground">
          {licence.annualCostAud !== null && licence.audRate
            ? `${formatAud(licence.annualCostAud)} at ${formatRate(licence.audRate.rate)}${licence.audRate.effectiveFrom ? ` (from ${formatLocalDate(licence.audRate.effectiveFrom)})` : ''}`
            : `No ${licence.currency} exchange rate yet, so it is left out of the annual total`}
        </span>
      )}
    </span>
  );
}
