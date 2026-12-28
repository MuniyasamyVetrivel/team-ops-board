import { Mail, Pencil, Phone } from 'lucide-react';
import { useMemo, useState } from 'react';

import { AttachmentList } from '@/components/common/AttachmentList';
import { ErrorState } from '@/components/common/ErrorState';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Dialog, DialogDescription, DialogHeader, DialogTitle, SheetContent } from '@/components/ui/dialog';
import { Skeleton } from '@/components/ui/skeleton';
import { Detail, Muted } from '@/features/celebrations/Details';
import { DetailsWithHistory } from '@/features/history/DetailsWithHistory';
import { toastDeleted } from '@/features/recycle-bin/undo-toast';
import { formatRelative } from '@/lib/format';

import { downloadPocAttachment, POC_TYPE_LABELS, useChangePocAttachments, usePocAttachments, usePocContact, usePocImage, type PocAttachment } from './api';
import { PocFormDialog } from './PocFormDialog';

/** One contact: every detail, its images and files, and its History. */
export function PocSheet({ contactId, canEdit, onClose }: { contactId: number | null; canEdit: boolean; onClose: () => void }) {
  return (
    <Dialog open={contactId !== null} onOpenChange={(open) => !open && onClose()}>
      <SheetContent className="sm:max-w-xl">{contactId !== null && <PocBody key={contactId} id={contactId} canEdit={canEdit} onClose={onClose} />}</SheetContent>
    </Dialog>
  );
}

function PocBody({ id, canEdit, onClose }: { id: number; canEdit: boolean; onClose: () => void }) {
  const contact = usePocContact(id);
  const [editing, setEditing] = useState(false);

  if (contact.isPending) {
    return (
      <div className="space-y-4 p-6" role="status" aria-label="Loading the contact">
        <DialogTitle className="sr-only">Contact</DialogTitle>
        <Skeleton className="h-12 w-2/3" />
        <Skeleton className="h-48" />
      </div>
    );
  }
  if (contact.isError) {
    return (
      <>
        <DialogTitle className="sr-only">Contact</DialogTitle>
        <ErrorState error={contact.error} title="Couldn't load the contact" onRetry={() => void contact.refetch()} />
      </>
    );
  }

  const c = contact.data;
  const none = <Muted>—</Muted>;
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <DialogHeader className="pr-12">
        <DialogTitle>{c.fullName}</DialogTitle>
        <DialogDescription>{[c.designation, c.companyName].filter(Boolean).join(' · ')}</DialogDescription>
        <div className="flex flex-wrap items-center gap-2">
          <Badge tone="primary">{POC_TYPE_LABELS[c.pocType]}</Badge>
          {canEdit && (
            <Button variant="outline" size="sm" onClick={() => setEditing(true)}>
              <Pencil aria-hidden />
              Edit contact
            </Button>
          )}
        </div>
      </DialogHeader>
      <DetailsWithHistory type="POINT_OF_CONTACT" id={c.id}>
        <div className="min-h-0 flex-1 space-y-6 overflow-y-auto px-6 pb-6">
          <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2">
            <Detail label="Service provider / company">{c.companyName}</Detail>
            <Detail label="Tool / item / service">{c.serviceName ?? none}</Detail>
            <Detail label="Category">{c.category ?? none}</Detail>
            <Detail label="Customer / account ID">{c.accountId ?? none}</Detail>
            <Detail label="Email address">{c.email ? <EmailLink value={c.email} /> : none}</Detail>
            <Detail label="Alternate email address">{c.alternateEmail ? <EmailLink value={c.alternateEmail} /> : none}</Detail>
            <Detail label="Phone number">{c.phone ? <PhoneLink value={c.phone} /> : none}</Detail>
            <Detail label="Alternate phone number">{c.alternatePhone ? <PhoneLink value={c.alternatePhone} /> : none}</Detail>
            <Detail label="Country">{c.country ?? none}</Detail>
            <Detail label="Address">{c.address ? <span className="whitespace-pre-wrap">{c.address}</span> : none}</Detail>
            <Detail label="Notes">{c.notes ? <span className="whitespace-pre-wrap">{c.notes}</span> : none}</Detail>
            <Detail label="Last updated">{formatRelative(c.updatedAt)}</Detail>
          </dl>
          <Attachments id={c.id} canEdit={canEdit} />
        </div>
      </DetailsWithHistory>
      <PocFormDialog open={editing} onOpenChange={setEditing} contact={c} onDeleted={onClose} />
    </div>
  );
}

export function EmailLink({ value }: { value: string }) {
  return (
    <a href={`mailto:${value}`} className="inline-flex max-w-full items-center gap-1.5 hover:underline">
      <Mail className="size-3.5 shrink-0 text-muted-foreground" aria-hidden />
      <span className="truncate">{value}</span>
    </a>
  );
}

export function PhoneLink({ value }: { value: string }) {
  return (
    <a href={`tel:${value.replace(/[^\d+]/g, '')}`} className="inline-flex items-center gap-1.5 whitespace-nowrap hover:underline">
      <Phone className="size-3.5 shrink-0 text-muted-foreground" aria-hidden />
      {value}
    </a>
  );
}

function Attachments({ id, canEdit }: { id: number; canEdit: boolean }) {
  const files = usePocAttachments(id);
  const { upload, remove } = useChangePocAttachments(id);
  const images = files.data?.filter((f) => f.contentType.startsWith('image/')) ?? [];
  return (
    <section aria-label="Images and attachments" className="space-y-3">
      <h3 className="text-sm font-medium">Images / attachments</h3>
      {files.isError ? (
        <ErrorState error={files.error} title="Couldn't load the attachments" onRetry={() => void files.refetch()} />
      ) : (
        <>
          {images.length > 0 && (
            <div className="grid grid-cols-2 gap-3">
              {images.map((image) => (
                <ImagePreview key={image.fileId} contactId={id} image={image} />
              ))}
            </div>
          )}
          <AttachmentList
            files={files.data}
            canEdit={canEdit}
            uploading={upload.isPending}
            onUpload={(file) => upload.mutateAsync(file)}
            onRemove={(file) => remove.mutateAsync(file.fileId).then(() => toastDeleted(`${file.fileName} removed`, 'CONTACT_ATTACHMENT', file.id))}
            onDownload={(file) => downloadPocAttachment(id, file)}
          />
        </>
      )}
    </section>
  );
}

/** Nothing when the image can't be loaded: the file is still in the list below. */
function ImagePreview({ contactId, image }: { contactId: number; image: PocAttachment }) {
  const blob = usePocImage(contactId, image.fileId);
  const url = useMemo(() => (blob.data ? URL.createObjectURL(blob.data) : null), [blob.data]);
  if (blob.isPending) return <Skeleton className="h-36" />;
  if (!url) return null;
  return <img src={url} onLoad={() => URL.revokeObjectURL(url)} alt={image.fileName} className="h-36 w-full rounded-lg border bg-muted/40 object-contain" />;
}
