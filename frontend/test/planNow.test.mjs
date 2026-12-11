import { hourAccountedFor } from '../src/util/planNow';
import { marksPrefix } from '../src/util/documentTitle';

/** A plan for the hour OR a journal entry over the past one keeps every nudge quiet; the title's marks. */
export default function run() {
  let fail = 0;
  const check = (name, got, want) => {
    const ok = JSON.stringify(got) === JSON.stringify(want);
    if (!ok) fail++;
    console.log(ok ? '  ok  ' : '  FAIL', name, ok ? '' : `\n        got:  ${JSON.stringify(got)}\n        want: ${JSON.stringify(want)}`);
  };
  const now = new Date(2026, 11, 5, 16, 20, 0);
  const span = (a, b) => [{ start: `2026-12-05T${a}:00`, end: b ? `2026-12-05T${b}:00` : null }];
  check('nothing', hourAccountedFor([], [], now), false);
  check('plan only, covering now', hourAccountedFor(span('16:00', '17:00'), [], now), true);
  check('journal only, over the past hour', hourAccountedFor([], span('15:00', '16:00'), now), true);
  check('both', hourAccountedFor(span('16:00', '17:00'), span('15:00', '16:00'), now), true);
  check('plan ended within the hour', hourAccountedFor(span('15:00', '16:00'), [], now), true);
  check('plan starts later', hourAccountedFor(span('16:30', '17:00'), [], now), false);
  check('both too old', hourAccountedFor(span('14:00', '15:00'), span('14:00', '15:00'), now), false);
  check('plan with no end counts an hour', hourAccountedFor(span('15:00'), [], now), true);
  check('journal with no end is a moment', hourAccountedFor([], span('12:00'), now), false);
  check('marks: none', marksPrefix({ journal: false, timer: false }), '');
  check('marks: both', marksPrefix({ journal: true, timer: true }), '🔴⭕ ');
  check('marks: timer only', marksPrefix({ journal: false, timer: true }), '⭕ ');
  return fail;
}
