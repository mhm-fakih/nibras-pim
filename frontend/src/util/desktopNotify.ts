import { getSetting } from '../api/client';

/** Server setting: seconds a desktop notification stays before closing itself; 0 = until clicked.
 * journal-nudge.sh reads it too. */
export const NOTIFY_TIMEOUT_SETTING = 'notify.timeout-seconds';
export const DEFAULT_NOTIFY_TIMEOUT_SECONDS = 20;
export const MAX_NOTIFY_TIMEOUT_SECONDS = 3600;

/** A stored or typed value as whole seconds in range; blank or unusable gives the default. */
export function notifyTimeoutSeconds(raw: string | null | undefined): number {
  const n = Number(raw);
  if (raw == null || raw.trim() === '' || !Number.isFinite(n) || n < 0) return DEFAULT_NOTIFY_TIMEOUT_SECONDS;
  return Math.min(MAX_NOTIFY_TIMEOUT_SECONDS, Math.round(n));
}

/** Desktop notification, if the browser has permission; clicking it focuses this tab. It closes
 * itself after the configured time. */
export function notifyDesktop(title: string, body: string, tag: string) {
  try {
    if (typeof Notification === 'undefined' || Notification.permission !== 'granted') return;
    const n = new Notification(title, { body, tag });
    n.onclick = () => {
      window.focus();
      n.close();
    };
    const def = String(DEFAULT_NOTIFY_TIMEOUT_SECONDS);
    void getSetting(NOTIFY_TIMEOUT_SETTING, def)
      .catch(() => def)
      .then((raw) => {
        const secs = notifyTimeoutSeconds(raw);
        if (secs > 0) window.setTimeout(() => n.close(), secs * 1000);
      });
  } catch {
    /* notifications are a courtesy; never let one break a save */
  }
}
