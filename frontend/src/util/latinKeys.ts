/*
 * Keyboard shortcuts that work in any keyboard layout.
 *
 * Every shortcut here is written against the Latin letter (`p` parks a capture, `j`/`k` move…).
 * With the Arabic layout on, the same physical key reports `ح` as `event.key`, so the shortcut
 * silently did nothing. Rather than teach forty handlers about layouts, one listener runs before
 * all of them (window, capture phase, installed first) and, when a key produced a non-Latin
 * character, rewrites the event's `key` to what the same physical key (`event.code`) gives on a
 * US layout — `ح` → `p`, `ت` + Shift → `F`, `١` → `1`. Every handler then sees the Latin key.
 *
 * Typing is untouched: the character inserted into a field does not come from `event.key`, and
 * inside a text field only Ctrl/Alt/Meta combinations are rewritten (Ctrl+س is Ctrl+S), so a field
 * that reacts to the plain key it is given still sees the Arabic letter.
 */

const US: Record<string, [string, string]> = {
  Backquote: ['`', '~'],
  Minus: ['-', '_'],
  Equal: ['=', '+'],
  BracketLeft: ['[', '{'],
  BracketRight: [']', '}'],
  Backslash: ['\\', '|'],
  Semicolon: [';', ':'],
  Quote: ["'", '"'],
  Comma: [',', '<'],
  Period: ['.', '>'],
  Slash: ['/', '?'],
};
const SHIFTED_DIGITS = ')!@#$%^&*(';

/** The key a US layout gives for this physical key, or null when there is no such mapping. */
export function latinKey(code: string, shift: boolean): string | null {
  const letter = /^Key([A-Z])$/.exec(code);
  if (letter) return shift ? letter[1] : letter[1].toLowerCase();
  const digit = /^Digit([0-9])$/.exec(code);
  if (digit) return shift ? SHIFTED_DIGITS[Number(digit[1])] : digit[1];
  const p = US[code];
  return p ? (shift ? p[1] : p[0]) : null;
}

/** A single character outside ASCII: what another layout (Arabic…) puts in `key`. */
const nonLatin = (key: string) => key.length === 1 && key.charCodeAt(0) > 127;

function editable(t: EventTarget | null): boolean {
  const el = t as HTMLElement | null;
  if (!el || !el.tagName) return false;
  const tag = el.tagName;
  return tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || el.isContentEditable;
}

let installed = false;

export function installLatinKeys(): void {
  if (installed || typeof window === 'undefined') return;
  installed = true;
  const remap = (e: KeyboardEvent) => {
    if (!nonLatin(e.key)) return;
    const combo = e.ctrlKey || e.altKey || e.metaKey;
    if (!combo && editable(e.target)) return;
    const k = latinKey(e.code, e.shiftKey);
    if (!k) return;
    try {
      // `key` is a getter on the prototype; an own property on this event shadows it for
      // every listener after this one, React's included.
      Object.defineProperty(e, 'key', { value: k, configurable: true });
    } catch {
      /* an event we may not change: leave it as it is */
    }
  };
  window.addEventListener('keydown', remap, true);
  window.addEventListener('keyup', remap, true);
  window.addEventListener('keypress', remap, true);
}
