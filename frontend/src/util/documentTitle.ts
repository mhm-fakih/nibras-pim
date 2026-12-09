/**
 * The browser tab title.
 *
 * - Inside the main app: the app name (Settings) followed by the page's name — "Nibras.pkm ·
 *   Resources", "Nibras.pkm · Kanban" — never what is selected or open on the page (a record's
 *   title, a surah, a video): those details belong to the pages that stand on their own.
 * - A stand-alone page (a record's reading page, a dashboard view, the checklist week view, a
 *   report print, slides) names the tab itself with useDocumentTitle.
 *
 * Kept outside React because a child's effect runs before its parent's, so a parent effect writing
 * document.title directly would overwrite the page's own title on first render.
 */
const pageTitles: { title: string }[] = [];
let routeTitle: string | undefined;
let appName: string | undefined;
// Settings → "Hide the app name in the tab title": the tab shows just "Resources", "Calendar"…
// (the app name still shows on a page with no name of its own).
let hideAppName = false;
let marks = { journal: false, timer: false };
const markListeners = new Set<() => void>();

/** The current marks (stable object until one changes) and a subscription — for useTitleMarks. */
export function getTitleMarks(): { journal: boolean; timer: boolean } {
  return marks;
}
export function subscribeTitleMarks(fn: () => void): () => void {
  markListeners.add(fn);
  return () => markListeners.delete(fn);
}

/** Put before every title while no journal entry covers the past hour (TitleMarks). */
export const JOURNAL_MARK = '🔴';
/** Put before every title while no timer runs and no plan covers the current hour (TitleMarks). */
export const TIMER_MARK = '⭕';

/** The marks in front of a title, with a space after them when there are any. */
export function marksPrefix(m: { journal: boolean; timer: boolean }): string {
  const s = (m.journal ? JOURNAL_MARK : '') + (m.timer ? TIMER_MARK : '');
  return s ? `${s} ` : '';
}

/** "App · Page", or whichever of the two is known. */
export function composeTitle(app: string | undefined, route: string | undefined): string | undefined {
  if (app && route) return `${app} · ${route}`;
  return app || route || undefined;
}

function apply() {
  const title =
    pageTitles[pageTitles.length - 1]?.title ??
    composeTitle(hideAppName && routeTitle ? undefined : appName, routeTitle);
  if (title) document.title = marksPrefix(marks) + title;
}

export function setTitleMark(which: 'journal' | 'timer', on: boolean) {
  if (marks[which] === on) return;
  marks = { ...marks, [which]: on };
  apply();
  markListeners.forEach((fn) => fn());
}

/** The current route's page name (Resources, Kanban); undefined for none. */
export function setRouteTitle(title: string | undefined) {
  routeTitle = title;
  apply();
}

export function setAppTitle(name: string, hide = false) {
  appName = name;
  hideAppName = hide;
  apply();
}

/** A stand-alone page's own title; the returned function takes it away again. The latest one shows. */
export function pushPageTitle(title: string): () => void {
  const entry = { title };
  pageTitles.push(entry);
  apply();
  return () => {
    pageTitles.splice(pageTitles.indexOf(entry), 1);
    apply();
  };
}
