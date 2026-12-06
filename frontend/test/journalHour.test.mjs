import { journalCoversPastHour, localDate } from '../src/util/journalHour';

/** The tab's red dot: does a journal entry cover the past hour? */
export default function run() {
  let fail = 0;
  const check = (name, got, want) => {
    const ok = JSON.stringify(got) === JSON.stringify(want);
    if (!ok) fail++;
    console.log(ok ? '  ok  ' : '  FAIL', name, ok ? '' : `\n        got:  ${JSON.stringify(got)}\n        want: ${JSON.stringify(want)}`);
  };
  const now = new Date(2026, 11, 5, 16, 0, 0);
  check('no entries', journalCoversPastHour([], now), false);
  check('ended 30 min ago', journalCoversPastHour([{ start: '2026-12-05T14:00:00', end: '2026-12-05T15:30:00' }], now), true);
  check('ended exactly an hour ago', journalCoversPastHour([{ start: '2026-12-05T14:00:00', end: '2026-12-05T15:00:00' }], now), true);
  check('ended 2 hours ago', journalCoversPastHour([{ start: '2026-12-05T13:00:00', end: '2026-12-05T14:00:00' }], now), false);
  check('no end, started 20 min ago', journalCoversPastHour([{ start: '2026-12-05T15:40:00' }], now), true);
  check('no end, started at noon (the Board entry)', journalCoversPastHour([{ start: '2026-12-05T12:00:00' }], now), false);
  check('starts later', journalCoversPastHour([{ start: '2026-12-05T17:00:00', end: '2026-12-05T18:00:00' }], now), false);
  check('local date', localDate(now), '2026-12-05');
  return fail;
}
