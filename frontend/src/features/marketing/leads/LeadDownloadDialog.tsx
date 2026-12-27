import { Download, LoaderCircle } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { toast } from 'sonner';

import { FormBanner, FormField } from '@/components/common/FormField';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { errorMessage } from '@/lib/api/errors';

import { periodLabel } from '../marketing-format';
import { LEAD_SOURCES, type LeadSource } from '../targets/api';
import { LEAD_SOURCE_LABELS } from '../targets/target-meta';
import {
  EMAIL_ENGAGEMENTS,
  exportLeads,
  LEAD_FOLLOW_UP_STATUSES,
  LEAD_STATUSES,
  LEAD_TYPES,
  type EmailEngagement,
  type LeadFollowUpStatus,
  type LeadQuery,
  type LeadRecordType,
  type LeadStatus,
  type LeadType,
} from './api';
import { EMAIL_ENGAGEMENT_LABELS, LEAD_FOLLOW_UP_LABELS, LEAD_RECORD_TYPE_LABELS, LEAD_STATUS_LABELS, LEAD_TYPE_LABELS } from './lead-meta';

type Period = 'month' | 'year' | 'range' | 'all';

interface LeadDownloadDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** The page's month, for the "this month" choice. */
  month: number;
  year: number;
  /** The page shows the whole year: start with it chosen. */
  wholeYear?: boolean;
  /** The page's owner filter, kept in the download. */
  ownerId?: number;
  /** "Today" from the server, the latest date a range can end on. */
  today?: string;
  /** Lead types ticked when the dialog opens (the list's tab). */
  initialTypes?: LeadType[];
}

/** Download a lead report as CSV, choosing the lead types, the dates and other filters. */
export function LeadDownloadDialog({ open, onOpenChange, ...props }: LeadDownloadDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-xl">{open && <DownloadForm {...props} onDone={() => onOpenChange(false)} />}</DialogContent>
    </Dialog>
  );
}

function DownloadForm({ month, year, wholeYear, ownerId, today, initialTypes, onDone }: Omit<LeadDownloadDialogProps, 'open' | 'onOpenChange'> & { onDone: () => void }) {
  const [types, setTypes] = useState<LeadType[]>(initialTypes && initialTypes.length > 0 ? initialTypes : LEAD_TYPES);
  const [period, setPeriod] = useState<Period>(wholeYear ? 'year' : 'month');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [channel, setChannel] = useState('');
  const [status, setStatus] = useState('');
  const [followUp, setFollowUp] = useState('');
  const [recordType, setRecordType] = useState('');
  const [engagement, setEngagement] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [banner, setBanner] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  function toggle(type: LeadType, checked: boolean) {
    setTypes((current) => (checked ? LEAD_TYPES.filter((t) => t === type || current.includes(t)) : current.filter((t) => t !== type)));
  }

  function validate(): Record<string, string> {
    const found: Record<string, string> = {};
    if (types.length === 0) found.types = 'Choose at least one lead type';
    if (period === 'range') {
      if (!from && !to) found.from = 'Choose a start date, an end date or both';
      if (from && to && from > to) found.to = 'The end date must be on or after the start date';
    }
    return found;
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setBanner(null);
    const found = validate();
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    const query: Omit<LeadQuery, 'page' | 'size' | 'sort'> = {
      // Every type ticked is the same as no type filter.
      leadType: types.length === LEAD_TYPES.length ? undefined : types,
      source: channel ? [channel as LeadSource] : undefined,
      status: status ? [status as LeadStatus] : undefined,
      followUp: followUp ? [followUp as LeadFollowUpStatus] : undefined,
      recordType: recordType ? [recordType as LeadRecordType] : undefined,
      engagement: engagement ? [engagement as EmailEngagement] : undefined,
      ownerId,
      month: period === 'month' ? month : undefined,
      year: period === 'month' ? year : undefined,
      from: period === 'year' ? `${year}-01-01` : period === 'range' && from ? from : undefined,
      to: period === 'year' ? `${year}-12-31` : period === 'range' && to ? to : undefined,
    };
    setBusy(true);
    try {
      await exportLeads(query);
      toast.success('Lead report downloaded');
      onDone();
    } catch (error) {
      setBanner(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={(e) => void onSubmit(e)} noValidate className="flex min-h-0 flex-1 flex-col">
      <DialogHeader>
        <DialogTitle>Download leads</DialogTitle>
        <DialogDescription>A CSV report with every lead field. Choose which leads to include.</DialogDescription>
      </DialogHeader>
      <DialogBody className="space-y-5">
        <FormBanner message={banner} />
        <fieldset className="space-y-2" aria-describedby="download-types-message">
          <legend className="text-sm font-medium">
            Lead types <span className="text-destructive">*</span>
          </legend>
          <div className="flex flex-wrap gap-x-5 gap-y-2">
            {LEAD_TYPES.map((type) => (
              <label key={type} className="flex items-center gap-2 text-sm">
                <Checkbox checked={types.includes(type)} onChange={(e) => toggle(type, e.target.checked)} />
                {LEAD_TYPE_LABELS[type]}
              </label>
            ))}
          </div>
          <p id="download-types-message" className="text-xs text-destructive" role={errors.types ? 'alert' : undefined}>
            {errors.types}
          </p>
        </fieldset>

        <fieldset className="space-y-3">
          <legend className="text-sm font-medium">Date received</legend>
          <div role="radiogroup" aria-label="Date received" className="flex flex-wrap gap-x-5 gap-y-2">
            {(
              [
                ['month', periodLabel(month, year)],
                ['year', `All of ${year}`],
                ['range', 'Date range'],
                ['all', 'All dates'],
              ] as const
            ).map(([value, label]) => (
              <label key={value} className="flex items-center gap-2 text-sm">
                <input type="radio" name="download-period" value={value} checked={period === value} onChange={() => setPeriod(value)} className="size-4 accent-primary" />
                {label}
              </label>
            ))}
          </div>
          {period === 'range' && (
            <div className="grid gap-4 sm:grid-cols-2 [&>*]:min-w-0">
              <FormField id="download-from" label="From" error={errors.from}>
                <Input id="download-from" type="date" max={to || today} value={from} aria-invalid={errors.from ? true : undefined} aria-describedby="download-from-message" onChange={(e) => setFrom(e.target.value)} />
              </FormField>
              <FormField id="download-to" label="To" error={errors.to}>
                <Input id="download-to" type="date" min={from || undefined} max={today} value={to} aria-invalid={errors.to ? true : undefined} aria-describedby="download-to-message" onChange={(e) => setTo(e.target.value)} />
              </FormField>
            </div>
          )}
        </fieldset>

        <div className="grid gap-4 sm:grid-cols-2 [&>*]:min-w-0 [&_select]:w-full">
          <FormField id="download-channel" label="Channel">
            <Select id="download-channel" value={channel} onChange={(e) => setChannel(e.target.value)}>
              <option value="">All channels</option>
              {LEAD_SOURCES.map((s) => (
                <option key={s} value={s}>
                  {LEAD_SOURCE_LABELS[s]}
                </option>
              ))}
            </Select>
          </FormField>
          <FormField id="download-status" label="Lead status">
            <Select id="download-status" value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="">All statuses</option>
              {LEAD_STATUSES.map((s) => (
                <option key={s} value={s}>
                  {LEAD_STATUS_LABELS[s]}
                </option>
              ))}
            </Select>
          </FormField>
          <FormField id="download-follow-up" label="Follow-up status">
            <Select id="download-follow-up" value={followUp} onChange={(e) => setFollowUp(e.target.value)}>
              <option value="">All follow-ups</option>
              {LEAD_FOLLOW_UP_STATUSES.map((s) => (
                <option key={s} value={s}>
                  {LEAD_FOLLOW_UP_LABELS[s]}
                </option>
              ))}
            </Select>
          </FormField>
          <FormField id="download-record-type" label="Record type">
            <Select id="download-record-type" value={recordType} onChange={(e) => setRecordType(e.target.value)}>
              <option value="">Individuals and companies</option>
              {(['INDIVIDUAL', 'COMPANY'] as LeadRecordType[]).map((r) => (
                <option key={r} value={r}>
                  {LEAD_RECORD_TYPE_LABELS[r]}
                </option>
              ))}
            </Select>
          </FormField>
          <FormField id="download-engagement" label="Email engagement" hint="Email campaign leads only">
            <Select id="download-engagement" value={engagement} onChange={(e) => setEngagement(e.target.value)}>
              <option value="">Any engagement</option>
              {EMAIL_ENGAGEMENTS.map((e) => (
                <option key={e} value={e}>
                  {EMAIL_ENGAGEMENT_LABELS[e]}
                </option>
              ))}
            </Select>
          </FormField>
        </div>
      </DialogBody>
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" disabled={busy}>
          {busy ? <LoaderCircle className="animate-spin" aria-hidden /> : <Download aria-hidden />}
          Download CSV
        </Button>
      </DialogFooter>
    </form>
  );
}
