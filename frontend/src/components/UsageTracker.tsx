import { useEffect } from 'react';
import { useLocation } from 'react-router-dom';
import { BASE, getToken, http } from '../api/client';

/**
 * Counts how the web app is used: one count per page opened and per control clicked, as running
 * totals on the server (the Usage page). Counts are kept here and sent every 30 seconds, and when
 * the tab is hidden or closed. Only the control's own label is kept — never record contents: rows,
 * options and record links are counted under a generic name.
 */

type Key = string; // page \u0001 feature
const pending = new Map<Key, number>();
const SEP = '\u0001';

function bump(page: string, feature: string) {
  const k = page + SEP + feature;
  pending.set(k, (pending.get(k) ?? 0) + 1);
}

/** Controls already reported as seen in this tab, so each is sent once, not on every scan. */
const seenSent = new Set<Key>();

/** Record that a control is on the page (a count of 0), so the Usage page can list what's unused. */
function seen(page: string, feature: string) {
  const k = page + SEP + feature;
  if (seenSent.has(k)) return;
  seenSent.add(k);
  if (!pending.has(k)) pending.set(k, 0);
}

/**
 * The named controls showing on the page now. Generic kinds — rows, options, record links, chips,
 * bare tick boxes and unnamed elements — are left out: they say nothing about a feature to try.
 */
function scanVisible(page: string) {
  for (const el of document.querySelectorAll(CLICKABLE)) {
    if (el.getClientRects().length === 0 || el.closest('[aria-hidden="true"]')) continue;
    const f = featureOf(el);
    if (!f || f.startsWith('(')) continue;
    seen(page, f);
  }
}

function drain(): { page: string; feature: string; clicks: number }[] {
  const out = [...pending.entries()].map(([k, n]) => {
    const [page, feature] = k.split(SEP);
    return { page, feature, clicks: n };
  });
  pending.clear();
  return out;
}

function flush(leaving = false) {
  if (pending.size === 0 || !getToken()) return;
  const batch = drain();
  if (leaving) {
    // The page may be going away: keepalive lets the request outlive it.
    void fetch(`${BASE}api/ui-usage`, {
      method: 'POST',
      keepalive: true,
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${getToken()}` },
      body: JSON.stringify(batch),
    }).catch(() => undefined);
  } else {
    http.post('/ui-usage', batch).catch(() => undefined);
  }
}

/** "/tasks" → tasks, "/read/resources/13773" → read/resources, "/" → home. Ids are dropped. */
export function pageKey(pathname: string): string {
  const base = new URL(document.baseURI).pathname;
  const path = pathname.startsWith(base) ? pathname.slice(base.length) : pathname.replace(/^\//, '');
  const parts = path
    .split('/')
    .filter(Boolean)
    .filter((p) => !/\d/.test(p))
    .slice(0, 2);
  return parts.length ? parts.join('/') : 'home';
}

const CLICKABLE = [
  'button',
  'a[href]',
  '[role="button"]',
  '[role="menuitem"]',
  '[role="tab"]',
  '[role="option"]',
  '[role="checkbox"]',
  '[role="switch"]',
  'input[type="checkbox"]',
  'input[type="radio"]',
  '.MuiChip-clickable',
  '.MuiListItemButton-root',
  '.MuiSelect-select',
].join(',');

const clean = (s: string | null | undefined) =>
  (s ?? '')
    .replace(/\s+/g, ' ')
    .replace(/\d+/g, '#')
    .trim();

/** A short, record-free name for the control that was clicked. */
export function featureOf(el: Element): string {
  const role = el.getAttribute('role');
  // Rows and options carry record titles and lookup values: counted by kind only.
  if (el.classList.contains('MuiListItemButton-root')) return '(list row)';
  if (role === 'option') return '(menu option)';
  if (el.classList.contains('MuiSelect-select')) {
    const label = el.closest('.MuiFormControl-root')?.querySelector('label')?.textContent;
    return `${clean(label) || 'select'} (menu)`;
  }
  const named = clean(el.getAttribute('aria-label')) || clean(el.getAttribute('title'));
  if (named && named.length <= 60) return named;
  if (el.matches('input[type="checkbox"], input[type="radio"], [role="checkbox"], [role="switch"]')) {
    const label = el.closest('label')?.textContent;
    return clean(label) && clean(label).length <= 40 ? `${clean(label)} (tick)` : '(tick box)';
  }
  if (el.tagName === 'A') {
    const href = el.getAttribute('href') ?? '';
    if (/\d/.test(href) || /[?&]select=/.test(href)) return '(link to a record)';
  }
  if (el.classList.contains('MuiChip-root')) return '(chip)';
  const text = clean(el.textContent);
  if (text && text.length <= 32) return text;
  // An icon-only button: MUI icons name themselves (data-testid="EditIcon").
  const icon = el.querySelector('svg[data-testid]')?.getAttribute('data-testid');
  if (icon) return icon.replace(/Icon$/, '').replace(/([a-z])([A-Z])/g, '$1 $2') + ' (icon)';
  return `(${el.tagName.toLowerCase()})`;
}

export function UsageTracker() {
  const location = useLocation();

  useEffect(() => {
    const page = pageKey(location.pathname);
    bump(page, '(page opened)');
    // Once the page has drawn, and again after its data has had time to arrive.
    const t1 = window.setTimeout(() => scanVisible(page), 2_500);
    const t2 = window.setTimeout(() => scanVisible(page), 10_000);
    return () => {
      window.clearTimeout(t1);
      window.clearTimeout(t2);
    };
  }, [location.pathname]);

  useEffect(() => {
    const onClick = (e: MouseEvent) => {
      const target = e.target instanceof Element ? e.target.closest(CLICKABLE) : null;
      if (!target) return;
      bump(pageKey(window.location.pathname), featureOf(target));
    };
    const onHide = () => {
      if (document.visibilityState === 'hidden') flush(true);
    };
    const onLeave = () => flush(true);
    document.addEventListener('click', onClick, true);
    document.addEventListener('visibilitychange', onHide);
    window.addEventListener('pagehide', onLeave);
    const timer = window.setInterval(() => flush(), 30_000);
    return () => {
      document.removeEventListener('click', onClick, true);
      document.removeEventListener('visibilitychange', onHide);
      window.removeEventListener('pagehide', onLeave);
      window.clearInterval(timer);
      flush(true);
    };
  }, []);

  return null;
}
