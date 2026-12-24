import { LoaderCircle, Trash2, X } from 'lucide-react';
import { useState } from 'react';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { toastDeletedMany } from '@/features/recycle-bin/undo-toast';
import { errorMessage } from '@/lib/api/errors';

import { BULK_DELETE_MAX, fetchLeadIds, useBulkDeleteLeads, type BulkDeleteResult, type LeadQuery } from './api';

const count = new Intl.NumberFormat();

function leads(n: number): string {
  return n === 1 ? '1 lead' : `${count.format(n)} leads`;
}

interface LeadBulkBarProps {
  /** The leads ticked so far (they stay ticked across pages). */
  selected: Set<number>;
  onSelect: (ids: Set<number>) => void;
  /** Every lead on this page is ticked, so "select all matching" is offered. */
  pageSelected: boolean;
  /** How many leads match the filters. */
  total: number;
  query: Omit<LeadQuery, 'page' | 'size' | 'sort'>;
}

/**
 * The bar above the lead table while leads are ticked: how many, "Select all N matching" (the server's ids for the
 * same filters, up to 1,000), "Delete" with a confirmation, and "Clear". Deleted leads go to the recycle bin, with an
 * Undo; leads the server leaves (counted in a closed month and entered by hand) are listed in a warning.
 */
export function LeadBulkBar({ selected, onSelect, pageSelected, total, query }: LeadBulkBarProps) {
  const [confirming, setConfirming] = useState(false);
  const [selectingAll, setSelectingAll] = useState(false);
  const [truncated, setTruncated] = useState(false);
  const remove = useBulkDeleteLeads();
  const n = selected.size;

  async function selectAll() {
    setSelectingAll(true);
    try {
      const result = await fetchLeadIds(query);
      onSelect(new Set(result.ids));
      setTruncated(result.truncated);
    } catch (error) {
      toast.error(errorMessage(error, "Couldn't select the leads"));
    } finally {
      setSelectingAll(false);
    }
  }

  async function onDelete() {
    try {
      const result = await remove.mutateAsync([...selected]);
      setConfirming(false);
      onSelect(new Set());
      setTruncated(false);
      report(result);
    } catch (error) {
      toast.error(errorMessage(error, "Couldn't delete the leads"));
    }
  }

  return (
    <div className="flex flex-wrap items-center gap-x-4 gap-y-2 border-b bg-accent/40 px-6 py-2.5 text-sm" role="region" aria-label="Selected leads">
      <span className="font-medium">{leads(n)} selected</span>
      {pageSelected && n < Math.min(total, BULK_DELETE_MAX) && (
        <Button variant="link" size="sm" className="h-auto p-0" disabled={selectingAll} onClick={() => void selectAll()}>
          {selectingAll && <LoaderCircle className="animate-spin" aria-hidden />}
          Select all {leads(total)} matching
        </Button>
      )}
      {truncated && <span className="text-xs text-muted-foreground">The newest {count.format(BULK_DELETE_MAX)} are selected; delete them, then select the rest.</span>}
      <div className="ml-auto flex gap-2">
        <Button variant="ghost" size="sm" onClick={() => (onSelect(new Set()), setTruncated(false))}>
          <X aria-hidden />
          Clear
        </Button>
        <Button variant="destructive" size="sm" onClick={() => setConfirming(true)}>
          <Trash2 aria-hidden />
          Delete {leads(n)}
        </Button>
      </div>

      <Dialog open={confirming} onOpenChange={(open) => !remove.isPending && setConfirming(open)}>
        <DialogContent className="max-w-md">
          <DialogHeader>
            <DialogTitle>Delete {leads(n)}?</DialogTitle>
            <DialogDescription>They move to the recycle bin, and come off the summary, the trend and the targets.</DialogDescription>
          </DialogHeader>
          <DialogBody className="space-y-2 text-sm text-muted-foreground">
            <p>Right after deleting you can undo it; later, a Super Admin can restore them from the Recycle Bin.</p>
            <p>Uploaded leads can be deleted from any month. Leads entered by hand in a closed month are left as they are, unless you are a Super Admin.</p>
          </DialogBody>
          <DialogFooter>
            <Button variant="outline" disabled={remove.isPending} onClick={() => setConfirming(false)}>
              Cancel
            </Button>
            <Button variant="destructive" disabled={remove.isPending} onClick={() => void onDelete()}>
              {remove.isPending ? <LoaderCircle className="animate-spin" aria-hidden /> : <Trash2 aria-hidden />}
              Delete {leads(n)}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}

function report({ deletedIds, skipped }: BulkDeleteResult) {
  if (deletedIds.length > 0) toastDeletedMany(`${leads(deletedIds.length)} deleted`, 'MARKETING_LEAD', deletedIds);
  if (skipped.length > 0) {
    const first = skipped[0]!;
    const name = first.code ?? `Lead ${first.id}`;
    toast.warning(`${leads(skipped.length)} not deleted`, {
      description: skipped.length === 1 ? `${name}: ${first.reason}` : `${name} and ${skipped.length - 1} more. ${first.reason}`,
      duration: 10_000,
    });
  }
}
