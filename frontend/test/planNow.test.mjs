import { planCoversNow } from '../src/util/planNow';
import { marksPrefix } from '../src/util/documentTitle';

/** The no-timer nudge stays quiet while a plan covers the current hour; the title's marks. */
export default function run() {
  let fail = 0;
  const check = (name, got, want) => {
    const ok = JSON.stringify(got) === JSON.stringify(want);
    if (!ok) fail++;
    console.log(ok ? '  ok  ' : '  FAIL', name, ok ? '' : `\n        got:  ${JSON.stringify(got)}\n        want: ${JSON.stringify(want)}`);
  };
  const now = new Date(2026, 11, 5, 16, 20, 0);
  check('no plans', planCoversNow([], now), false);
  check('plan 16:00–17:00', planCoversNow([{ start: '2026-12-05T16:00:00', end: '2026-12-05T17:00:00' }], now), true);
  check('plan ended at 16:00', planCoversNow([{ start: '2026-12-05T15:00:00', end: '2026-12-05T16:00:00' }], now), false);
  check('plan starts at 16:30', planCoversNow([{ start: '2026-12-05T16:30:00', end: '2026-12-05T17:00:00' }], now), false);
  check('no end, started 15:40 (counts an hour)', planCoversNow([{ start: '2026-12-05T15:40:00' }], now), true);
  check('no end, started 15:00', planCoversNow([{ start: '2026-12-05T15:00:00' }], now), false);
  check('marks: none', marksPrefix({ journal: false, timer: false }), '');
  check('marks: both', marksPrefix({ journal: true, timer: true }), '🔴⭕ ');
  check('marks: timer only', marksPrefix({ journal: false, timer: true }), '⭕ ');
  return fail;
}
