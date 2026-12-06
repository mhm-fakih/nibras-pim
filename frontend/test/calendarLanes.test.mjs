import { laneLayout, visibleHours } from '../src/util/calendarLanes';

/** Calendar: overlapping events side by side; the grid widened to fit them. */
export default function run() {
  let fail = 0;
  const check = (name, got, want) => {
    const ok = JSON.stringify(got) === JSON.stringify(want);
    if (!ok) fail++;
    console.log(ok ? '  ok  ' : '  FAIL', name, ok ? '' : `\n        got:  ${JSON.stringify(got)}\n        want: ${JSON.stringify(want)}`);
  };
  const lay = (items) => Object.fromEntries([...laneLayout(items)].map(([k, v]) => [k, [v.lane, v.lanes]]));
  check('alone', lay([{ key: 'a', start: 600, end: 660 }]), { a: [0, 1] });
  check('journal 21:00–22:00 and 21:30–22:00 side by side',
    lay([{ key: 'j', start: 1260, end: 1320 }, { key: 'h', start: 1290, end: 1320 }]), { j: [0, 2], h: [1, 2] });
  check('back to back share nothing', lay([{ key: 'a', start: 600, end: 660 }, { key: 'b', start: 660, end: 720 }]), { a: [0, 1], b: [0, 1] });
  check('three at noon', lay([{ key: 'a', start: 720, end: 750 }, { key: 'b', start: 720, end: 750 }, { key: 'c', start: 720, end: 750 }]),
    { a: [0, 3], b: [1, 3], c: [2, 3] });
  check('a chain reuses a freed lane', lay([
    { key: 'a', start: 600, end: 720 }, { key: 'b', start: 630, end: 660 }, { key: 'c', start: 670, end: 700 },
  ]), { a: [0, 2], b: [1, 2], c: [1, 2] });
  check('hours: none outside', visibleHours(7, 21, [{ startMin: 600, endMin: 660 }]), { start: 7, end: 21 });
  check('hours: widened to 22 and 6', visibleHours(7, 21, [{ startMin: 1260, endMin: 1320 }, { startMin: 390, endMin: 420 }]), { start: 6, end: 22 });
  return fail;
}
