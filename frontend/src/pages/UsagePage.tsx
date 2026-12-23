import { Fragment, useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  Box,
  Button,
  LinearProgress,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  ToggleButton,
  ToggleButtonGroup,
  Typography,
} from '@mui/material';
import ExpandMore from '@mui/icons-material/ExpandMore';
import ChevronRight from '@mui/icons-material/ChevronRight';
import { Link as RouterLink } from 'react-router-dom';
import { Chip, Link } from '@mui/material';
import { http } from '../api/client';
import { SideNav } from '../components/SideNav';
import { ENTITIES } from '../config/entities';

interface Count {
  page: string;
  feature: string;
  clicks: number;
}

const OPENED = '(page opened)';

/**
 * Every page there is to open, as the tracker names it (see UsageTracker.pageKey), so the ones
 * never opened can be listed. The fixed routes of main.tsx plus one per module.
 */
const STATIC_PAGES: [string, string][] = [
  ['today', 'Today'], ['calendar', 'Calendar'], ['kanban', 'Kanban'], ['diary', 'Diary'], ['inbox', 'Inbox'],
  ['quran', 'Quran'], ['excerpt-library', 'Excerpt library'], ['checklists', 'Checklists'],
  ['checklists/view', 'Checklist dashboard'], ['slides', 'Slides'], ['videos', 'Videos'],
  ['dashboards', 'Dashboards'], ['bookmarks', 'Bookmarks'], ['indicators', 'Indicators'],
  ['insights', 'Insights'], ['flashcards', 'Flash cards'], ['highlights', 'Highlights'],
  ['local-notes', 'Local notes'], ['sprints', 'Sprints'], ['reports', 'Reports'],
  ['reports/shelf-map', 'Shelf map'], ['reports/all-highlights', 'All highlights'], ['search', 'Search'],
  ['import', 'Import'], ['batch', 'Batch'], ['file-processor', 'File processor'],
  ['media-download', 'Media download (YouTube…)'], ['import-files', 'Import files'], ['expenses', 'Expenses'],
  ['catalog', 'Catalog'], ['images', 'Images'], ['sites', 'Sites'], ['settings', 'Settings'],
  ['parameters', 'Parameters'], ['help', 'Help'], ['audit', 'Audit'], ['trash', 'Trash'],
  ['maintenance', 'Maintenance'], ['admin', 'Admin'], ['users', 'Users'], ['permissions', 'Permissions'],
];
const ALL_PAGES: [string, string][] = [
  ...STATIC_PAGES,
  ...ENTITIES.filter((e) => !STATIC_PAGES.some(([k]) => k === e.key)).map((e) => [e.key, e.label] as [string, string]),
];

/** Web app usage: total clicks per page, and per control within each page (no history). */
export function UsagePage() {
  const { data, isLoading, refetch, isFetching } = useQuery({
    queryKey: ['ui-usage'],
    queryFn: async () => (await http.get<Count[]>('/ui-usage')).data,
  });
  const [view, setView] = useState<'pages' | 'features' | 'unused'>('pages');
  const [open, setOpen] = useState<Set<string>>(new Set());
  const rows = data ?? [];

  const pages = useMemo(() => {
    const m = new Map<string, { page: string; clicks: number; opened: number; features: Count[] }>();
    for (const r of rows) {
      const p = m.get(r.page) ?? { page: r.page, clicks: 0, opened: 0, features: [] };
      if (r.feature === OPENED) p.opened += r.clicks;
      else {
        p.clicks += r.clicks;
        p.features.push(r);
      }
      m.set(r.page, p);
    }
    return [...m.values()].sort((a, b) => b.clicks + b.opened - (a.clicks + a.opened));
  }, [rows]);
  const features = rows.filter((r) => r.feature !== OPENED && r.clicks > 0);
  // Never opened: every page there is, less those with a count. Never clicked: controls the tracker
  // saw on a page (a count of 0), grouped by page.
  const openedPages = new Set(rows.filter((r) => r.feature === OPENED && r.clicks > 0).map((r) => r.page));
  const unopened = ALL_PAGES.filter(([k]) => !openedPages.has(k)).sort((a, b) => a[1].localeCompare(b[1]));
  const unclicked = useMemo(() => {
    const m = new Map<string, string[]>();
    for (const r of rows) {
      if (r.feature === OPENED || r.clicks > 0) continue;
      m.set(r.page, [...(m.get(r.page) ?? []), r.feature]);
    }
    return [...m.entries()].sort((a, b) => a[0].localeCompare(b[0]));
  }, [rows]);
  const pageHref = (k: string) => '/' + (k === 'home' ? '' : k);
  const pageLabel = (k: string) => ALL_PAGES.find(([p]) => p === k)?.[1] ?? '/' + k;
  const totalClicks = features.reduce((a, r) => a + r.clicks, 0);
  const totalOpened = rows.filter((r) => r.feature === OPENED).reduce((a, r) => a + r.clicks, 0);
  const maxPage = Math.max(1, ...pages.map((p) => p.clicks));
  const maxFeature = Math.max(1, ...features.map((f) => f.clicks));

  const bar = (n: number, max: number) => (
    <LinearProgress variant="determinate" value={(100 * n) / max} sx={{ height: 6, borderRadius: 3, minWidth: 80 }} />
  );
  const toggle = (p: string) =>
    setOpen((s) => {
      const n = new Set(s);
      if (n.has(p)) n.delete(p);
      else n.add(p);
      return n;
    });

  return (
    <Box sx={{ display: 'flex', height: '100vh', overflow: 'hidden' }}>
      <SideNav />
      <Box sx={{ flex: 1, overflow: 'auto', p: 4 }}>
        <Stack direction="row" alignItems="center" spacing={2} sx={{ mb: 1 }}>
          <Typography variant="h4" sx={{ fontWeight: 700, flex: 1 }}>
            Web usage
          </Typography>
          <ToggleButtonGroup size="small" exclusive value={view} onChange={(_e, v) => v && setView(v)}>
            <ToggleButton value="pages">By page</ToggleButton>
            <ToggleButton value="features">All controls</ToggleButton>
            <ToggleButton value="unused">Not used yet</ToggleButton>
          </ToggleButtonGroup>
          <Button size="small" onClick={() => refetch()} disabled={isFetching}>
            Refresh
          </Button>
        </Stack>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          Totals since counting began: {totalClicks.toLocaleString()} clicks, {totalOpened.toLocaleString()} page
          opens. Counts reach the server every 30 seconds and when a tab is hidden or closed. Rows, menu options
          and record links are counted by kind, without their contents.
        </Typography>
        {isLoading && <LinearProgress />}
        {!isLoading && rows.length === 0 && (
          <Typography color="text.secondary">Nothing counted yet — use the app for a minute and refresh.</Typography>
        )}

        {view === 'pages' && pages.length > 0 && (
          <Paper variant="outlined">
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Page</TableCell>
                  <TableCell align="right">Opened</TableCell>
                  <TableCell align="right">Clicks</TableCell>
                  <TableCell sx={{ width: '35%' }} />
                </TableRow>
              </TableHead>
              <TableBody>
                {pages.map((p) => (
                  <Fragment key={p.page}>
                    <TableRow hover onClick={() => toggle(p.page)} sx={{ cursor: 'pointer' }}>
                      <TableCell sx={{ fontWeight: 600 }}>
                        <Stack direction="row" alignItems="center" spacing={0.5}>
                          {open.has(p.page) ? <ExpandMore fontSize="small" /> : <ChevronRight fontSize="small" />}
                          <span>/{p.page === 'home' ? '' : p.page}</span>
                        </Stack>
                      </TableCell>
                      <TableCell align="right">{p.opened.toLocaleString()}</TableCell>
                      <TableCell align="right">{p.clicks.toLocaleString()}</TableCell>
                      <TableCell>{bar(p.clicks, maxPage)}</TableCell>
                    </TableRow>
                    {open.has(p.page) &&
                      p.features
                        .sort((a, b) => b.clicks - a.clicks)
                        .map((f) => (
                          <TableRow key={f.feature}>
                            <TableCell sx={{ pl: 6, color: f.clicks ? undefined : 'text.secondary' }} dir="auto">
                              {f.feature}
                              {!f.clicks && <Chip size="small" label="not used yet" sx={{ ml: 1, height: 18 }} />}
                            </TableCell>
                            <TableCell />
                            <TableCell align="right">{f.clicks.toLocaleString()}</TableCell>
                            <TableCell>{bar(f.clicks, p.features[0]?.clicks || 1)}</TableCell>
                          </TableRow>
                        ))}
                  </Fragment>
                ))}
              </TableBody>
            </Table>
          </Paper>
        )}

        {view === 'unused' && !isLoading && (
          <Stack spacing={3}>
            <Box>
              <Typography variant="h6" sx={{ mb: 0.5 }}>
                Pages never opened ({unopened.length})
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
                Click one to try it. Pages your account can’t open are listed too.
              </Typography>
              <Stack direction="row" sx={{ flexWrap: 'wrap', gap: 1 }}>
                {unopened.map(([k, label]) => (
                  <Chip key={k} label={label} component={RouterLink} to={pageHref(k)} clickable variant="outlined" />
                ))}
              </Stack>
            </Box>
            <Box>
              <Typography variant="h6" sx={{ mb: 0.5 }}>
                Controls never clicked
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
                Buttons, tabs and switches that were on a page you opened but haven’t been used. A control
                is listed once it has been shown (counting of these began on 23 Dec 2026), so open a page to
                fill its list.
              </Typography>
              {unclicked.length === 0 && <Typography color="text.secondary">None listed yet.</Typography>}
              <Paper variant="outlined">
                <Table size="small">
                  <TableBody>
                    {unclicked.map(([page, list]) => (
                      <TableRow key={page}>
                        <TableCell sx={{ fontWeight: 600, verticalAlign: 'top', whiteSpace: 'nowrap' }}>
                          <Link component={RouterLink} to={pageHref(page)}>
                            {pageLabel(page)}
                          </Link>
                          <Typography variant="caption" color="text.secondary" component="div">
                            {list.length} unused
                          </Typography>
                        </TableCell>
                        <TableCell>
                          <Stack direction="row" sx={{ flexWrap: 'wrap', gap: 0.5 }}>
                            {list.sort((a, b) => a.localeCompare(b)).map((f) => (
                              <Chip key={f} size="small" label={f} dir="auto" />
                            ))}
                          </Stack>
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Paper>
            </Box>
          </Stack>
        )}

        {view === 'features' && features.length > 0 && (
          <Paper variant="outlined">
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Control</TableCell>
                  <TableCell>Page</TableCell>
                  <TableCell align="right">Clicks</TableCell>
                  <TableCell sx={{ width: '30%' }} />
                </TableRow>
              </TableHead>
              <TableBody>
                {features.map((f) => (
                  <TableRow key={`${f.page}|${f.feature}`}>
                    <TableCell dir="auto">{f.feature}</TableCell>
                    <TableCell sx={{ color: 'text.secondary' }}>/{f.page === 'home' ? '' : f.page}</TableCell>
                    <TableCell align="right">{f.clicks.toLocaleString()}</TableCell>
                    <TableCell>{bar(f.clicks, maxFeature)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Paper>
        )}
      </Box>
    </Box>
  );
}
