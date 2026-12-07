import { useEffect } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getCalendarEvents } from '../api/client';
import { useRunningTimer } from '../hooks/useRunningTimer';
import { setTitleMark } from '../util/documentTitle';
import { journalCoversPastHour, localDate } from '../util/journalHour';
import { planCoversNow, planCoversPastHour } from '../util/planNow';

const POLL_MS = 60 * 1000;

/**
 * The red marks before the tab title, so a glance at the tab bar says what is behind:
 *  - 🔴 neither a journal entry nor a plan covers the past hour (looks back six hours, so a long
 *    entry ending within the hour counts; a planned hour is taken as done, no journal needed);
 *  - ⭕ no timer is running and no plan covers the current hour.
 * Checked every minute and when the tab gets focus. Renders nothing.
 */
export function TitleMarks() {
  const journals = useQuery({
    queryKey: ['journal-hour-mark'],
    queryFn: () => {
      const now = new Date();
      return getCalendarEvents(localDate(new Date(now.getTime() - 6 * 3600_000)), localDate(now), 'journals');
    },
    refetchInterval: POLL_MS,
    refetchOnWindowFocus: true,
  });
  const running = useRunningTimer();
  const plans = useQuery({
    queryKey: ['plans-hour-mark'],
    queryFn: () => {
      const now = new Date();   // from an hour ago, so just after midnight yesterday's last plan counts
      return getCalendarEvents(localDate(new Date(now.getTime() - 3600_000)), localDate(now), 'planners');
    },
    refetchInterval: POLL_MS,
    refetchOnWindowFocus: true,
  });

  const journalBehind =
    journals.data && plans.data
      ? !journalCoversPastHour(journals.data, new Date()) && !planCoversPastHour(plans.data, new Date())
      : false;
  const untracked = plans.data ? !running && !planCoversNow(plans.data, new Date()) : false;
  useEffect(() => {
    setTitleMark('journal', journalBehind);
  }, [journalBehind, journals.dataUpdatedAt, plans.dataUpdatedAt]);
  useEffect(() => {
    setTitleMark('timer', untracked);
  }, [untracked, plans.dataUpdatedAt]);
  useEffect(
    () => () => {
      setTitleMark('journal', false);
      setTitleMark('timer', false);
    },
    [],
  );
  return null;
}
