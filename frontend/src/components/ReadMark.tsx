import Tooltip from '@mui/material/Tooltip';
import ArrowForward from '@mui/icons-material/ArrowForward';
import type { EntityRecord } from '../api/client';

/** The resource status whose code means "finished reading it" (resource_status.code). */
export const READ_STATUS_CODE = 'read';

/** When a resource was read, for a tooltip: "Read on 7 Dec 2026, 09:45", or a note that no date was kept. */
export function readOnLabel(readOn: unknown): string {
  if (!readOn) return 'Read (no date recorded)';
  const d = new Date(String(readOn));
  return Number.isNaN(d.getTime())
    ? `Read on ${String(readOn)}`
    : `Read on ${d.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })}`;
}

/**
 * A green arrow shown just before a resource's status chip when that status is "Read"; hovering
 * it gives the read date and time (readOn). Renders nothing for any other status or module.
 */
export function ReadMark({ record, size = 16 }: { record: Partial<EntityRecord> & Record<string, unknown>; size?: number }) {
  if (record.status?.code !== READ_STATUS_CODE) return null;
  return (
    <Tooltip title={readOnLabel(record.readOn)}>
      <ArrowForward
        aria-label={readOnLabel(record.readOn)}
        sx={{ color: 'success.main', fontSize: size, alignSelf: 'center', flexShrink: 0 }}
      />
    </Tooltip>
  );
}
