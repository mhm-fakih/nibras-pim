import { format as formatDate } from 'date-fns';
import { DEFAULT_STAMP_FORMAT } from '../components/DetailPane';
import { useAuth } from '../hooks/useAuth';
import {
  DEFAULT_NOTIFY_TIMEOUT_SECONDS,
  MAX_NOTIFY_TIMEOUT_SECONDS,
  NOTIFY_TIMEOUT_SETTING,
  notifyTimeoutSeconds,
} from '../util/desktopNotify';
import { HIDE_APP_NAME_IN_TAB_SETTING, NAV_NEW_TAB_SETTING, useHideAppNameInTab, useNavNewTab } from '../hooks/useNavNewTab';
import { HOUR12_SETTING, useHour12 } from '../hooks/useHour12';
import {
  DEFAULT_HIGHLIGHT_COLOR,
  HIGHLIGHT_COLOR_SETTING,
  useHighlightColor,
  useHighlightStyle,
} from '../hooks/useHighlightStyle';
import { OPEN_SETUP_EVENT } from '../components/SetupWizard';
import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  Box,
  Button,
  Checkbox,
  FormControlLabel,
  Paper,
  MenuItem,
  Stack,
  Switch,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  TextField,
  Typography,
  Tab,
  Tabs,
} from '@mui/material';
import {
  AppModule,
  FILE_SOURCES,
  FileSearchConfig,
  RepoSettings,
  errorDetail,
  getLocalNotesConfig,
  getNotesFeed,
  updateNotesFeed,
  scanNotesFeed,
  getFileSearchConfig,
  getFileSearchStatus,
  getUnreadableFiles,
  getLookups,
  reindexFiles,
  saveFileSearchConfig,
  getRepoSettings,
  getSetting,
  getSettingsMulti,
  setSetting,
  updateLocalNotesConfig,
  updateModule,
  updateRepoSettings,
  getSessionSettings,
  setSessionExpiryHours,
  getBrowserJournal,
  updateBrowserJournal,
  runBrowserJournal,
} from '../api/client';
import { SideNav } from '../components/SideNav';
import { DEFAULT_MAX_SLOT_MINUTES } from '../hooks/useRunningTimer';
import { DEFAULT_TODAY_COUNT, TODAY_COUNT_KEY } from './TodayPage';
import { useModules } from '../hooks/useModules';
import {
  FEATURE_SETTING_KEYS,
  PAGE_SETTING_KEYS,
  TOGGLEABLE_FEATURES,
  TOGGLEABLE_PAGES,
  featureSettingKey,
  pageSettingKey,
} from '../config/pages';
import { useNotificationPrefs } from '../hooks/useNotificationPrefs';

type SettingsTab = 'general' | 'pages' | 'modules' | 'files' | 'records';

const SETTINGS_TABS: { key: SettingsTab; label: string }[] = [
  { key: 'general', label: 'General' },
  { key: 'pages', label: 'Pages & features' },
  { key: 'modules', label: 'Modules' },
  { key: 'files', label: 'Files & storage' },
  { key: 'records', label: 'Records' },
];

export function SettingsPage() {
  const { modules } = useModules();
  const [params, setParams] = useSearchParams();
  const asked = params.get('tab');
  const tab: SettingsTab = SETTINGS_TABS.some((t) => t.key === asked) ? (asked as SettingsTab) : 'general';
  return (
    <Box sx={{ display: 'flex', height: '100vh', overflow: 'hidden' }}>
      <SideNav />
      <Box sx={{ flex: 1, overflow: 'auto', p: 4, maxWidth: 900 }}>
        <Typography variant="h4" sx={{ fontWeight: 700, mb: 1 }}>
          Settings
        </Typography>

        {/* Tabs: the page had grown into one long list. The open tab is in the URL (?tab=), so a
            reload or a bookmarked link comes back to it. */}
        <Tabs
          value={tab}
          onChange={(_, v: SettingsTab) => setParams(v === 'general' ? {} : { tab: v }, { replace: true })}
          variant="scrollable"
          allowScrollButtonsMobile
          sx={{ borderBottom: 1, borderColor: 'divider', mb: 1 }}
        >
          {SETTINGS_TABS.map((t) => (
            <Tab key={t.key} value={t.key} label={t.label} />
          ))}
        </Tabs>

        {tab === 'general' && (
          <>
            <AppSettingsSection />
            <SessionSection />
            <NavigationSection />
            <CalendarClockSection />
            <HighlightColorSection />
            <NotificationsSection />
            <IndicatorAutoCollectSection />
            <DescriptionAppendSection />
          </>
        )}

        {tab === 'pages' && (
          <>
            <PagesSection />
            <FeaturesSection />
          </>
        )}

        {tab === 'modules' && (
          <Box sx={{ mt: 4 }}>
          <Typography variant="subtitle1" sx={{ mb: 3 }}>
            Modules
          </Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
            Enable or disable a module in the navigation and give it a short code (e.g. T) used
            for command-style search/update.
          </Typography>
          {/* Scrolls in its own box when the window is narrow, not the whole page sideways. */}
          <Paper variant="outlined" sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Module</TableCell>
                  <TableCell sx={{ minWidth: 120 }}>Label</TableCell>
                  <TableCell width={60}>Code</TableCell>
                  <TableCell width={60}>Color</TableCell>
                  <TableCell width={70}>Order</TableCell>
                  <TableCell width={70}>Sync order</TableCell>
                  <TableCell width={70}>Enabled</TableCell>
                  <TableCell width={70}>Bucket /100</TableCell>
                  <TableCell width={70}>Bucket by type</TableCell>
                  <TableCell width={70} />
                </TableRow>
              </TableHead>
              <TableBody>
                {modules.map((m) => (
                  <ModuleRow key={m.moduleKey} module={m} />
                ))}
              </TableBody>
            </Table>
          </Paper>

          {/* The parameter editors used to live here; they moved to their own page so the
              PARAMETERS_DATA_ENTRY role can reach them without tools.settings. */}
          <Alert severity="info" variant="outlined" sx={{ mt: 5, py: 0.5 }}>
            Status / type / context values, their colours and defaults now live on the{' '}
            <Link to="/parameters">Parameters</Link> page.
          </Alert>
          </Box>
        )}

        {tab === 'files' && (
          <>
            <RepositoriesSection />
            <LocalNotesSection />
            <NotesFeedSection />
            <BrowserJournalSection />
            <FileSearchSection />
            <ExportSection />
          </>
        )}

        {tab === 'records' && (
          <>
            <BookmarkSection />
            <TaskCompletionSection />
          </>
        )}
      </Box>
    </Box>
  );
}

/** App-level settings (name shown in the sidebar + browser tab). */
function AppSettingsSection() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['setting', 'app.name'], queryFn: () => getSetting('app.name', 'Nibras') });
  const [name, setName] = useState('');
  useEffect(() => {
    if (data != null) setName(data);
  }, [data]);
  const save = useMutation({
    mutationFn: () => setSetting('app.name', name.trim() || 'Nibras'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'app.name'] }),
  });

  return (
    <Box sx={{ mb: 4 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Application
      </Typography>
      <Stack direction="row" spacing={2} alignItems="center">
        <TextField
          size="small"
          label="App name"
          value={name}
          onChange={(e) => setName(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && !save.isPending && save.mutate()}
          sx={{ width: 260 }}
        />
        <Button variant="contained" size="small" disabled={save.isPending} onClick={() => save.mutate()}>
          Save
        </Button>
        <Button size="small" onClick={() => window.dispatchEvent(new Event(OPEN_SETUP_EVENT))}>
          Run the setup wizard again
        </Button>
      </Stack>
    </Box>
  );
}

/**
 * How long a sign-in lasts. An open page renews its token every half hour, so this only bites a
 * device that was closed or asleep for longer than it.
 */
function SessionSection() {
  const qc = useQueryClient();
  const { isAdmin } = useAuth();
  const { data } = useQuery({ queryKey: ['auth-session'], queryFn: getSessionSettings });
  const [value, setValue] = useState('');
  useEffect(() => {
    if (data) setValue(String(data.expiryHours));
  }, [data]);
  const save = useMutation({
    mutationFn: (v: string) => setSessionExpiryHours(Number(v)),
    onSuccess: (d) => qc.setQueryData(['auth-session'], d),
  });
  const commit = () => {
    if (data && value !== String(data.expiryHours) && Number(value) >= 1) save.mutate(value);
  };

  return (
    <Box sx={{ mb: 4 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Session
      </Typography>
      <TextField
        size="small"
        type="number"
        label="Stay signed in for (hours)"
        value={value}
        onChange={(e) => setValue(e.target.value)}
        onBlur={commit}
        onKeyDown={(e) => e.key === 'Enter' && commit()}
        disabled={!isAdmin}
        inputProps={{ min: 1, max: data?.maxHours }}
        sx={{ width: 260 }}
        error={save.isError}
        helperText={
          save.isError
            ? `1 to ${data?.maxHours ?? 8760} hours.`
            : `An open page (e.g. the checklist on a TV) renews itself and never expires; this is how long a closed one stays signed in. Applies from the next sign-in.${isAdmin ? '' : ' Admins only.'}`
        }
      />
    </Box>
  );
}

/**
 * Prefix/suffix wrapped around whatever is typed into the always-visible "append to description"
 * field in a record's detail pane (DetailPane.tsx). Stored as the literal two characters "\n" (not
 * an actual newline) so it stays editable in a plain text field; DetailPane interprets it.
 */
const STAMP_PRESETS = [
  DEFAULT_STAMP_FORMAT,
  '[dd/MM/yyyy HH:mm]',
  '[MM/dd/yyyy hh:mm a]',
  '[EEE d MMM yyyy, HH:mm]',
  'yyyy-MM-dd HH:mm',
  '[yyyy-MM-dd]',
];

function DescriptionAppendSection() {
  const qc = useQueryClient();
  const { data } = useQuery({
    queryKey: ['setting', 'description.append'],
    queryFn: async () => ({
      prefix: await getSetting('description.append.prefix', '\\n\\n'),
      suffix: await getSetting('description.append.suffix', ''),
      stamp: await getSetting('description.append.stamp', DEFAULT_STAMP_FORMAT),
      stampBefore: await getSetting('description.append.stampBefore', ''),
      stampAfter: await getSetting('description.append.stampAfter', ''),
    }),
  });
  const [prefix, setPrefix] = useState('');
  const [suffix, setSuffix] = useState('');
  const [stamp, setStamp] = useState(DEFAULT_STAMP_FORMAT);
  const [stampBefore, setStampBefore] = useState('');
  const [stampAfter, setStampAfter] = useState('');
  useEffect(() => {
    if (data) {
      setPrefix(data.prefix);
      setSuffix(data.suffix);
      setStamp(data.stamp);
      setStampBefore(data.stampBefore);
      setStampAfter(data.stampAfter);
    }
  }, [data]);
  // A live sample, or the reason the pattern can't be used.
  let sample = '';
  let stampError = '';
  try {
    sample = formatDate(new Date(), stamp || DEFAULT_STAMP_FORMAT);
  } catch (e) {
    stampError = e instanceof Error ? e.message : 'Not a valid pattern';
  }

  const save = useMutation({
    mutationFn: async () => {
      await setSetting('description.append.prefix', prefix);
      await setSetting('description.append.suffix', suffix);
      await setSetting('description.append.stamp', stamp.trim() || DEFAULT_STAMP_FORMAT);
      await setSetting('description.append.stampBefore', stampBefore);
      await setSetting('description.append.stampAfter', stampAfter);
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'description.append'] }),
  });

  return (
    <Box sx={{ mb: 4 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Append to description
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
        Wrapped around whatever's typed into the always-visible "append" field under a record's
        description. Use <code>\n</code> for a newline — the default starts a new paragraph.
      </Typography>
      <Stack direction="row" spacing={2} alignItems="center">
        <TextField size="small" label="Prefix" value={prefix} onChange={(e) => setPrefix(e.target.value)} sx={{ width: 220 }} />
        <TextField size="small" label="Suffix" value={suffix} onChange={(e) => setSuffix(e.target.value)} sx={{ width: 220 }} />
      </Stack>
      <Stack direction="row" spacing={2} alignItems="flex-start" flexWrap="wrap" useFlexGap sx={{ mt: 2 }}>
        <TextField
          size="small"
          label="Text before"
          placeholder="e.g. > "
          value={stampBefore}
          onChange={(e) => setStampBefore(e.target.value)}
          sx={{ width: 120 }}
          inputProps={{ style: { fontFamily: 'monospace', whiteSpace: 'pre' }, dir: 'auto' }}
        />
        <TextField
          size="small"
          label="Date-time stamp"
          value={stamp}
          onChange={(e) => setStamp(e.target.value)}
          error={!!stampError}
          helperText={stampError || `Looks like: ${stampBefore}${sample}${stampAfter}`}
          sx={{ width: 300 }}
          inputProps={{ style: { fontFamily: 'monospace' } }}
        />
        <TextField
          size="small"
          label="Text after"
          placeholder="e.g. :"
          value={stampAfter}
          onChange={(e) => setStampAfter(e.target.value)}
          sx={{ width: 120 }}
          inputProps={{ style: { fontFamily: 'monospace', whiteSpace: 'pre' }, dir: 'auto' }}
        />
        <TextField
          select
          size="small"
          label="Presets"
          value=""
          onChange={(e) => setStamp(e.target.value)}
          sx={{ width: 300 }}
        >
          {STAMP_PRESETS.map((p) => (
            <MenuItem key={p} value={p}>
              <Box component="span" sx={{ fontFamily: 'monospace', mr: 1.5 }}>{p}</Box>
              <Box component="span" sx={{ color: 'text.secondary' }}>{formatDate(new Date(), p)}</Box>
            </MenuItem>
          ))}
        </TextField>
        <Button variant="contained" size="small" disabled={save.isPending || !!stampError} onClick={() => save.mutate()} sx={{ mt: 0.5 }}>
          Save
        </Button>
      </Stack>
      <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 0.5 }}>
        Each appended entry opens with this line: the text before, the date-time, the text after (spaces count).
        Pattern letters: yyyy year, MM month,
        MMM Jan, dd day, EEE Mon, HH 24-hour, hh 12-hour, mm minutes, a AM/PM; put other letters in 'quotes'.
      </Typography>
    </Box>
  );
}

/** Show/hide the tool pages in the sidebar (Settings & Help are always available). */
function PagesSection() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['page-settings-admin'], queryFn: () => getSettingsMulti(PAGE_SETTING_KEYS) });
  const save = useMutation({
    mutationFn: ({ key, enabled }: { key: string; enabled: boolean }) =>
      setSetting(pageSettingKey(key), enabled ? 'true' : 'false'),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['page-settings-admin'] });
      qc.invalidateQueries({ queryKey: ['page-settings'] });
    },
  });

  return (
    <Box sx={{ mb: 4 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Pages
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
        Show or hide the tool pages in the sidebar. Settings &amp; Help are always available.
      </Typography>
      <Box sx={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(190px, 1fr))' }}>
        {TOGGLEABLE_PAGES.map((p) => (
          <FormControlLabel
            key={p.key}
            control={
              <Switch
                size="small"
                checked={(data?.[pageSettingKey(p.key)] ?? '') !== 'false'}
                onChange={(e) => save.mutate({ key: p.key, enabled: e.target.checked })}
              />
            }
            label={p.label}
          />
        ))}
      </Box>
    </Box>
  );
}

/**
 * Show/hide the features that aren't whole pages — sidebar sections rather than routes, so they
 * can't be expressed as a [TOGGLEABLE_PAGES] entry.
 */
function FeaturesSection() {
  const qc = useQueryClient();
  const { data } = useQuery({
    queryKey: ['feature-settings-admin'],
    queryFn: () => getSettingsMulti(FEATURE_SETTING_KEYS),
  });
  const save = useMutation({
    mutationFn: ({ key, enabled }: { key: string; enabled: boolean }) =>
      setSetting(featureSettingKey(key), enabled ? 'true' : 'false'),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['feature-settings-admin'] });
      qc.invalidateQueries({ queryKey: ['feature-settings'] });
    },
  });

  return (
    <Box sx={{ mb: 4 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Features
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
        Parts of the interface that aren&apos;t pages of their own.
      </Typography>
      <Stack>
        {TOGGLEABLE_FEATURES.map((f) => (
          <FormControlLabel
            key={f.key}
            control={
              <Switch
                size="small"
                checked={(data?.[featureSettingKey(f.key)] ?? '') !== 'false'}
                onChange={(e) => save.mutate({ key: f.key, enabled: e.target.checked })}
              />
            }
            label={
              <Box>
                <Typography variant="body2">{f.label}</Typography>
                <Typography variant="caption" color="text.secondary">
                  {f.description}
                </Typography>
              </Box>
            }
            sx={{ alignItems: 'flex-start', mb: 1 }}
          />
        ))}
      </Stack>
    </Box>
  );
}

/**
 * Desktop notifications: overdue/due-soon tasks & planners, and a daily "no journal entry yet"
 * reminder. The reminder hour is a server setting (same for every device); whether notifications
 * are on, and the browser permission itself, are inherently per-browser.
 */
function NotificationsSection() {
  const qc = useQueryClient();
  const { data } = useQuery({
    queryKey: ['setting', 'journal.reminder-hour'],
    queryFn: () => getSetting('journal.reminder-hour', '17'),
  });
  const [hour, setHour] = useState('');
  useEffect(() => {
    if (data != null) setHour(data);
  }, [data]);
  const save = useMutation({
    mutationFn: () => {
      const n = Math.min(23, Math.max(0, Number(hour) || 17));
      return setSetting('journal.reminder-hour', String(n));
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'journal.reminder-hour'] }),
  });

  const nudge = useQuery({
    queryKey: ['setting', 'timer.nudge-minutes'],
    queryFn: () => getSetting('timer.nudge-minutes', '5'),
  });
  const [minutes, setMinutes] = useState('');
  useEffect(() => {
    if (nudge.data != null) setMinutes(nudge.data);
  }, [nudge.data]);
  const saveMinutes = useMutation({
    mutationFn: () => setSetting('timer.nudge-minutes', String(Math.min(240, Math.max(1, Math.round(Number(minutes) || 5))))),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'timer.nudge-minutes'] }),
  });

  const stay = useQuery({
    queryKey: ['setting', NOTIFY_TIMEOUT_SETTING],
    queryFn: () => getSetting(NOTIFY_TIMEOUT_SETTING, String(DEFAULT_NOTIFY_TIMEOUT_SECONDS)),
  });
  const [seconds, setSeconds] = useState('');
  useEffect(() => {
    if (stay.data != null) setSeconds(stay.data);
  }, [stay.data]);
  const saveSeconds = useMutation({
    mutationFn: () => {
      const v = String(notifyTimeoutSeconds(seconds));
      setSeconds(v);
      return setSetting(NOTIFY_TIMEOUT_SETTING, v);
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', NOTIFY_TIMEOUT_SETTING] }),
  });

  const { prefs, update } = useNotificationPrefs();
  const supported = typeof Notification !== 'undefined';
  const [permission, setPermission] = useState(supported ? Notification.permission : 'denied');

  const requestPermission = () => {
    if (!supported) return;
    Notification.requestPermission().then(setPermission);
  };

  return (
    <Box sx={{ mb: 4 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Notifications
      </Typography>
      <Stack spacing={1.5} sx={{ maxWidth: 480 }}>
        {!supported && (
          <Alert severity="warning" sx={{ py: 0 }}>
            This browser doesn't support desktop notifications.
          </Alert>
        )}
        {supported && permission === 'denied' && (
          <Alert severity="warning" sx={{ py: 0 }}>
            Notifications are blocked for this site — allow them in the browser's site settings.
          </Alert>
        )}
        <Stack direction="row" spacing={2} alignItems="center">
          <FormControlLabel
            control={
              <Switch
                checked={prefs.enabled && permission === 'granted'}
                disabled={!supported}
                onChange={(e) => {
                  update({ enabled: e.target.checked });
                  if (e.target.checked && permission === 'default') requestPermission();
                }}
              />
            }
            label="Enable desktop notifications (overdue tasks/planners, missing journal entry)"
          />
        </Stack>
        <Stack direction="row" spacing={2} alignItems="center">
          <TextField
            size="small"
            type="number"
            label="Journal reminder hour"
            value={hour}
            onChange={(e) => setHour(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && !save.isPending && save.mutate()}
            helperText="24h, e.g. 17 = 5pm"
            inputProps={{ min: 0, max: 23 }}
            sx={{ width: 220 }}
          />
          <Button variant="contained" size="small" disabled={save.isPending} onClick={() => save.mutate()}>
            Save
          </Button>
        </Stack>
        <Stack direction="row" spacing={2} alignItems="center">
          <TextField
            size="small"
            type="number"
            label="No-timer reminder every (minutes)"
            value={minutes}
            onChange={(e) => setMinutes(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && !saveMinutes.isPending && saveMinutes.mutate()}
            helperText="Not while a plan covers the current hour. Also used by the desktop nudge."
            inputProps={{ min: 1, max: 240 }}
            sx={{ width: 220 }}
          />
          <Button variant="contained" size="small" disabled={saveMinutes.isPending} onClick={() => saveMinutes.mutate()}>
            Save
          </Button>
        </Stack>
        <Stack direction="row" spacing={2} alignItems="center">
          <TextField
            size="small"
            type="number"
            label="Close notifications after (seconds)"
            value={seconds}
            onChange={(e) => setSeconds(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && !saveSeconds.isPending && saveSeconds.mutate()}
            helperText="0 = stay until clicked. Also used by the desktop nudge."
            inputProps={{ min: 0, max: MAX_NOTIFY_TIMEOUT_SECONDS }}
            sx={{ width: 220 }}
          />
          <Button variant="contained" size="small" disabled={saveSeconds.isPending} onClick={() => saveSeconds.mutate()}>
            Save
          </Button>
        </Stack>
      </Stack>
    </Box>
  );
}

/** When "autoCollect"-flagged indicators are computed and saved automatically each day. */
function IndicatorAutoCollectSection() {
  const qc = useQueryClient();
  const { data } = useQuery({
    queryKey: ['setting', 'indicator.autoCollect.time'],
    queryFn: () => getSetting('indicator.autoCollect.time', '23:50'),
  });
  const [time, setTime] = useState('');
  useEffect(() => {
    if (data != null) setTime(data);
  }, [data]);
  const save = useMutation({
    mutationFn: () => setSetting('indicator.autoCollect.time', time || '23:50'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'indicator.autoCollect.time'] }),
  });

  return (
    <Box sx={{ mb: 4 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Indicator auto-collection
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5, maxWidth: 480 }}>
        Indicators with "Auto-collect" enabled (query/file-count/script) have their value computed
        and saved automatically, once a day, at this time — instead of waiting for manual
        confirmation on the Indicators page.
      </Typography>
      <Stack direction="row" spacing={2} alignItems="center">
        <TextField
          size="small"
          type="time"
          label="Run time"
          value={time}
          onChange={(e) => setTime(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && !save.isPending && save.mutate()}
          InputLabelProps={{ shrink: true }}
          sx={{ width: 220 }}
        />
        <Button variant="contained" size="small" disabled={save.isPending} onClick={() => save.mutate()}>
          Save
        </Button>
      </Stack>
    </Box>
  );
}

/** Whether clicks in the navigation pane open a new browser tab (on by default). */
function NavigationSection() {
  const qc = useQueryClient();
  const newTab = useNavNewTab();
  const save = useMutation({
    mutationFn: (v: boolean) => setSetting(NAV_NEW_TAB_SETTING, v ? 'true' : 'false'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', NAV_NEW_TAB_SETTING] }),
  });
  const hideApp = useHideAppNameInTab();
  const saveHide = useMutation({
    mutationFn: (v: boolean) => setSetting(HIDE_APP_NAME_IN_TAB_SETTING, v ? 'true' : 'false'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', HIDE_APP_NAME_IN_TAB_SETTING] }),
  });
  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Navigation
      </Typography>
      <FormControlLabel
        sx={{ display: 'flex' }}
        control={<Switch checked={newTab} onChange={(e) => save.mutate(e.target.checked)} />}
        label="Open navigation-pane clicks (modules, tools, reports, search) in a new tab, keeping this tab as it is"
      />
      <FormControlLabel
        sx={{ display: 'flex' }}
        control={<Switch checked={hideApp} onChange={(e) => saveHide.mutate(e.target.checked)} />}
        label="Hide the app name in the browser tab title (just “Calendar”, “Resources”…)"
      />
    </Box>
  );
}

/** Toggle whether exporting a record's text opens the file (xdg-open) afterwards. */
/** 12- or 24-hour times on the Calendar page and the dashboards' calendars (12-hour by default). */
function CalendarClockSection() {
  const qc = useQueryClient();
  const hour12 = useHour12();
  const save = useMutation({
    mutationFn: (h12: boolean) => setSetting(HOUR12_SETTING, h12 ? 'true' : 'false'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', HOUR12_SETTING] }),
  });
  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Calendar
      </Typography>
      <FormControlLabel
        control={<Switch checked={!hour12} onChange={(e) => save.mutate(!e.target.checked)} />}
        label="24-hour clock (13:00 rather than 1 PM) on the calendar and the dashboards"
      />
    </Box>
  );
}

/** The background of highlighted text in a record's details panel and read page. */
function HighlightColorSection() {
  const qc = useQueryClient();
  const saved = useHighlightColor();
  const style = useHighlightStyle();
  const save = useMutation({
    mutationFn: (color: string) => setSetting(HIGHLIGHT_COLOR_SETTING, color),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', HIGHLIGHT_COLOR_SETTING] }),
  });
  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Highlights
      </Typography>
      <Stack direction="row" spacing={1.5} alignItems="center" flexWrap="wrap" useFlexGap>
        <input
          key={saved}
          type="color"
          defaultValue={saved}
          aria-label="Highlight colour"
          // Saved when the picker closes, not on every step of a drag across it.
          onBlur={(e) => e.target.value !== saved && save.mutate(e.target.value)}
          style={{ width: 36, height: 26, border: 'none', background: 'none', cursor: 'pointer', padding: 0 }}
        />
        <Box component="span" sx={style}>
          Highlighted text looks like this
        </Box>
        <Button
          size="small"
          disabled={saved === DEFAULT_HIGHLIGHT_COLOR}
          onClick={() => save.mutate(DEFAULT_HIGHLIGHT_COLOR)}
        >
          Reset to default
        </Button>
      </Stack>
    </Box>
  );
}

function ExportSection() {
  const qc = useQueryClient();
  const { data } = useQuery({
    queryKey: ['setting', 'export.open'],
    queryFn: () => getSetting('export.open', 'true'),
  });
  const open = data !== 'false';

  const save = useMutation({
    mutationFn: (v: boolean) => setSetting('export.open', v ? 'true' : 'false'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'export.open'] }),
  });

  // The calendar auto-exports a brand-new day journal's _record.md; this controls whether
  // that file is opened too — independent of the manual "Export to file" toggle above.
  const { data: calData } = useQuery({
    queryKey: ['setting', 'calendar.journalDay.open'],
    queryFn: () => getSetting('calendar.journalDay.open', 'false'),
  });
  const calOpen = calData === 'true';

  const saveCal = useMutation({
    mutationFn: (v: boolean) => setSetting('calendar.journalDay.open', v ? 'true' : 'false'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'calendar.journalDay.open'] }),
  });

  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Export
      </Typography>
      <Stack>
        <FormControlLabel
          control={<Switch checked={open} onChange={(e) => save.mutate(e.target.checked)} />}
          label="Open the file after “Export to file” (xdg-open)"
        />
        <FormControlLabel
          control={<Switch checked={calOpen} onChange={(e) => saveCal.mutate(e.target.checked)} />}
          label="Open the file after a new calendar-day journal is auto-exported"
        />
      </Stack>
    </Box>
  );
}


/**
 * What bookmarking a record should DO, beyond flagging it.
 *
 * Both are off by default and always have to be asked for. Bookmarking is a note to self — on its
 * own it has no business writing to the filesystem or launching a desktop app, and an editor window
 * appearing because you clicked a star is startling rather than helpful.
 *
 * Combo boxes rather than switches, because these two are unlike the visibility toggles above:
 * those hide bits of the interface, these make something happen on your disk. Having to pick "On"
 * from a list is a slightly deliberate act, which suits them.
 */
function BookmarkSection() {
  const qc = useQueryClient();

  // Two plain useQuery calls rather than a `readSetting(key)` helper: a helper that calls a hook is
  // a hook, and one that isn't named useSomething slips straight past the lint rule that keeps hook
  // order honest. Two keys don't justify the risk.
  const { data: linkValue } = useQuery({
    queryKey: ['setting', 'bookmark.symlink'],
    queryFn: () => getSetting('bookmark.symlink', 'false'),
  });
  const { data: openValue } = useQuery({
    queryKey: ['setting', 'bookmark.open-checkout'],
    queryFn: () => getSetting('bookmark.open-checkout', 'false'),
  });
  const link = linkValue === 'true';
  const open = openValue === 'true';

  const save = useMutation({
    mutationFn: ({ key, on }: { key: string; on: boolean }) => setSetting(key, on ? 'true' : 'false'),
    onSuccess: (_r, { key }) => qc.invalidateQueries({ queryKey: ['setting', key] }),
  });

  const combo = (key: string, value: boolean, label: string, help: string) => (
    <Stack direction="row" alignItems="flex-start" spacing={2} sx={{ mb: 1.5 }}>
      <TextField
        select
        size="small"
        value={value ? 'true' : 'false'}
        onChange={(e) => save.mutate({ key, on: e.target.value === 'true' })}
        sx={{ width: 96, flexShrink: 0 }}
      >
        <MenuItem value="false">Off</MenuItem>
        <MenuItem value="true">On</MenuItem>
      </TextField>
      <Box sx={{ pt: 0.5 }}>
        <Typography variant="body2">{label}</Typography>
        <Typography variant="caption" color="text.secondary">
          {help}
        </Typography>
      </Box>
    </Stack>
  );

  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        On bookmarking
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
        Extra things a bookmark can trigger. Both are off unless you turn them on; removing a
        bookmark always removes its symlink, whatever these say, so nothing is left stranded.
      </Typography>
      {combo(
        'bookmark.symlink',
        link,
        'Create a symbolic link in the checkout folder',
        'A link per bookmarked record, pointing at its repository-1 folder. Its checkout text is written at the same time, so the folder isn\u2019t empty.',
      )}
      {combo(
        'bookmark.open-checkout',
        open,
        'Open the record\u2019s checkout text',
        'Writes the record\u2019s _record.md and opens it (xdg-open). Independent of the Export setting above, which governs the manual \u201cExport to file\u201d button.',
      )}
    </Box>
  );
}


/**
 * Which status a task takes when its completion checkbox is ticked.
 *
 * Completing a task used to mean different things depending on where you did it: the mobile push
 * set the status by a hardcoded "done" code, while the web checkmark and the sprint review stamped
 * the completion date and left the status alone — so the same task read as finished on one screen
 * and open on another. Now all three apply whatever is chosen here.
 *
 * The list is the task form's own status list, so the choice can only ever be a status that
 * actually exists. "Leave unchanged" is a real option: an instance with no notion of "done" should
 * record the completion date and touch nothing else rather than have one invented for it.
 */
function TaskCompletionSection() {
  const qc = useQueryClient();
  const KEY = 'task.done-status-id';

  const { data: lookups } = useQuery({
    queryKey: ['lookups', 'tasks'],
    queryFn: () => getLookups('tasks'),
    staleTime: 300_000,
  });
  const { data: current } = useQuery({
    queryKey: ['setting', KEY],
    queryFn: () => getSetting(KEY, ''),
  });

  const save = useMutation({
    mutationFn: (id: string) => setSetting(KEY, id),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', KEY] }),
  });

  const statuses = lookups?.statuses ?? [];

  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Tasks
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
        The status a task moves to when you tick its completion checkbox — on the record, in a
        sprint review, or from the phone. A status you set yourself on the same save still wins.
      </Typography>
      <TimerTimeoutField />
      <LanguageCodesField />

      <TodayCountField />

      <TextField
        select
        size="small"
        label="Status on completion"
        value={current ?? ''}
        onChange={(e) => save.mutate(e.target.value)}
        sx={{ minWidth: 260 }}
      >
        <MenuItem value="">
          <em>Leave unchanged</em>
        </MenuItem>
        {statuses.map((s) => (
          <MenuItem key={s.id} value={String(s.id)}>
            {s.name}
            {s.code ? ` (${s.code})` : ''}
          </MenuItem>
        ))}
      </TextField>
    </Box>
  );
}

/**
 * How long a time-tracking session may run before it stops itself.
 *
 * There has always been a 60-minute cut-off, but it lived in a per-browser localStorage preference
 * with no UI at all — a hidden default nobody could change. It is a server setting now, so the
 * answer is the same on every machine, and blank still means 60.
 */
function TimerTimeoutField() {
  const qc = useQueryClient();
  const KEY = 'timer.max-slot-minutes';
  const { data } = useQuery({
    queryKey: ['setting', KEY],
    queryFn: () => getSetting(KEY, String(DEFAULT_MAX_SLOT_MINUTES)),
  });
  const [value, setValue] = useState('');
  useEffect(() => {
    if (data != null) setValue(data);
  }, [data]);

  const save = useMutation({
    mutationFn: (v: string) => setSetting(KEY, v),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', KEY] }),
  });

  return (
    <Box sx={{ mb: 2 }}>
      <TextField
        size="small"
        type="number"
        label="Auto-stop a timer after (minutes)"
        value={value}
        onChange={(e) => setValue(e.target.value)}
        onBlur={() => value !== data && save.mutate(value)}
        onKeyDown={(e) => e.key === 'Enter' && save.mutate(value)}
        inputProps={{ min: 1 }}
        sx={{ width: 260 }}
        helperText={`Blank or invalid falls back to ${DEFAULT_MAX_SLOT_MINUTES}. The session is saved ending at the cut-off, not when the browser noticed.`}
      />
    </Box>
  );
}

/**
 * How many records each column of the Today page lists.
 *
 * A server setting rather than a per-browser one: it is a statement about how much of a summary is
 * useful, not about this machine, and the page is the first thing seen on every device.
 */
function TodayCountField() {
  const qc = useQueryClient();
  const KEY = TODAY_COUNT_KEY;
  const { data } = useQuery({
    queryKey: ['setting', KEY],
    queryFn: () => getSetting(KEY, String(DEFAULT_TODAY_COUNT)),
  });
  const [value, setValue] = useState('');
  useEffect(() => {
    if (data != null) setValue(data);
  }, [data]);

  const save = useMutation({
    mutationFn: (v: string) => setSetting(KEY, v),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['setting', KEY] });
      qc.invalidateQueries({ queryKey: ['today'] });
    },
  });

  return (
    <Box sx={{ mb: 2 }}>
      <TextField
        size="small"
        type="number"
        label="Today page: records per column"
        value={value}
        onChange={(e) => setValue(e.target.value)}
        onBlur={() => value !== data && save.mutate(value)}
        onKeyDown={(e) => e.key === 'Enter' && save.mutate(value)}
        inputProps={{ min: 1, max: 50 }}
        sx={{ width: 300 }}
        helperText={`How many newest-created and newest-modified records each module shows on the home page. Blank or invalid falls back to ${DEFAULT_TODAY_COUNT}; capped at 50.`}
      />
    </Box>
  );
}

/**
 * The language codes the `'code` tag accepts.
 *
 * A whitelist rather than "any letters after an apostrophe": an unrecognised tag is far more likely
 * to be a quoted word than a language nobody has configured, and accepting it would silently drop
 * that word from a title or a search. Only what is listed here is treated as a language.
 */
function LanguageCodesField() {
  const qc = useQueryClient();
  const KEY = 'language.codes';
  const DEFAULT = 'ar,en,fr,fa,de';
  const { data } = useQuery({
    queryKey: ['setting', KEY],
    queryFn: () => getSetting(KEY, DEFAULT),
  });
  const [value, setValue] = useState('');
  useEffect(() => {
    if (data != null) setValue(data);
  }, [data]);

  const save = useMutation({
    mutationFn: (v: string) => setSetting(KEY, v),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', KEY] }),
  });

  return (
    <Box sx={{ mb: 2 }}>
      <TextField
        size="small"
        label="Language codes"
        value={value}
        onChange={(e) => setValue(e.target.value)}
        onBlur={() => value !== data && save.mutate(value)}
        onKeyDown={(e) => e.key === 'Enter' && save.mutate(value)}
        sx={{ width: 380 }}
        helperText={`Comma-separated. Typing an apostrophe and one of these — 'ar, 'en — sets a record's language when editing or importing, and filters by it when searching. Anything not listed stays ordinary text. Default: ${DEFAULT}.`}
      />
    </Box>
  );
}


/**
 * Where the Local notes page reads from.
 *
 * Two paths, and both are shown with the evidence that they resolved — the note count and the
 * course count. A path field that only echoes what you typed is the least useful kind: the mistakes
 * here are a folder that does not exist and a bank that is not where the search expects it, and
 * both are invisible until something counts what it found.
 */
function LocalNotesSection() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['local-notes-config'], queryFn: getLocalNotesConfig });
  const [dir, setDir] = useState('');
  const [bank, setBank] = useState('');
  const [touched, setTouched] = useState(false);

  useEffect(() => {
    if (data && !touched) {
      setDir(data.dir);
      setBank(data.tagBankSetting);
    }
  }, [data, touched]);

  const save = useMutation({
    mutationFn: () => updateLocalNotesConfig({ dir, tagBankPath: bank }),
    onSuccess: (res) => {
      setDir(res.dir);
      setBank(res.tagBankSetting);
      setTouched(false);
      qc.invalidateQueries({ queryKey: ['local-notes-config'] });
      qc.invalidateQueries({ queryKey: ['local-notes'] });
    },
  });

  const edit = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setTouched(true);
  };

  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Local notes
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        The folder of plain markdown notes the desktop app writes. It is listed, searched, added to
        and edited on the <Link to="/local-notes">Local notes</Link> page, and it is the same folder
        the <Link to="/import">Import notes</Link> page consumes from. The server reads it off its
        own disk, so it has to be a path on the machine running the backend. Leave blank for the
        default.
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        The subject grouping resolves a note&rsquo;s <code>#A.salat</code> to a course through the{' '}
        <strong>tags field on the course records</strong>, so it needs no file. The tag-bank file
        below is only a fallback for an installation whose courses have not been given their tags
        yet.
      </Typography>
      <Paper variant="outlined" sx={{ p: 2 }}>
        <Stack spacing={2} sx={{ maxWidth: 680 }}>
          <TextField
            size="small"
            fullWidth
            label="Notes folder"
            helperText={
              data
                ? data.dirExists
                  ? `${data.notes} note${data.notes === 1 ? '' : 's'} found · default is ${data.defaultDir}`
                  : `That folder does not exist on the server · default is ${data.defaultDir}`
                : ' '
            }
            error={Boolean(data && !data.dirExists)}
            value={dir}
            onChange={edit(setDir)}
            onKeyDown={(e) => e.key === 'Enter' && !save.isPending && save.mutate()}
            inputProps={{ style: { fontFamily: 'monospace' } }}
          />
          <TextField
            size="small"
            fullWidth
            label="Tag bank file (fallback only)"
            helperText={
              data
                ? data.vocabularyFromCourses
                  ? `Not in use — the subject view is reading ${data.vocabularySource}`
                  : data.tagBankFound
                    ? `${data.tagBankCourses} courses loaded from this file (no course record carries tags yet)`
                    : `No vocabulary: no course has tags, and no bank file at ${data.tagBankPath} — the subject view groups by department letter only`
                : ' '
            }
            placeholder="blank = look for <notes folder>/*.d/tag-bank.md, then tag-bank.md beside it"
            value={bank}
            onChange={edit(setBank)}
            onKeyDown={(e) => e.key === 'Enter' && !save.isPending && save.mutate()}
            inputProps={{ style: { fontFamily: 'monospace' } }}
          />
          <Stack direction="row" spacing={2} alignItems="center">
            <Button variant="contained" onClick={() => save.mutate()} disabled={save.isPending}>
              Save
            </Button>
            {!touched && save.isSuccess && (
              <Alert severity="success" sx={{ py: 0 }}>
                Saved.
              </Alert>
            )}
            {save.isError && (
              <Alert severity="error" sx={{ py: 0 }}>
                {String(save.error)}
              </Alert>
            )}
          </Stack>
        </Stack>
      </Paper>
    </Box>
  );
}

/**
 * Local notes of chosen types at one priority (by default T and G at p4, the phone's Top priority
 * widget) go to the Work inbox by themselves, once each; edits update the capture until triaged.
 */
function NotesFeedSection() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['notes-feed'], queryFn: getNotesFeed });
  const [types, setTypes] = useState('');
  const [priority, setPriority] = useState('');
  useEffect(() => {
    if (data) {
      setTypes(data.types);
      setPriority(String(data.priority));
    }
  }, [data]);
  const save = useMutation({
    mutationFn: (enabled?: boolean) =>
      updateNotesFeed({ enabled, types, priority: Number(priority) || 4 }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['notes-feed'] });
    },
  });
  const scan = useMutation({
    mutationFn: scanNotesFeed,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['captures'] });
      qc.invalidateQueries({ queryKey: ['my-work'] });
    },
  });
  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Notes to the Work inbox
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2, maxWidth: 680 }}>
        Notes in the folder above of these types, at this priority, go to the{' '}
        <Link to="/inbox">Work inbox</Link> by themselves — checked every five minutes, each note once.
        Editing a note updates its capture until you triage it; a dropped one never comes back.
      </Typography>
      <Paper variant="outlined" sx={{ p: 2 }}>
        <Stack spacing={2} sx={{ maxWidth: 680 }}>
          <FormControlLabel
            control={
              <Switch checked={Boolean(data?.enabled)} onChange={(e) => save.mutate(e.target.checked)} />
            }
            label={`Send these notes to the inbox${data ? ` (${data.matching} match now)` : ''}`}
          />
          <Stack direction="row" spacing={2}>
            <TextField
              size="small"
              label="Types"
              helperText="Letters, comma-separated"
              value={types}
              onChange={(e) => setTypes(e.target.value)}
              sx={{ width: 200 }}
            />
            <TextField
              size="small"
              type="number"
              label="Priority"
              value={priority}
              onChange={(e) => setPriority(e.target.value)}
              sx={{ width: 120 }}
            />
          </Stack>
          <Stack direction="row" spacing={2} alignItems="center">
            <Button variant="contained" onClick={() => save.mutate(undefined)} disabled={save.isPending}>
              Save
            </Button>
            <Button onClick={() => scan.mutate()} disabled={scan.isPending || !data?.enabled}>
              Check now
            </Button>
            {scan.data && (
              <Alert severity="success" sx={{ py: 0 }}>
                {scan.data.added} added, {scan.data.updated} updated
              </Alert>
            )}
            {(save.isError || scan.isError) && (
              <Alert severity="error" sx={{ py: 0 }}>
                {String(save.error ?? scan.error)}
              </Alert>
            )}
          </Stack>
        </Stack>
      </Paper>
    </Box>
  );
}

/** Firefox history → the day's Web journal (type web, date only), every hour, and the Sites visited indicator. */
function BrowserJournalSection() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['browser-journal'], queryFn: getBrowserJournal });
  const [exclude, setExclude] = useState('');
  const [profile, setProfile] = useState('');
  useEffect(() => {
    if (data) {
      setExclude(data.exclude);
      setProfile(data.profile);
    }
  }, [data]);
  const save = useMutation({
    mutationFn: (enabled?: boolean) => updateBrowserJournal({ enabled, exclude, profile }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['browser-journal'] }),
  });
  const run = useMutation({
    mutationFn: runBrowserJournal,
    onSuccess: () => qc.invalidateQueries({ queryKey: ['browser-journal'] }),
  });
  const sites = run.data ? Object.values(run.data.sitesByDay).pop() : undefined;
  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Browser journal
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2, maxWidth: 680 }}>
        Every hour, the pages visited in Firefox since the last run are added to the day's journal of type
        Web (“Web dd-MM-yyyy”, a date with no time, so it stays off the calendar), under the time range — one line per page. The indicator{' '}
        <b>Sites visited</b> keeps the day's count of distinct sites. Firefox must run on the same computer
        as the server.
      </Typography>
      <Paper variant="outlined" sx={{ p: 2 }}>
        <Stack spacing={2} sx={{ maxWidth: 680 }}>
          <FormControlLabel
            control={<Switch checked={Boolean(data?.enabled)} onChange={(e) => save.mutate(e.target.checked)} />}
            label={
              data?.lastRun
                ? `Keep the browser journal (last run ${new Date(data.lastRun).toLocaleString()})`
                : 'Keep the browser journal'
            }
          />
          <TextField
            size="small"
            label="Leave out sites containing"
            helperText="Comma-separated; “claude” leaves out claude.ai and claude.com"
            value={exclude}
            onChange={(e) => setExclude(e.target.value)}
          />
          <TextField
            size="small"
            label="Firefox profile folder"
            helperText={data?.places ? `Reading ${data.places}` : 'Not found — give the profile folder'}
            placeholder="Empty: Firefox's default profile"
            value={profile}
            onChange={(e) => setProfile(e.target.value)}
          />
          <Stack direction="row" spacing={2} alignItems="center">
            <Button variant="contained" onClick={() => save.mutate(undefined)} disabled={save.isPending}>
              Save
            </Button>
            <Button onClick={() => run.mutate()} disabled={run.isPending || !data?.places}>
              Run now
            </Button>
            {run.data && (
              <Alert severity="success" sx={{ py: 0 }}>
                {run.data.pages} page{run.data.pages === 1 ? '' : 's'} added
                {sites != null ? ` · ${sites} sites today` : ''}
              </Alert>
            )}
            {(save.isError || run.isError) && (
              <Alert severity="error" sx={{ py: 0 }}>
                {errorDetail(save.error ?? run.error, 'That did not work.')}
              </Alert>
            )}
          </Stack>
        </Stack>
      </Paper>
    </Box>
  );
}

const FILE_SOURCE_LABEL: Record<string, string> = {
  repo1: 'Repo 1',
  repo2: 'Repo 2',
  repo3: 'Repo 3',
  notes: 'Note companion folders',
};

/**
 * Search page → Files: per source, index the file names, the contents (whitelisted types), or
 * both — the matrix — plus the whitelist, a size cap, and the index's state.
 */
function FileSearchSection() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['file-search-config'], queryFn: getFileSearchConfig });
  const { data: status } = useQuery({
    queryKey: ['file-search-status'],
    queryFn: getFileSearchStatus,
    // Live while a scan runs, so the counts move; idle otherwise.
    refetchInterval: (query) => (query.state.data?.running ? 3000 : 30000),
  });
  const [form, setForm] = useState<FileSearchConfig | null>(null);
  const [types, setTypes] = useState('');
  const [saved, setSaved] = useState(false);
  const [showUnreadable, setShowUnreadable] = useState(false);
  const { data: unreadable } = useQuery({
    queryKey: ['file-search-unreadable'],
    queryFn: getUnreadableFiles,
    enabled: showUnreadable,
  });

  useEffect(() => {
    if (data) {
      setForm(data);
      setTypes(data.contentTypes.join(', '));
    }
  }, [data]);

  const save = useMutation({
    mutationFn: () => saveFileSearchConfig({ ...form!, contentTypes: types.split(/[\s,]+/).filter(Boolean) }),
    onSuccess: (res) => {
      setForm(res);
      setTypes(res.contentTypes.join(', '));
      setSaved(true);
      qc.invalidateQueries({ queryKey: ['file-search-config'] });
      qc.invalidateQueries({ queryKey: ['file-search-status'] });
    },
  });
  const rebuild = useMutation({
    mutationFn: reindexFiles,
    onSuccess: () => qc.invalidateQueries({ queryKey: ['file-search-status'] }),
  });

  if (!form) return null;
  const set = (src: keyof FileSearchConfig['sources'], key: 'names' | 'contents', v: boolean) => {
    setSaved(false);
    setForm((f) => {
      const cur = f!.sources[src];
      // Contents imply names: a file whose text is found is found by its name too.
      const next = key === 'contents' ? { names: v || cur.names, contents: v } : { names: v, contents: v && cur.contents };
      return { ...f!, sources: { ...f!.sources, [src]: next } };
    });
  };
  const when = (ms?: number) => (ms ? new Date(ms).toLocaleString() : 'not yet');
  const last = status?.lastScan;

  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        File search
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        What the Search page finds among files. <strong>Names</strong> covers every file;{' '}
        <strong>Contents</strong> also reads the text of the types listed below (PDF, Office, DjVu…
        converted to plain text). Folders and files starting with a dot are skipped, and symlinks are
        not followed. The index updates itself every 10 minutes, reading only what changed.
      </Typography>
      <Paper variant="outlined" sx={{ p: 2, overflowX: 'auto' }}>
        <Table size="small" sx={{ mb: 2 }}>
          <TableHead>
            <TableRow>
              <TableCell>Source</TableCell>
              <TableCell width={90} align="center">
                Names
              </TableCell>
              <TableCell width={90} align="center">
                Contents
              </TableCell>
              <TableCell width={90} align="right">
                Indexed
              </TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {FILE_SOURCES.map((src) => (
              <TableRow key={src}>
                <TableCell>
                  {FILE_SOURCE_LABEL[src]}
                  <Typography variant="caption" color="text.secondary" sx={{ display: 'block', fontFamily: 'monospace' }}>
                    {status?.roots[src] ?? '—'}
                  </Typography>
                </TableCell>
                <TableCell align="center">
                  <Checkbox size="small" checked={form.sources[src].names} onChange={(e) => set(src, 'names', e.target.checked)} />
                </TableCell>
                <TableCell align="center">
                  <Checkbox size="small" checked={form.sources[src].contents} onChange={(e) => set(src, 'contents', e.target.checked)} />
                </TableCell>
                <TableCell align="right">{status?.perSource[src]?.toLocaleString() ?? '—'}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
        <Stack spacing={2}>
          <TextField
            size="small"
            fullWidth
            label="Contents of these types"
            helperText="File extensions, comma-separated. Other files are found by name only."
            value={types}
            onChange={(e) => {
              setTypes(e.target.value);
              setSaved(false);
            }}
            inputProps={{ style: { fontFamily: 'monospace' } }}
          />
          <TextField
            size="small"
            type="number"
            label="Largest file to read (MB)"
            value={form.maxMb}
            onChange={(e) => {
              setForm((f) => ({ ...f!, maxMb: Number(e.target.value) || 0 }));
              setSaved(false);
            }}
            sx={{ width: 220 }}
          />
          {status && !status.djvuAvailable && types.split(/[\s,]+/).includes('djvu') && (
            <Alert severity="warning" sx={{ py: 0 }}>
              DjVu text needs <code>djvutxt</code>: <code>sudo apt install djvulibre-bin</code>. Until then .djvu
              files are found by name only.
            </Alert>
          )}
          {status?.readOnly && (
            <Alert severity="info" sx={{ py: 0 }}>
              Another running copy of the app owns this index; this one only reads it.
            </Alert>
          )}
          <Stack direction="row" spacing={2} alignItems="center" flexWrap="wrap" useFlexGap>
            <Button variant="contained" onClick={() => save.mutate()} disabled={save.isPending}>
              Save
            </Button>
            <Button onClick={() => rebuild.mutate()} disabled={rebuild.isPending || status?.running}>
              Re-read all files
            </Button>
            {saved && (
              <Alert severity="success" sx={{ py: 0 }}>
                Saved — the index is updating.
              </Alert>
            )}
          </Stack>
          {status && (
            <Typography variant="body2" color="text.secondary">
              {status.running && status.progress
                ? `Scanning ${FILE_SOURCE_LABEL[status.progress.source ?? ''] ?? ''}… ${status.progress.seen.toLocaleString()} files seen, ${status.progress.indexed.toLocaleString()} (re)indexed.`
                : `${status.files.toLocaleString()} files indexed, ${status.withText.toLocaleString()} with their text. Last scan: ${when(last?.finishedAt)}${last?.error ? ` — failed: ${last.error}` : ''}.`}{' '}
              <Button size="small" onClick={() => setShowUnreadable((v) => !v)}>
                {showUnreadable ? 'Hide' : 'Show'} files whose text could not be read
              </Button>
            </Typography>
          )}
          {showUnreadable && unreadable && (
            <Box sx={{ maxHeight: 360, overflow: 'auto', fontSize: 12 }}>
              {Object.keys(unreadable).length === 0 && <Typography variant="body2">None.</Typography>}
              {Object.entries(unreadable).map(([kind, paths]) => (
                <Box key={kind} sx={{ mb: 1 }}>
                  <Typography variant="body2" sx={{ fontWeight: 600 }}>
                    {kind} · {paths.length}
                  </Typography>
                  {paths.map((p) => (
                    <Box key={p} sx={{ fontFamily: 'monospace', pl: 2, wordBreak: 'break-all' }}>
                      {p}
                    </Box>
                  ))}
                </Box>
              ))}
            </Box>
          )}
        </Stack>
      </Paper>
    </Box>
  );
}

/** Edit the three repository root paths (1=sandbox, 2=main, 3=dismissed) + the file-explorer command. */
function RepositoriesSection() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['repo-settings'], queryFn: getRepoSettings });
  const [form, setForm] = useState<RepoSettings>({
    repo1: '',
    repo2: '',
    repo3: '',
    checkout: '',
    explorer: '',
    today: '',
  });
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    if (data) setForm(data);
  }, [data]);

  // ~/tdy → today's journal folder (repo 1), swapped when the day's journal is opened. Off by default.
  const { data: tdyData } = useQuery({
    queryKey: ['setting', 'today.link'],
    queryFn: () => getSetting('today.link', 'false'),
  });
  // Same setting as "On bookmarking → Create a symbolic link", shown here beside its folder.
  const { data: linkData } = useQuery({
    queryKey: ['setting', 'bookmark.symlink'],
    queryFn: () => getSetting('bookmark.symlink', 'false'),
  });
  const saveLink = useMutation({
    mutationFn: (v: boolean) => setSetting('bookmark.symlink', v ? 'true' : 'false'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'bookmark.symlink'] }),
  });
  const saveTdy = useMutation({
    mutationFn: (v: boolean) => setSetting('today.link', v ? 'true' : 'false'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'today.link'] }),
  });
  // <dir>/<summary> → the active plan's / journal entry's Repo 1 folder (ActiveLinkScheduler). On by default.
  const { data: activeData } = useQuery({
    queryKey: ['setting', 'active.link'],
    queryFn: () => getSetting('active.link', 'true'),
  });
  const { data: activeDirData } = useQuery({
    queryKey: ['setting', 'active.link.dir'],
    queryFn: () => getSetting('active.link.dir', '~/new'),
  });
  const [activeDir, setActiveDir] = useState<string | null>(null);
  const saveActive = useMutation({
    mutationFn: (v: boolean) => setSetting('active.link', v ? 'true' : 'false'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'active.link'] }),
  });
  const saveActiveDir = useMutation({
    mutationFn: (v: string) => setSetting('active.link.dir', v.trim() || '~/new'),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['setting', 'active.link.dir'] }),
  });

  const save = useMutation({
    mutationFn: () => updateRepoSettings(form),
    onSuccess: (res) => {
      setForm(res);
      setSaved(true);
      qc.invalidateQueries({ queryKey: ['repo-settings'] });
    },
  });

  const field = (key: keyof RepoSettings, label: string, help?: string) => (
    <TextField
      size="small"
      fullWidth
      label={label}
      helperText={help}
      value={form[key]}
      onChange={(e) => {
        setForm((f) => ({ ...f, [key]: e.target.value }));
        setSaved(false);
      }}
      onKeyDown={(e) => e.key === 'Enter' && !save.isPending && save.mutate()}
      inputProps={{ style: { fontFamily: 'monospace' } }}
    />
  );

  return (
    <Box sx={{ mt: 5 }}>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>
        Repositories
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        Root folders for record files. Each repo shares the layout{' '}
        <code>&lt;repo&gt;/&lt;code&gt;/[type]/[id÷100]/&lt;id&gt;</code> (the per-module “Bucket” toggles
        above). Used by the “Open folder” actions and the daily-journal links. The checkout folder
        holds a symlink per bookmarked record (named <code>&lt;code&gt;&lt;id&gt;</code>, e.g.{' '}
        <code>W18</code>) pointing at its Repo 1 folder — added when a record is bookmarked, removed
        when it's unbookmarked or deleted.
      </Typography>
      <Paper variant="outlined" sx={{ p: 2 }}>
        <Stack spacing={2} sx={{ maxWidth: 560 }}>
          {field('repo1', 'Repo 1 — sandbox / portable', 'e.g. /my-home/rps1')}
          {field('repo2', 'Repo 2 — main')}
          {field('repo3', 'Repo 3 — dismissed')}
          {field('checkout', 'Checkout folder — bookmark symlinks', 'e.g. /my-home/checkout')}
          <FormControlLabel
            sx={{ mt: '0 !important' }}
            control={
              <Switch checked={linkData === 'true'} onChange={(e) => saveLink.mutate(e.target.checked)} />
            }
            label="Link bookmarked records into the checkout folder (off: nothing is created there)"
          />
          {field('today', 'Today link — path of the symlink to today’s journal folder', 'e.g. /my-home/tdy')}
          <FormControlLabel
            sx={{ mt: '0 !important' }}
            control={
              <Switch checked={tdyData === 'true'} onChange={(e) => saveTdy.mutate(e.target.checked)} />
            }
            label="Keep the today link (updated when you open today on the calendar; off: never created)"
          />
          <TextField
            size="small"
            label="Active-record links folder"
            value={activeDir ?? activeDirData ?? ''}
            onChange={(e) => setActiveDir(e.target.value)}
            onBlur={() => {
              if (activeDir != null && activeDir !== activeDirData) saveActiveDir.mutate(activeDir);
            }}
            helperText="Saved when you leave the field. ~ is your home folder."
            inputProps={{ style: { fontFamily: 'monospace' } }}
          />
          <FormControlLabel
            sx={{ mt: '0 !important' }}
            control={
              <Switch checked={activeData !== 'false'} onChange={(e) => saveActive.mutate(e.target.checked)} />
            }
            label="Link the active plan and journal entry (as on the taskbar) into that folder, named by summary — checked every minute"
          />
          {field('explorer', 'File-explorer command', 'e.g. xdg-open or "nemo --existing-window"')}
          <Stack direction="row" spacing={2} alignItems="center">
            <Button variant="contained" onClick={() => save.mutate()} disabled={save.isPending}>
              Save
            </Button>
            {saved && (
              <Alert severity="success" sx={{ py: 0 }}>
                Saved.
              </Alert>
            )}
          </Stack>
        </Stack>
      </Paper>
    </Box>
  );
}

function ModuleRow({ module }: { module: AppModule }) {
  const qc = useQueryClient();
  const [label, setLabel] = useState(module.label);
  const [code, setCode] = useState(module.code ?? '');
  const [color, setColor] = useState(module.color ?? '#9e9e9e');
  const [order, setOrder] = useState(module.sortOrder);
  const [syncOrder, setSyncOrder] = useState(module.syncOrder ?? 0);
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: (body: Partial<AppModule>) => updateModule(module.moduleKey, body),
    onSuccess: () => {
      setError(null);
      qc.invalidateQueries({ queryKey: ['modules'] });
    },
    onError: (e: unknown) => setError(errorDetail(e, 'Save failed.')),
  });

  const dirty =
    label !== module.label ||
    (code || '') !== (module.code ?? '') ||
    order !== module.sortOrder ||
    syncOrder !== (module.syncOrder ?? 0);
  const saveRow = () => dirty && !save.isPending && save.mutate({ label, code, sortOrder: order, syncOrder });

  return (
    <TableRow>
      <TableCell>
        <code>{module.moduleKey}</code>
      </TableCell>
      <TableCell>
        <TextField
          size="small"
          variant="standard"
          value={label}
          onChange={(e) => setLabel(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && saveRow()}
        />
      </TableCell>
      <TableCell>
        <TextField
          size="small"
          variant="standard"
          value={code}
          onChange={(e) => setCode(e.target.value.toUpperCase().slice(0, 4))}
          onKeyDown={(e) => e.key === 'Enter' && saveRow()}
          inputProps={{ style: { fontFamily: 'monospace', textAlign: 'center' } }}
        />
        {error && (
          <Alert severity="error" sx={{ mt: 0.5, py: 0, fontSize: 12 }}>
            {error}
          </Alert>
        )}
      </TableCell>
      <TableCell>
        <input
          type="color"
          value={color}
          onChange={(e) => setColor(e.target.value)}
          onBlur={() => color !== (module.color ?? '') && save.mutate({ color })}
          title="Module accent colour (saved on change)"
          style={{
            width: 36,
            height: 26,
            border: 'none',
            background: 'none',
            cursor: 'pointer',
            padding: 0,
          }}
        />
      </TableCell>
      <TableCell>
        <TextField
          size="small"
          variant="standard"
          type="number"
          value={order}
          onChange={(e) => setOrder(Number(e.target.value))}
          onKeyDown={(e) => e.key === 'Enter' && saveRow()}
          sx={{ width: 60 }}
        />
      </TableCell>
      <TableCell>
        <TextField
          size="small"
          variant="standard"
          type="number"
          value={syncOrder}
          onChange={(e) => setSyncOrder(Number(e.target.value))}
          onKeyDown={(e) => e.key === 'Enter' && saveRow()}
          sx={{ width: 60 }}
        />
      </TableCell>
      <TableCell>
        <Switch
          checked={module.enabled}
          onChange={(e) => save.mutate({ enabled: e.target.checked })}
        />
      </TableCell>
      <TableCell>
        <Switch
          checked={module.bucketBy100 ?? false}
          onChange={(e) => save.mutate({ bucketBy100: e.target.checked })}
        />
      </TableCell>
      <TableCell>
        <Switch
          checked={module.bucketByType ?? false}
          onChange={(e) => save.mutate({ bucketByType: e.target.checked })}
        />
      </TableCell>
      <TableCell>
        <Button
          size="small"
          disabled={!dirty || save.isPending}
          onClick={() => save.mutate({ label, code, sortOrder: order, syncOrder })}
        >
          Save
        </Button>
      </TableCell>
    </TableRow>
  );
}
