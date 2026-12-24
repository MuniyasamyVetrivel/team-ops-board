import { Briefcase, Building, CalendarDays, Factory, Globe, Link as LinkIcon, Lock, Mail, MapPin, Pencil, Phone, Users } from 'lucide-react';
import type { ReactNode } from 'react';
import { useState } from 'react';
import { toast } from 'sonner';

import { ErrorState } from '@/components/common/ErrorState';
import { UserCell } from '@/components/common/UserAvatar';
import { Button } from '@/components/ui/button';
import { Dialog, DialogDescription, DialogHeader, DialogTitle, SheetContent } from '@/components/ui/dialog';
import { Skeleton } from '@/components/ui/skeleton';
import { DetailsWithHistory } from '@/features/history/DetailsWithHistory';
import { parseLocalDate } from '@/features/tasks/task-meta';
import { errorMessage } from '@/lib/api/errors';

import { LEAD_SOURCE_LABELS } from '../targets/target-meta';
import { LEAD_STATUSES, useChangeLeadStatus, useLead, type Lead, type LeadStatus } from './api';
import { LeadFormDialog } from './LeadFormDialog';
import { FollowUpBadge, LeadStatusBadge, LeadTypeBadge } from './LeadBadges';
import { EMAIL_ENGAGEMENT_LABELS, LEAD_ORIGIN_LABELS, LEAD_RECORD_TYPE_LABELS, LEAD_TYPE_HINTS, LEAD_STATUS_LABELS, LINK_KIND_LABELS } from './lead-meta';
import { LEAD_SOURCE_TYPES, SOURCE_FIELD_META, sourceLabel } from './lead-sources';

const dayFormat = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
const timeFormat = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit' });

interface LeadSheetProps {
  leadId: number | null;
  onOpenChange: (open: boolean) => void;
  canEdit: boolean;
}

/** Only http(s) links are rendered as links; anything else stays text. */
function safeHref(value: string): string | null {
  return /^https?:\/\//i.test(value) ? value : null;
}

function ExternalLink({ value }: { value: string | null }) {
  if (!value) return null;
  const href = safeHref(value);
  return href ? (
    <a className="break-all hover:underline" href={href} target="_blank" rel="noreferrer noopener">
      {value}
    </a>
  ) : (
    <span className="break-all">{value}</span>
  );
}

/** A lead: contact details, source, status and follow-up (status changed on its own, audited). */
export function LeadSheet({ leadId, onOpenChange, canEdit }: LeadSheetProps) {
  return (
    <Dialog open={leadId !== null} onOpenChange={onOpenChange}>
      <SheetContent className="sm:max-w-xl">{leadId !== null && <LeadBody leadId={leadId} canEdit={canEdit} onClose={() => onOpenChange(false)} />}</SheetContent>
    </Dialog>
  );
}

function LeadBody({ leadId, canEdit, onClose }: { leadId: number; canEdit: boolean; onClose: () => void }) {
  const lead = useLead(leadId);
  const [editing, setEditing] = useState(false);

  if (lead.isPending) {
    return (
      <div className="space-y-4 p-6" role="status" aria-label="Loading the lead">
        <Skeleton className="h-8 w-2/3" />
        <Skeleton className="h-10" />
        <Skeleton className="h-48" />
      </div>
    );
  }
  if (lead.isError) {
    return <ErrorState error={lead.error} title="Couldn't load the lead" onRetry={() => void lead.refetch()} />;
  }

  const l = lead.data;
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <DialogHeader className="pr-12">
        <div className="flex flex-wrap items-center gap-2">
          <DialogTitle>{l.displayName}</DialogTitle>
          <LeadTypeBadge type={l.leadType} />
          <LeadStatusBadge status={l.status} />
          <FollowUpBadge status={l.followUpStatus} />
        </div>
        <DialogDescription className="flex flex-wrap items-center gap-x-2 gap-y-1">
          <span className="font-mono text-xs">{l.code}</span>
          <span aria-hidden>·</span>
          <span>{LEAD_RECORD_TYPE_LABELS[l.recordType]}</span>
          {l.recordType === 'INDIVIDUAL' && l.company && (
            <>
              <span aria-hidden>·</span>
              <span>{l.company}</span>
            </>
          )}
          <span aria-hidden>·</span>
          <span>{sourceLabel(l.sourceType)}</span>
        </DialogDescription>
        {canEdit && (
          <div>
            <Button variant="outline" size="sm" onClick={() => setEditing(true)}>
              <Pencil aria-hidden />
              Edit lead
            </Button>
          </div>
        )}
      </DialogHeader>
      <DetailsWithHistory type="MARKETING_LEAD" id={l.id}>
        <div className="min-h-0 flex-1 space-y-6 overflow-y-auto px-6 pb-6">
          {canEdit && <StatusPicker lead={l} />}

          <section aria-labelledby="lead-contact" className="space-y-2">
            <h3 id="lead-contact" className="text-sm font-semibold">
              {l.recordType === 'INDIVIDUAL' ? 'Contact' : 'Company'}
            </h3>
            <ul className="space-y-1.5 text-sm">
              {l.recordType === 'INDIVIDUAL' && (
                <>
                  <ContactLine icon={Briefcase} label="Designation">
                    {l.designation}
                  </ContactLine>
                  <ContactLine icon={Mail} label="Email">
                    {l.email ? (
                      <a className="hover:underline" href={`mailto:${l.email}`}>
                        {l.email}
                      </a>
                    ) : null}
                  </ContactLine>
                  <ContactLine icon={Phone} label="Contact number">
                    {l.phone}
                  </ContactLine>
                  <ContactLine icon={LinkIcon} label="LinkedIn profile">
                    <ExternalLink value={l.linkedinUrl} />
                  </ContactLine>
                </>
              )}
              <ContactLine icon={Building} label="Company">
                {l.company}
              </ContactLine>
              <ContactLine icon={Globe} label="Company website">
                <ExternalLink value={l.companyWebsite} />
              </ContactLine>
              <ContactLine icon={LinkIcon} label="Company LinkedIn page">
                <ExternalLink value={l.companyLinkedinUrl} />
              </ContactLine>
              {l.industry && (
                <ContactLine icon={Factory} label="Industry">
                  {l.industry}
                </ContactLine>
              )}
              {l.companySize && (
                <ContactLine icon={Users} label="Employees count">
                  {l.companySize} employees
                </ContactLine>
              )}
              {l.companyLocation && (
                <ContactLine icon={Building} label="Company location">
                  {l.companyLocation}
                </ContactLine>
              )}
              {l.location && (
                <ContactLine icon={MapPin} label={l.recordType === 'INDIVIDUAL' ? 'Contact location' : 'Visitor location'}>
                  {l.location}
                </ContactLine>
              )}
              <ContactLine icon={MapPin} label="Country">
                {l.country}
              </ContactLine>
            </ul>
          </section>

          <section aria-labelledby="lead-source-heading" className="space-y-2">
            <h3 id="lead-source-heading" className="text-sm font-semibold">
              Lead source
            </h3>
            <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2 [&>*]:min-w-0">
              <Detail label="Received">
                <span className="inline-flex flex-wrap items-center gap-1">
                  <CalendarDays className="size-3.5 text-muted-foreground" aria-hidden />
                  {dayFormat.format(parseLocalDate(l.leadDate))}
                  {l.receivedTime && <span>· {l.receivedTime.slice(0, 5)}</span>}
                  {l.countLocked && (
                    <span className="inline-flex items-center gap-1 text-xs text-muted-foreground" title="The month is closed: date and source stay as counted">
                      <Lock className="size-3.5" aria-hidden />
                      Month closed
                    </span>
                  )}
                </span>
              </Detail>
              <Detail label="Source">
                {sourceLabel(l.sourceType)}
                <span className="block text-xs text-muted-foreground">{l.counted ? `Counts as ${LEAD_SOURCE_LABELS[l.source]}` : l.leadType !== 'PROSPECTIVE' ? LEAD_TYPE_HINTS[l.leadType] : 'Spam: counts nowhere'}</span>
              </Detail>
              {l.emailEngagement && <Detail label="Email engagement">{EMAIL_ENGAGEMENT_LABELS[l.emailEngagement]}</Detail>}
              {LEAD_SOURCE_TYPES[l.sourceType].fields.map((key) => (
                <Detail key={key} label={SOURCE_FIELD_META[key].label}>
                  {l.sourceFields[key] ? (
                    key === 'postUrl' || key === 'landingPage' ? (
                      <ExternalLink value={l.sourceFields[key]} />
                    ) : (
                      <span className="whitespace-pre-line">{l.sourceFields[key]}</span>
                    )
                  ) : (
                    <span className="text-muted-foreground">—</span>
                  )}
                </Detail>
              ))}
              {l.link && (
                <Detail label="Linked campaign or content">
                  {l.link.name}
                  <span className="block text-xs text-muted-foreground">
                    {LINK_KIND_LABELS[l.link.kind]}
                    {l.link.date && ` · ${dayFormat.format(parseLocalDate(l.link.date))}`}
                  </span>
                </Detail>
              )}
            </dl>
          </section>

          <section aria-labelledby="lead-details" className="space-y-2">
            <h3 id="lead-details" className="text-sm font-semibold">
              Follow-up
            </h3>
            <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2 [&>*]:min-w-0">
              <Detail label="Follow-up status">
                <FollowUpBadge status={l.followUpStatus} />
              </Detail>
              <Detail label="Last contacted">{l.lastContactedAt ? timeFormat.format(new Date(l.lastContactedAt)) : <span className="text-muted-foreground">Not yet</span>}</Detail>
              <Detail label="Owner">{l.owner ? <UserCell name={l.owner.fullName} user={l.owner} /> : <span className="text-muted-foreground">No owner</span>}</Detail>
              <Detail label="Department">{l.department?.name ?? <span className="text-muted-foreground">None</span>}</Detail>
              <Detail label="Recorded from">
                {LEAD_ORIGIN_LABELS[l.provider]}
                {l.externalId && <span className="block font-mono text-xs text-muted-foreground">{l.externalId}</span>}
              </Detail>
            </dl>
          </section>

          <Note id="lead-notes-heading" title="M-Team notes" text={l.notes} />
          <Note id="lead-sales-heading" title="S-Team update" text={l.salesUpdate} />

          <p className="text-xs text-muted-foreground">
            Added by {l.createdBy?.fullName ?? 'Unknown'} · {timeFormat.format(new Date(l.createdAt))}
            {l.updatedAt !== l.createdAt && ` · updated ${timeFormat.format(new Date(l.updatedAt))}`}
          </p>
        </div>
      </DetailsWithHistory>
      <LeadFormDialog open={editing} onOpenChange={setEditing} lead={l} onDeleted={onClose} />
    </div>
  );
}

/** One click per status; the change is saved (with the lead's version) and audited on its own. */
function StatusPicker({ lead }: { lead: Lead }) {
  const change = useChangeLeadStatus(lead.id);

  async function onPick(status: LeadStatus) {
    try {
      await change.mutateAsync({ version: lead.version, status });
      toast.success(`${lead.code} is now ${LEAD_STATUS_LABELS[status].toLowerCase()}`);
    } catch (error) {
      toast.error(errorMessage(error));
    }
  }

  return (
    <div role="group" aria-label="Change status" className="flex flex-wrap gap-1.5">
      {LEAD_STATUSES.map((s) => (
        <Button key={s} type="button" size="sm" variant={s === lead.status ? 'default' : 'outline'} aria-pressed={s === lead.status} disabled={change.isPending || s === lead.status} onClick={() => void onPick(s)}>
          {LEAD_STATUS_LABELS[s]}
        </Button>
      ))}
    </div>
  );
}

function Note({ id, title, text }: { id: string; title: string; text: string | null }) {
  return (
    <section aria-labelledby={id} className="space-y-2">
      <h3 id={id} className="text-sm font-semibold">
        {title}
      </h3>
      {text ? <p className="rounded-lg border bg-muted/30 px-3 py-2 text-sm whitespace-pre-line">{text}</p> : <p className="text-sm text-muted-foreground">Nothing yet</p>}
    </section>
  );
}

function ContactLine({ icon: Icon, label, children }: { icon: typeof Mail; label: string; children: ReactNode }) {
  return (
    <li className="flex min-w-0 items-start gap-2">
      <Icon className="mt-0.5 size-4 shrink-0 text-muted-foreground" aria-hidden />
      <span className="sr-only">{label}:</span>
      {children ?? <span className="text-muted-foreground">No {label.toLowerCase()}</span>}
    </li>
  );
}

function Detail({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt className="text-xs text-muted-foreground">{label}</dt>
      <dd className="mt-0.5 break-words">{children}</dd>
    </div>
  );
}
