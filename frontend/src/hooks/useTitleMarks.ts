import { useSyncExternalStore } from 'react';
import { getTitleMarks, subscribeTitleMarks } from '../util/documentTitle';

/** What the tab title's red marks currently say (set by TitleMarks): journal behind, time untracked. */
export function useTitleMarks(): { journal: boolean; timer: boolean } {
  return useSyncExternalStore(subscribeTitleMarks, getTitleMarks, getTitleMarks);
}
