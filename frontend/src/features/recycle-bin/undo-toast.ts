import { toast } from 'sonner';

import { errorMessage } from '@/lib/api/errors';
import { queryClient } from '@/lib/query-client';

import type { ChildRecordType, HistoryRecordType } from '@/features/history/api';

import { undoDelete } from './api';

/** How long the "Undo" button stays (the server allows the undo for two minutes). */
export const UNDO_TOAST_MS = 8_000;

/**
 * The toast after deleting a record: deleted items go to the recycle bin, so whoever deleted one can bring it straight
 * back with "Undo". Every query is refetched afterwards, so the record reappears wherever it was listed.
 */
export function toastDeleted(message: string, entityType: HistoryRecordType | ChildRecordType, entityId: number): void {
  toast.success(message, {
    description: 'Moved to the recycle bin.',
    duration: UNDO_TOAST_MS,
    action: {
      label: 'Undo',
      onClick: () => {
        undoDelete(entityType, entityId)
          .then(async (restored) => {
            await queryClient.invalidateQueries();
            toast.success(restored.label ? `${restored.label} restored` : 'Restored');
          })
          .catch((error: unknown) => toast.error(errorMessage(error, "Couldn't undo the delete")));
      },
    },
  });
}

/** How many restores "Undo" sends at once after a bulk delete. */
const UNDO_BATCH = 8;

/**
 * The toast after deleting many records at once: "Undo" brings every one of them back from the recycle bin (each is
 * restored on its own, a few at a time; any that can't come back are counted in the error).
 */
export function toastDeletedMany(message: string, entityType: HistoryRecordType, entityIds: number[]): void {
  toast.success(message, {
    description: 'Moved to the recycle bin.',
    duration: UNDO_TOAST_MS,
    action: {
      label: 'Undo',
      onClick: () => {
        void restoreAll(entityType, entityIds).then(async ({ restored, failed }) => {
          await queryClient.invalidateQueries();
          if (failed === 0) toast.success(restored === 1 ? '1 restored' : `${restored} restored`);
          else toast.error(`${restored} restored, ${failed} couldn't be restored`, { description: 'Restore them from the Recycle Bin.' });
        });
      },
    },
  });
}

async function restoreAll(entityType: HistoryRecordType, entityIds: number[]): Promise<{ restored: number; failed: number }> {
  let restored = 0;
  let failed = 0;
  for (let i = 0; i < entityIds.length; i += UNDO_BATCH) {
    const results = await Promise.allSettled(entityIds.slice(i, i + UNDO_BATCH).map((id) => undoDelete(entityType, id)));
    results.forEach((r) => (r.status === 'fulfilled' ? restored++ : failed++));
  }
  return { restored, failed };
}
