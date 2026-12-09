import { useQuery } from '@tanstack/react-query';
import { getSetting } from '../api/client';

/** Setting: clicks in the navigation pane open in a new browser tab ("true", the default). */
export const NAV_NEW_TAB_SETTING = 'nav.new-tab';

/** Whether a plain click on a navigation-pane link opens a new tab (on unless set to "false"). */
export function useNavNewTab(): boolean {
  const { data } = useQuery({
    queryKey: ['setting', NAV_NEW_TAB_SETTING],
    queryFn: () => getSetting(NAV_NEW_TAB_SETTING, 'true').catch(() => 'true'),
    staleTime: 60_000,
  });
  return (data ?? 'true').trim().toLowerCase() !== 'false';
}

/** Setting: the browser tab shows only the page's name ("Resources"), not "App · Resources". */
export const HIDE_APP_NAME_IN_TAB_SETTING = 'tab.hide-app-name';

/** Whether the app name is left out of the tab title (off unless set to "true"). */
export function useHideAppNameInTab(): boolean {
  const { data } = useQuery({
    queryKey: ['setting', HIDE_APP_NAME_IN_TAB_SETTING],
    queryFn: () => getSetting(HIDE_APP_NAME_IN_TAB_SETTING, 'false').catch(() => 'false'),
    staleTime: 60_000,
  });
  return (data ?? 'false').trim().toLowerCase() === 'true';
}
