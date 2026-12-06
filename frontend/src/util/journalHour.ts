/**
 * Whether the journal accounts for the past hour: some entry has started by now and ends within the
 * last hour. An entry with no end is a moment, not a span: it counts only if it started within the
 * last hour — otherwise the day's Board entry (12:00, no end) would cover the whole afternoon.
 */
export function journalCoversPastHour(events: { start: string; end?: string | null }[], now: Date): boolean {
  const t = now.getTime();
  const cutoff = t - 60 * 60 * 1000;
  return events.some((e) => {
    const s = new Date(e.start).getTime();
    if (Number.isNaN(s) || s > t) return false;
    if (!e.end) return s >= cutoff;
    const end = new Date(e.end).getTime();
    return !Number.isNaN(end) && end >= cutoff;
  });
}

/** yyyy-MM-dd in local time. */
export function localDate(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}
