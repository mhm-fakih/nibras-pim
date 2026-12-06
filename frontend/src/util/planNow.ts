/**
 * Whether a plan covers the moment `now`: it has started and not yet ended. A plan with no end
 * counts for the hour after its start. Recurring occurrences (virtual events) count like any other.
 * Used to quiet the "No timer running" nudge — a planned hour is accounted for even with no timer.
 */
export function planCoversNow(events: { start: string; end?: string | null }[], now: Date): boolean {
  const t = now.getTime();
  return events.some((e) => {
    const s = new Date(e.start).getTime();
    if (Number.isNaN(s) || s > t) return false;
    const end = e.end ? new Date(e.end).getTime() : s + 60 * 60 * 1000;
    return !Number.isNaN(end) && end > t;
  });
}
