import { latinKey } from '../src/util/latinKeys';

/** Shortcuts in any layout: the US key for a physical key code. */
export default function run() {
  let pass = 0;
  let fail = 0;
  const check = (name, got, want) => {
    const ok = JSON.stringify(got) === JSON.stringify(want);
    if (ok) {
      pass++;
      console.log('  ok  ', name);
    } else {
      fail++;
      console.log('  FAIL', name, 'got', JSON.stringify(got), 'want', JSON.stringify(want));
    }
  };
  check('Arabic ح is the P key → p', latinKey('KeyP', false), 'p');
  check('with Shift → P', latinKey('KeyP', true), 'P');
  check('digits', [latinKey('Digit1', false), latinKey('Digit6', false)], ['1', '6']);
  check('shifted digit', latinKey('Digit1', true), '!');
  check('slash and question mark', [latinKey('Slash', false), latinKey('Slash', true)], ['/', '?']);
  check('no mapping for Enter', latinKey('Enter', false), null);
  console.log(`  ${pass} passed, ${fail} failed`);
  return fail;
}
