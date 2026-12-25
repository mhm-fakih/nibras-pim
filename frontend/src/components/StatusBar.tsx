import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link as RouterLink } from 'react-router-dom';
import { Box, CircularProgress, Link as MuiLink, Tooltip, Typography } from '@mui/material';
import { checkUpdates, getInfo, listEntities, UpdateInfo } from '../api/client';
import { useFeature } from '../hooks/useFeature';
import { useTitleMarks } from '../hooks/useTitleMarks';
import { JOURNAL_MARK, TIMER_MARK } from '../util/documentTitle';

/** Thin small-font status bar (server IP, DB, version, update check, help). */
export function StatusBar() {
  const marks = useTitleMarks();
  const { data } = useQuery({ queryKey: ['info'], queryFn: getInfo, staleTime: 600_000 });
  // Only the CODENAME is toggleable (Settings → Features), not the version: the number is what you
  // quote when something is wrong, so it stays. The same switch governs the sidebar header, so the
  // two places that carry it agree.
  const showCodename = useFeature('codename');
  // Overdue tasks: the backend's one definition (TaskOverdue — past due, active status, bookmarked),
  // the same count as the Overdue list with "Active only"; size 1 because only the total is needed.
  const overdue = useQuery({
    queryKey: ['statusbar', 'tasks-overdue'],
    queryFn: () => listEntities('tasks', { overdue: true, size: 1 }),
    refetchInterval: 120_000,
  });
  const overdueN = overdue.data?.totalElements;
  const [update, setUpdate] = useState<UpdateInfo | null>(null);
  const [checking, setChecking] = useState(false);

  const runCheck = async () => {
    if (checking) return;
    setChecking(true);
    try {
      setUpdate(await checkUpdates());
    } catch {
      setUpdate(null);
    } finally {
      setChecking(false);
    }
  };

  const cell = (label: string, value?: string | number) =>
    value == null ? null : (
      <Box component="span" sx={{ mr: 2, whiteSpace: 'nowrap' }}>
        <Box component="span" sx={{ color: 'text.disabled' }}>
          {label}:
        </Box>{' '}
        <Box component="span" sx={{ fontFamily: 'monospace' }}>
          {value}
        </Box>
      </Box>
    );

  const updateLabel = () => {
    if (checking) return 'checking…';
    if (!update) return 'check for updates';
    if (!update.configured) return 'updates: not configured';
    if (update.error) return 'update check failed';
    if (update.updateAvailable) return `update available: v${update.latest}`;
    return 'up to date';
  };

  const updateTitle = !update
    ? 'Check GitHub for a newer release'
    : update.error ?? (update.updateAvailable ? 'A newer release is on GitHub' : 'You are on the latest version');

  return (
    <Box
      sx={{
        height: 22,
        flexShrink: 0,
        borderTop: 1,
        borderColor: 'divider',
        bgcolor: '#f3f2f1',
        display: 'flex',
        alignItems: 'center',
        px: 1.5,
        overflow: 'hidden',
      }}
    >
      <Typography variant="caption" sx={{ fontSize: 11, color: 'text.secondary' }} noWrap>
        {cell('Server', data ? `${data.serverIp}:${data.port}` : '…')}
        {cell('DB', data?.dbName)}
        {cell('App', data?.app)}
        {cell(
          'Version',
          data ? `v${data.version}${showCodename && data.codename ? ` "${data.codename}"` : ''}` : '…',
        )}
      </Typography>

      <Box sx={{ flex: 1 }} />

      {overdueN != null && (
        <Tooltip title="Active overdue tasks (bookmarked, past due, not finished)">
          <MuiLink
            component={RouterLink}
            to="/tasks?overdue=true"
            underline="hover"
            sx={{ fontSize: 11, mr: 2, whiteSpace: 'nowrap', fontWeight: overdueN > 0 ? 600 : 400,
                  color: overdueN > 0 ? 'error.main' : 'text.secondary' }}
          >
            Overdue tasks: {overdueN}
          </MuiLink>
        </Tooltip>
      )}

      {(marks.journal || marks.timer) && (
        <Typography variant="caption" sx={{ fontSize: 11, color: 'error.main', fontWeight: 600, mr: 2 }} noWrap>
          {marks.journal && (
            <MuiLink component={RouterLink} to="/calendar" color="inherit" underline="hover" sx={{ mr: 2 }}>
              {JOURNAL_MARK} Nothing journaled or planned in the past hour
            </MuiLink>
          )}
          {marks.timer && (
            <MuiLink component={RouterLink} to="/calendar" color="inherit" underline="hover">
              {TIMER_MARK} No timer running and nothing planned for this hour
            </MuiLink>
          )}
        </Typography>
      )}

      <Typography variant="caption" sx={{ fontSize: 11 }} noWrap>
        <Tooltip title={updateTitle}>
          <MuiLink
            component="button"
            type="button"
            onClick={runCheck}
            underline="hover"
            sx={{
              fontSize: 11,
              color: update?.updateAvailable ? 'warning.main' : 'text.secondary',
              fontWeight: update?.updateAvailable ? 700 : 400,
              display: 'inline-flex',
              alignItems: 'center',
              gap: 0.5,
              mr: 2,
            }}
          >
            {checking && <CircularProgress size={10} />}
            {updateLabel()}
          </MuiLink>
        </Tooltip>
        <MuiLink component={RouterLink} to="/help" underline="hover" sx={{ fontSize: 11, color: 'text.secondary' }}>
          Help
        </MuiLink>
      </Typography>
    </Box>
  );
}
