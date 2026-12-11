import { journalCoversPastHour } from './journalHour';

type Span = { start: string; end?: string | null };

/**
 * Whether a plan overlaps the past hour (started by now, ends after an hour ago). A plan with no
 * end counts for the hour after its start. Stands in for a journal entry: planned work is assumed
 * done, so the 🔴 "nothing journaled" mark stays off without a journal entry repeating it.
 */
export function planCoversPastHour(events: { start: string; end?: string | null }[], now: Date): boolean {
  const t = now.getTime();
  const cutoff = t - 60 * 60 * 1000;
  return events.some((e) => {
    const s = new Date(e.start).getTime();
    if (Number.isNaN(s) || s > t) return false;
    const end = e.end ? new Date(e.end).getTime() : s + 60 * 60 * 1000;
    return !Number.isNaN(end) && end > cutoff;
  });
}

/**
 * The one rule behind every nudge and mark: the hour is accounted for when EITHER a plan covers it
 * (now or the past hour) OR a journal entry covers the past hour. journal-nudge.sh does the same.
 */
export function hourAccountedFor(plans: Span[], journals: Span[], now: Date): boolean {
  return planCoversPastHour(plans, now) || journalCoversPastHour(journals, now);
}
