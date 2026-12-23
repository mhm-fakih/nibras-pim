import { Fragment, useEffect, useMemo, useRef, useState } from 'react';
import { ReadMark } from './ReadMark';
import { useSearchParams } from 'react-router-dom';
import { linkProps } from '../util/links';
import { useMutation, useQuery, useQueryClient, keepPreviousData } from '@tanstack/react-query';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Checkbox,
  FormControlLabel,
  Chip,
  IconButton,
  InputAdornment,
  List,
  ListItemButton,
  ListItemText,
  MenuItem,
  Pagination,
  Stack,
  TextField,
  Tooltip,
  Typography,
  alpha,
} from '@mui/material';
import Search from '@mui/icons-material/Search';
import Add from '@mui/icons-material/Add';
import Star from '@mui/icons-material/Star';
import StarBorder from '@mui/icons-material/StarBorder';
import Close from '@mui/icons-material/Close';
import {
  batchEdit,
  coverUrl,
  getLookups,
  listEntities,
  getFacets,
  matchContext,
  EntityRecord,
  FieldMatch,
  ListParams,
  Lookup,
  REPORT_KEYS,
  scrapeUrl,
  scrapePasted,
  errorDetail,
  createEntity,
  getSetting,
  setCoverFromUrl,
} from '../api/client';
import DownloadIcon from '@mui/icons-material/CloudDownload';
import LinkIcon from '@mui/icons-material/AddLink';
import ContentPasteIcon from '@mui/icons-material/ContentPaste';
import { DatePicker } from '@mui/x-date-pickers/DatePicker';
import { EntityConfig, MERGEABLE_MODULES } from '../config/entities';
import { activeReportLabel } from '../config/reports';
import { statusStyle } from './statusStyle';
import { dirOf } from '../util/rtl';
import { linksOf } from '../util/pastedLinks';
import { useModules } from '../hooks/useModules';
import { useAuth } from '../hooks/useAuth';
import { useFeature } from '../hooks/useFeature';
import { AuthImage } from './AuthImage';
import { ModuleBar } from './ModuleBar';
import { MergeDialog, MergeDraft } from './MergeDialog';

interface Props {
  config: EntityConfig;
  selectedId: number | null;
  onSelect: (id: number) => void;
  onNew: () => void;
  /**
   * Resources only: fetch a URL server-side and open the New form prefilled from the page.
   * `coverUrl` is the page's main image, still un-fetched — the record has no id yet.
   */
  onScraped?: (
    fields: Record<string, unknown>,
    warnings: string[],
    coverUrl: string,
  ) => void;
  /** Reports the currently-loaded record ids (in order) for keyboard j/k navigation. */
  onItems?: (ids: number[]) => void;
}

const PAGE_SIZE = 25;

/** Modules whose search shows title matches first, while the full-text pass runs. */
const TITLE_FIRST_MODULES = new Set(['resources']);

/** Page sizes offered in the filter bar. */
const PAGE_SIZES = [10, 25, 50, 100, 200];

const PAGE_SIZE_KEY = 'nibras.listPageSize';

/**
 * Priorities offered by the filter, as pseudo-lookups so they can share [FilterSelect].
 *
 * A fixed 0–5 rather than the distinct values in the data: a list whose options changed as you
 * filtered would be unusable, and "no priority" is already a report preset rather than a value.
 */
const PRIORITY_OPTIONS: Lookup[] = [0, 1, 2, 3, 4, 5].map((p) => ({ id: p, name: `P${p}` }));

/** Records per page, remembered across sessions — it's a preference, not a per-visit choice. */
function storedPageSize(): number {
  const saved = Number(localStorage.getItem(PAGE_SIZE_KEY));
  return PAGE_SIZES.includes(saved) ? saved : PAGE_SIZE;
}

/** yyyy-mm-dd in local time. */
function ymd(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(
    d.getDate(),
  ).padStart(2, '0')}`;
}

export function ListPane({ config, selectedId, onSelect, onNew, onScraped, onItems }: Props) {
  const { canWriteContent } = useAuth();
  const qc = useQueryClient();
  const { modules } = useModules();
  const moduleMeta = modules.find((m) => m.moduleKey === config.key);
  const [searchParams, setSearchParams] = useSearchParams();
  const [qInput, setQInput] = useState('');
  const [q, setQ] = useState('');
  const [statusId, setStatusId] = useState<number | ''>('');
  const [activeOnly, setActiveOnly] = useState(Boolean(config.activeOnly));
  const [typeId, setTypeId] = useState<number | ''>('');
  const [contextId, setContextId] = useState<number | ''>('');
  const [priority, setPriority] = useState<number | ''>('');
  const [pageSize, setPageSize] = useState<number>(storedPageSize);
  const [bookmarked, setBookmarked] = useState(false);
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [command, setCommand] = useState('');
  const [batchMsg, setBatchMsg] = useState<string | null>(null);
  const [dragOverId, setDragOverId] = useState<number | null>(null);
  const [mergeDraft, setMergeDraft] = useState<MergeDraft | null>(null);
  // "New from a URL" is folded behind the link button beside New: it's an occasional way in, and a
  // permanently-open URL box above the search box read as though it were part of the search.
  const [fromUrlOpen, setFromUrlOpen] = useState(false);
  // Called unconditionally — `a && useFeature(…)` would skip the hook whenever `a` is false.
  const fromUrlEnabled = useFeature('resourceFromUrl');
  const showFromUrl = canWriteContent && Boolean(onScraped) && fromUrlEnabled;

  // Report presets come from the URL (set by the SideNav reports panel).
  const reportParams = useMemo(() => {
    const p: ListParams = {};
    REPORT_KEYS.forEach((k) => {
      if (searchParams.get(k) === 'true') (p as Record<string, boolean>)[k] = true;
    });
    return p;
  }, [searchParams]);
  const activeReport = activeReportLabel(searchParams);
  const reportKey = searchParams.toString();
  const onDay = searchParams.get('onDay') || undefined;
  // Tasks of one goal: in the URL, so a goal's detail pane can link straight to its tasks.
  const goalParam = Number(searchParams.get('goalId')) || undefined;
  const goalFilter = config.key === 'tasks' ? goalParam : undefined;
  // Tasks grouped under their goal (remembered).
  const [groupByGoal, setGroupByGoal] = useState(() => localStorage.getItem('tasks.groupByGoal') === '1');
  const grouped = config.key === 'tasks' && groupByGoal;

  // Merge a single search param without dropping the others (reports, onDay…).
  const setParam = (key: string, value?: string) =>
    setSearchParams((prev) => {
      const p = new URLSearchParams(prev);
      if (value) p.set(key, value);
      else p.delete(key);
      return p;
    });

  // The search runs on Enter, not as you type: every keystroke used to fire a full search (list,
  // count, facets, match context), and on resources' full text each one takes about a second.
  // Emptying the box clears the search at once.
  const runSearch = () => setQ(qInput.trim());

  useEffect(() => {
    setPage(0);
  }, [config.key, q, statusId, activeOnly, typeId, contextId, priority, bookmarked, pageSize, reportKey, grouped]);

  // Clear selection/feedback when switching entities or report.
  useEffect(() => {
    setSelected(new Set());
    setBatchMsg(null);
  }, [config.key, reportKey]);

  const { data: lookups } = useQuery({
    queryKey: ['lookups', config.key],
    queryFn: () => getLookups(config.key),
  });

  // Only statuses that carry the flag (tasks, planners, goals) get the "Active only" box; ticked,
  // the list and the Status menu both keep to the active statuses.
  const hasActiveFlag = Boolean(lookups?.statuses?.some((s) => s.active !== undefined));
  const statusOptions =
    activeOnly && hasActiveFlag ? lookups?.statuses?.filter((s) => s.active) : lookups?.statuses;

  const filterParams: ListParams = {
    q: q || undefined,
    onDay,
    statusId: statusId === '' ? undefined : statusId,
    activeStatus: activeOnly && hasActiveFlag ? true : undefined,
    typeId: typeId === '' ? undefined : typeId,
    contextId: contextId === '' ? undefined : contextId,
    priority: priority === '' ? undefined : priority,
    bookmarked: bookmarked || undefined,
    goalId: goalFilter,
    ...reportParams,
  };

  const { data: listData, isFetching, isPlaceholderData, isError, error, refetch } = useQuery({
    queryKey: [
      'list',
      config.key,
      { ...filterParams, page, pageSize, grouped },
    ],
    queryFn: () =>
      listEntities(config.key, { ...filterParams, page, size: pageSize, groupBy: grouped ? 'goal' : undefined }),
    placeholderData: keepPreviousData,
  });

  // Resources: a search's full pass also scans descriptions and scanned full text, which takes a
  // while; a title-only pass (last updated first) answers in a fraction of that and is shown until
  // the full results arrive — which start with those same title hits, in the same order.
  const quickPass = TITLE_FIRST_MODULES.has(config.key) && q.length > 0 && page === 0;
  const { data: titleData } = useQuery({
    queryKey: ['list-title', config.key, { ...filterParams, pageSize }],
    queryFn: () => listEntities(config.key, { ...filterParams, page: 0, size: pageSize, titleOnly: true }),
    enabled: quickPass,
  });
  const showingQuick = quickPass && isPlaceholderData && titleData != null;
  const data = showingQuick ? titleData : listData;

  // How many records each menu option would show, under the same filters as the list. While a
  // search's results are still loading it waits, rather than adding four more full scans to it.
  const { data: facets } = useQuery({
    queryKey: ['facets', config.key, filterParams],
    queryFn: () => getFacets(config.key, filterParams),
    placeholderData: keepPreviousData,
    enabled: !(q.length > 0 && isPlaceholderData),
  });

  const items = data?.content ?? [];

  // Where the query appears inside each listed record. Runs only while searching, and only for the
  // ids on screen — a page of context, not a second search.
  const ids = items.map((it) => it.id);
  const { data: context } = useQuery({
    queryKey: ['match-context', config.key, q, ids],
    queryFn: () => matchContext(config.key, q, ids),
    enabled: q.length > 0 && ids.length > 0,
    placeholderData: keepPreviousData,
  });

  // Report loaded ids to the shell for keyboard (j/k) navigation.
  useEffect(() => {
    onItems?.(items.map((it) => it.id));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [data]);

  const batch = useMutation({
    mutationFn: () => batchEdit(config.key, [...selected], command.trim()),
    onSuccess: (res) => {
      setBatchMsg(`Updated ${res.updated} record(s): ${res.fields.join(', ')}`);
      setSelected(new Set());
      setCommand('');
      qc.invalidateQueries({ queryKey: ['list', config.key] });
    },
    onError: (e: unknown) => setBatchMsg(errorDetail(e, 'Batch edit failed.')),
  });

  const toggle = (id: number) =>
    setSelected((s) => {
      const n = new Set(s);
      n.has(id) ? n.delete(id) : n.add(id);
      return n;
    });
  const allOnPage = items.length > 0 && items.every((it) => selected.has(it.id));
  const toggleAll = () =>
    setSelected((s) => {
      const n = new Set(s);
      if (allOnPage) items.forEach((it) => n.delete(it.id));
      else items.forEach((it) => n.add(it.id));
      return n;
    });

  return (
    <Box sx={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      <Box sx={{ p: 1.5, borderBottom: 1, borderColor: 'divider' }}>
        <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
          <Checkbox
            size="small"
            sx={{ p: 0.5 }}
            checked={allOnPage}
            indeterminate={!allOnPage && items.some((it) => selected.has(it.id))}
            onChange={toggleAll}
          />
          <Typography variant="subtitle1" sx={{ fontWeight: 700, flex: 1 }}>
            {config.label}
          </Typography>
          {canWriteContent && (
            <Button size="small" variant="contained" startIcon={<Add />} onClick={onNew}>
              New
            </Button>
          )}
          {showFromUrl && (
            <Tooltip title={`New ${config.label.toLowerCase().replace(/s$/, '')} from a URL`}>
              <IconButton
                size="small"
                color={fromUrlOpen ? 'primary' : 'default'}
                onClick={() => setFromUrlOpen((o) => !o)}
                aria-label="New from a URL"
                aria-expanded={fromUrlOpen}
              >
                <LinkIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          )}
        </Stack>
        {showFromUrl && fromUrlOpen && (
          <ScrapeFromUrl
            // The panel STAYS open after a fetch. Closing it was the obvious thing and it was
            // wrong: building resources from links is done in runs, and having the control fold
            // itself away after each one meant re-opening it for every URL. It closes when asked
            // to — the X, or Escape — and not otherwise.
            onScraped={(fields, warnings, cover) => onScraped!(fields, warnings, cover)}
            onCancel={() => setFromUrlOpen(false)}
          />
        )}
        <TextField
          fullWidth
          size="small"
          placeholder={`Search ${config.label.toLowerCase()}…`}
          value={qInput}
          onChange={(e) => {
            setQInput(e.target.value);
            if (!e.target.value.trim()) setQ('');
          }}
          onKeyDown={(e) => {
            if (e.key === 'Enter') runSearch();
          }}
          helperText={
            qInput.trim() && qInput.trim() !== q
              ? 'Press Enter to search'
              : showingQuick
                ? 'Title matches — searching descriptions and full text…'
                : undefined
          }
          InputProps={{
            startAdornment: (
              <InputAdornment position="start">
                <Search fontSize="small" />
              </InputAdornment>
            ),
          }}
        />
        <Stack direction="row" spacing={1} sx={{ mt: 1 }} flexWrap="wrap" useFlexGap>
          {config.hasStatus && hasActiveFlag && (
            <Tooltip title="Only open tasks: statuses marked active, and tasks with no status">
              <FormControlLabel
                sx={{ mr: 0 }}
                control={
                  <Checkbox
                    size="small"
                    checked={activeOnly}
                    onChange={(e) => {
                      setActiveOnly(e.target.checked);
                      // A closed status picked before ticking the box would match nothing.
                      const picked = lookups?.statuses?.find((s) => s.id === statusId);
                      if (e.target.checked && picked && !picked.active) setStatusId('');
                    }}
                  />
                }
                label="Active only"
              />
            </Tooltip>
          )}
          {config.key === 'tasks' && (
            <Tooltip title="Overdue tasks: bookmarked, with an active status (or none), and the due date passed — the same as Reports → Overdue, the dashboard count and the notifications">
              <FormControlLabel
                sx={{ mr: 0 }}
                control={
                  <Checkbox
                    size="small"
                    checked={searchParams.get('overdue') === 'true'}
                    onChange={(e) => setParam('overdue', e.target.checked ? 'true' : undefined)}
                  />
                }
                label="Overdue"
              />
            </Tooltip>
          )}
          {config.hasStatus && (
            <FilterSelect
              label="Status"
              value={statusId}
              options={statusOptions}
              counts={facets?.statuses}
              onChange={setStatusId}
            />
          )}
          {config.hasType && (
            <FilterSelect
              label="Type"
              value={typeId}
              options={lookups?.types}
              counts={facets?.types}
              onChange={setTypeId}
            />
          )}
          {lookups?.contexts && (
            <FilterSelect
              label="Context"
              value={contextId}
              options={lookups.contexts}
              counts={facets?.contexts}
              onChange={setContextId}
            />
          )}
          {config.key === 'tasks' && lookups?.linkedGoals && (
            <FilterSelect
              label="Goal"
              value={goalFilter ?? ''}
              options={lookups.linkedGoals}
              counts={facets?.goals}
              onChange={(v) => setParam('goalId', v === '' ? undefined : String(v))}
            />
          )}
          {config.key === 'tasks' && (
            <FormControlLabel
              sx={{ mr: 0 }}
              control={
                <Checkbox
                  size="small"
                  checked={groupByGoal}
                  onChange={(e) => {
                    setGroupByGoal(e.target.checked);
                    localStorage.setItem('tasks.groupByGoal', e.target.checked ? '1' : '0');
                  }}
                />
              }
              label="Group by goal"
            />
          )}
          <FilterSelect
            label="Priority"
            value={priority}
            options={PRIORITY_OPTIONS}
            counts={facets?.priorities}
            onChange={setPriority}
          />
          <Tooltip title="Bookmarked only">
            <IconButton size="small" onClick={() => setBookmarked((b) => !b)} color="primary">
              {bookmarked ? <Star fontSize="small" /> : <StarBorder fontSize="small" />}
            </IconButton>
          </Tooltip>
          <DatePicker
            label="On day"
            value={onDay ? new Date(`${onDay}T00:00:00`) : null}
            onChange={(d) => setParam('onDay', d ? ymd(d as Date) : undefined)}
            slotProps={{
              textField: { size: 'small', sx: { width: 160 } },
              field: { clearable: true },
            }}
          />
        </Stack>
        <Stack direction="row" spacing={1} sx={{ mt: 1 }} flexWrap="wrap" useFlexGap>
          {onDay && (
            <Chip
              size="small"
              color="secondary"
              label={`📅 ${onDay}`}
              onDelete={() => setParam('onDay')}
              deleteIcon={<Close />}
            />
          )}
          {activeReport && (
            <Chip
              size="small"
              color="info"
              label={`Report: ${activeReport}`}
              onDelete={() => setSearchParams({})}
              deleteIcon={<Close />}
            />
          )}
        </Stack>
      </Box>

      {/* Batch command bar (advanced) */}
      {selected.size > 0 && (
        <Box sx={{ p: 1, bgcolor: '#eef6ff', borderBottom: 1, borderColor: 'divider' }}>
          <Stack direction="row" spacing={1} alignItems="center">
            <Typography variant="caption" sx={{ fontWeight: 700, whiteSpace: 'nowrap' }}>
              {selected.size} selected
            </Typography>
            <TextField
              size="small"
              fullWidth
              placeholder="cmd: p3 #art ?done @Z * *- ! !-  =code"
              value={command}
              onChange={(e) => setCommand(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && command.trim() && batch.mutate()}
              inputProps={{ style: { fontFamily: 'monospace', fontSize: 13 } }}
            />
            <Button
              size="small"
              variant="contained"
              disabled={!command.trim() || batch.isPending}
              onClick={() => batch.mutate()}
            >
              Apply
            </Button>
            <Button size="small" onClick={() => setSelected(new Set())}>
              Clear
            </Button>
          </Stack>
        </Box>
      )}
      {batchMsg && (
        <Alert severity="info" onClose={() => setBatchMsg(null)} sx={{ borderRadius: 0, py: 0 }}>
          {batchMsg}
        </Alert>
      )}

      <Box sx={{ flex: 1, overflow: 'auto' }}>
        <List dense disablePadding>
          {items.map((it: EntityRecord, i: number) => {
            // Right-align (rtl) Arabic/Hebrew titles based on the text itself, not the language field.
            const rtl = dirOf(it.displayTitle) === 'rtl';
            // Grouped by goal: a heading wherever the goal changes (the server orders by goal).
            const newGroup = grouped && (i === 0 || items[i - 1].goal?.id !== it.goal?.id);
            return (
            <Fragment key={it.id}>
            {newGroup && <GoalGroupHeading goal={it.goal} />}
            <ListItemButton
              key={it.id}
              divider
              selected={it.id === selectedId}
              {...linkProps(`/${config.key}?select=${it.id}`, () => onSelect(it.id))}
              draggable={canWriteContent && MERGEABLE_MODULES.has(config.key)}
              onDragStart={(e) => {
                e.dataTransfer.setData('text/plain', String(it.id));
                e.dataTransfer.effectAllowed = 'move';
              }}
              onDragOver={(e) => {
                if (canWriteContent && MERGEABLE_MODULES.has(config.key)) {
                  e.preventDefault();
                  setDragOverId(it.id);
                }
              }}
              onDragLeave={() => setDragOverId((cur) => (cur === it.id ? null : cur))}
              onDrop={(e) => {
                e.preventDefault();
                setDragOverId(null);
                const draggedId = Number(e.dataTransfer.getData('text/plain'));
                if (draggedId && draggedId !== it.id) {
                  const dragged = items.find((x) => x.id === draggedId);
                  setMergeDraft({
                    module: config.key,
                    moduleLabel: config.label,
                    primaryId: it.id,
                    primaryTitle: it.displayTitle,
                    secondaryId: draggedId,
                    secondaryTitle: dragged?.displayTitle ?? '',
                  });
                }
              }}
              sx={dragOverId === it.id ? { bgcolor: 'action.hover', outline: 2, outlineColor: 'primary.main', outlineOffset: -2 } : undefined}
            >
              <ModuleBar code={moduleMeta?.code} color={moduleMeta?.color} title={config.label} />
              <Checkbox
                size="small"
                sx={{ p: 0.5, mr: 0.5 }}
                checked={selected.has(it.id)}
                onClick={(e) => e.stopPropagation()}
                onChange={() => toggle(it.id)}
              />
              {it.hasCover && <Cover module={config.key} id={it.id} />}
              <ListItemText
                primaryTypographyProps={{
                  dir: rtl ? 'rtl' : 'ltr',
                  align: rtl ? 'right' : 'left',
                  noWrap: true,
                  fontWeight: it.id === selectedId ? 700 : 500,
                }}
                primary={
                  <>
                    {it.bookmarked ? '★ ' : ''}
                    {it.displayTitle || '(untitled)'}
                  </>
                }
                secondaryTypographyProps={{ component: 'span' }}
                secondary={
                  <>
                    <Stack component="span" direction="row" spacing={1} alignItems="center" sx={{ mt: 0.5 }}>
                    <Typography component="span" variant="caption" color="text.secondary">
                      {formatDate(it.dateCreated)}
                    </Typography>
                    {/* The record's own short code. Contacts carry one and have no status or type
                        chips to fill this line, so without it the row is a name and a date. */}
                    {it.code && (
                      <Chip
                        component="span"
                        size="small"
                        label={it.code}
                        variant="outlined"
                        sx={{ height: 18, fontSize: 11 }}
                      />
                    )}
                    {/* Contacts: how much is still open with this person. Shown even at zero —
                        "nothing outstanding" is the answer you came for as often as a number is. */}
                    {typeof it.openTasks === 'number' && (
                      <Chip
                        component="span"
                        size="small"
                        label={`${it.openTasks} open`}
                        color={it.openTasks > 0 ? 'primary' : 'default'}
                        variant={it.openTasks > 0 ? 'filled' : 'outlined'}
                        sx={{ height: 18, fontSize: 11 }}
                      />
                    )}
                    {/* The resource a note is about. Shown only when set, and outlined rather than
                        filled: it is context for the row, not a status to scan for. */}
                    {it.book && (
                      <Chip
                        component="span"
                        size="small"
                        /* Some legacy books have neither title nor author, so feedTitle() is null.
                           The id is a worse label than a name and a far better one than blank. */
                        label={it.book.name || `#${it.book.id}`}
                        variant="outlined"
                        sx={{ height: 18, fontSize: 11, maxWidth: 220 }}
                      />
                    )}
                    {/* Tasks: the goal this task serves. Hidden while grouped — the heading says it. */}
                    {config.key === 'tasks' && it.goal && !grouped && (
                      <Chip
                        component="span"
                        size="small"
                        label={`🎯 ${it.goal.name || `#${it.goal.id}`}`}
                        variant="outlined"
                        color="secondary"
                        sx={{ height: 18, fontSize: 11, maxWidth: 220 }}
                      />
                    )}
                    {/* Goals: how many tasks are linked to it, open first. */}
                    {config.key === 'goals' && typeof it.taskCount === 'number' && it.taskCount > 0 && (
                      <Chip
                        component="span"
                        size="small"
                        label={`${it.openTaskCount ?? 0}/${it.taskCount} task${it.taskCount === 1 ? '' : 's'} open`}
                        color={(it.openTaskCount ?? 0) > 0 ? 'primary' : 'default'}
                        variant={(it.openTaskCount ?? 0) > 0 ? 'filled' : 'outlined'}
                        sx={{ height: 18, fontSize: 11 }}
                      />
                    )}
                    <ReadMark record={it} size={14} />
                    {it.status && (
                      <Chip
                        component="span"
                        size="small"
                        label={it.status.name}
                        sx={{ height: 18, fontSize: 11, ...statusStyle(it.status) }}
                      />
                    )}
                    {it.type && (
                      <Chip
                        component="span"
                        size="small"
                        label={it.type.name}
                        sx={{ height: 18, fontSize: 11, ...statusStyle(it.type) }}
                      />
                    )}
                    {/* Only the shared tag list — courses have a free-text field of the same name. */}
                    {(Array.isArray(it.tags) ? it.tags : []).slice(0, 3).map((t) => (
                      <Chip
                        component="span"
                        key={t.id}
                        size="small"
                        variant="outlined"
                        label={`#${t.name}`}
                        sx={{ height: 18, fontSize: 10 }}
                      />
                    ))}
                    </Stack>
                    <MatchContext matches={context?.[it.id]} term={q} />
                  </>
                }
              />
            </ListItemButton>
            </Fragment>
            );
          })}
          {items.length === 0 && isError && (
            <Box sx={{ p: 3 }}>
              <Alert
                severity="error"
                action={
                  <Button color="inherit" size="small" onClick={() => refetch()}>
                    Retry
                  </Button>
                }
              >
                {errorDetail(error, `Couldn't load ${config.label.toLowerCase()}.`)}
              </Alert>
            </Box>
          )}
          {items.length === 0 && !isError && (
            <Typography sx={{ p: 3, color: 'text.secondary' }}>
              {isFetching ? 'Loading…' : 'No records.'}
            </Typography>
          )}
        </List>
      </Box>

      <Box
        sx={{
          borderTop: 1,
          borderColor: 'divider',
          p: 1,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
        }}
      >
        <Stack direction="row" alignItems="center" spacing={1}>
          <Typography variant="caption" color="text.secondary">
            {showingQuick ? `${data?.totalElements ?? 0} in titles…` : `${data?.totalElements ?? 0} items`}
          </Typography>
          {/* Beside the count, small: on the filter rows it took a row of its own in most modules.
              Remembered for next time. */}
          <Tooltip title="Per page">
            <TextField
              select
              variant="standard"
              size="small"
              value={pageSize}
              onChange={(e) => {
                const next = Number(e.target.value);
                setPageSize(next);
                localStorage.setItem(PAGE_SIZE_KEY, String(next));
              }}
              InputProps={{ disableUnderline: true }}
              SelectProps={{ renderValue: (v) => `${v} / page` }}
              sx={{ '& .MuiSelect-select': { fontSize: 12, color: 'text.secondary', py: 0 } }}
            >
              {PAGE_SIZES.map((n) => (
                <MenuItem key={n} value={n} dense>
                  {n}
                </MenuItem>
              ))}
            </TextField>
          </Tooltip>
        </Stack>
        <Pagination
          size="small"
          count={data?.totalPages ?? 1}
          page={page + 1}
          onChange={(_, p) => setPage(p - 1)}
          siblingCount={0}
        />
      </Box>

      <MergeDialog
        draft={mergeDraft}
        onSwap={() =>
          setMergeDraft((d) =>
            d
              ? {
                  ...d,
                  primaryId: d.secondaryId,
                  primaryTitle: d.secondaryTitle,
                  secondaryId: d.primaryId,
                  secondaryTitle: d.primaryTitle,
                }
              : d,
          )
        }
        onCancel={() => setMergeDraft(null)}
        onMerged={(survivorId) => {
          setMergeDraft(null);
          onSelect(survivorId);
        }}
      />
    </Box>
  );
}

/** Cover thumbnail that self-hides when the record has no cover image. */
function Cover({ module, id }: { module: string; id: number }) {
  return (
    <AuthImage
      url={coverUrl(module, id)}
      sx={{ width: 32, height: 32, objectFit: 'cover', borderRadius: 0.5, mr: 1, flexShrink: 0 }}
    />
  );
}

/** Human name for a record field, for the "where it matched" label. */
const FIELD_LABEL: Record<string, string> = {
  summary: 'Summary',
  name: 'Name',
  title: 'Title',
  author: 'Author',
  description: 'Description',
  shortDescription: 'Short description',
  fullText: 'Full text',
  highlights: 'Highlights',
  notes: 'Notes',
};

/**
 * Where the search term was found, under the record it was found in.
 *
 * The title alone answers "what matched" but not "why", and for a resource the answer is usually
 * buried in a field the list never shows — a scanned book's full text, a note from months ago. The
 * term itself is marked in each excerpt so the eye lands on it without reading the sentence.
 */
function MatchContext({ matches, term }: { matches?: FieldMatch[]; term: string }) {
  if (!matches || matches.length === 0) return null;
  return (
    <Box component="span" sx={{ display: 'block', mt: 0.25 }}>
      {matches.slice(0, 3).map((m) => (
        <Typography
          component="span"
          key={m.field}
          variant="caption"
          color="text.secondary"
          sx={{ display: 'block', whiteSpace: 'normal', lineHeight: 1.35 }}
        >
          <Box component="span" sx={{ fontWeight: 700, mr: 0.5 }}>
            {FIELD_LABEL[m.field] ?? m.field}:
          </Box>
          <MarkedText text={m.snippet} term={term} />
        </Typography>
      ))}
    </Box>
  );
}

/** The snippet with every occurrence of `term` emboldened. Case-insensitive, literal (not a regex). */
function MarkedText({ text, term }: { text: string; term: string }) {
  const needle = term.trim().toLowerCase();
  if (!needle) return <>{text}</>;
  const parts: React.ReactNode[] = [];
  let from = 0;
  for (;;) {
    const at = text.toLowerCase().indexOf(needle, from);
    if (at < 0) break;
    if (at > from) parts.push(text.slice(from, at));
    parts.push(
      <Box component="span" key={at} sx={{ fontWeight: 700, color: 'text.primary' }}>
        {text.slice(at, at + needle.length)}
      </Box>,
    );
    from = at + needle.length;
  }
  parts.push(text.slice(from));
  return <>{parts}</>;
}

/** The heading over one goal's tasks in the grouped task list. */
function GoalGroupHeading({ goal }: { goal?: { id: number; name?: string | null } }) {
  const name = goal ? goal.name || `#${goal.id}` : 'No goal';
  const rtl = dirOf(name) === 'rtl';
  return (
    <Box
      sx={{
        px: 1.5,
        py: 0.5,
        bgcolor: 'action.selected',
        position: 'sticky',
        top: 0,
        zIndex: 1,
        borderBottom: 1,
        borderColor: 'divider',
      }}
    >
      <Typography
        variant="caption"
        dir={rtl ? 'rtl' : 'ltr'}
        sx={{ display: 'block', fontWeight: 700, textAlign: rtl ? 'right' : 'left', color: goal ? 'text.primary' : 'text.secondary' }}
        noWrap
      >
        {goal ? `🎯 ${name}` : name}
      </Typography>
    </Box>
  );
}

function FilterSelect({
  label,
  value,
  options,
  counts,
  onChange,
}: {
  label: string;
  value: number | '';
  options?: Lookup[];
  /** Records per option id under the other filters; omitted while they load. */
  counts?: Record<string, number>;
  onChange: (v: number | '') => void;
}) {
  const total = counts ? Object.values(counts).reduce((a, b) => a + b, 0) : undefined;
  const count = (n?: number) =>
    counts && (
      <Typography component="span" variant="caption" color="text.secondary" sx={{ ml: 'auto', pl: 2, minWidth: 40, textAlign: 'right' }}>
        {(n ?? 0).toLocaleString()}
      </Typography>
    );
  return (
    <TextField
      select
      size="small"
      label={label}
      value={value}
      onChange={(e) => onChange(e.target.value === '' ? '' : Number(e.target.value))}
      // The field shows the option's name only; its count belongs to the open menu.
      SelectProps={{ renderValue: (v) => options?.find((o) => o.id === v)?.name ?? '' }}
      sx={{ minWidth: 130 }}
    >
      <MenuItem value="" sx={{ display: 'flex' }}>
        <em>Any</em>
        {count(total)}
      </MenuItem>
      {(options ?? []).map((o) => (
        <MenuItem key={o.id} value={o.id} sx={{ display: 'flex' }}>
          {/* Arabic names right-aligned against their count, English ones left. */}
          <Box
            component="span"
            dir={dirOf(o.name)}
            sx={{ flex: 1, textAlign: dirOf(o.name) === 'rtl' ? 'right' : 'left' }}
          >
            {o.name}
          </Box>
          {count(counts?.[String(o.id)])}
        </MenuItem>
      ))}
    </TextField>
  );
}

function formatDate(iso: string): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString();
}

type LinkState = { url: string; state: 'waiting' | 'working' | 'saved' | 'bare' | 'failed'; note?: string; id?: number };

/**
 * URL → prefilled New-resource form. Revealed by the link button beside New, not always on screen.
 *
 * The fetch happens on the SERVER: a browser cannot read an arbitrary cross-origin page, so this
 * could not be done client-side even in principle. What comes back is a best-effort guess at each
 * field — it opens the ordinary create form for review rather than saving anything, because
 * extraction from someone else's markup is never reliable enough to write straight to a record.
 *
 * Several links pasted at once (one per line) are a different job: a reading list to file, not
 * one page to catalogue. Opening a form per link would make it a chore, so they are saved
 * straight away — each with what its page gave, the type chosen here and, if asked, the star —
 * one after another, with a line per link saying how it went. A page that cannot be read still
 * becomes a resource (its link as the title): the link was worth keeping, or it wasn't pasted.
 */
function ScrapeFromUrl({
  onScraped,
  onCancel,
}: {
  onScraped: (fields: Record<string, unknown>, warnings: string[], coverUrl: string) => void;
  onCancel: () => void;
}) {
  const qc = useQueryClient();
  const [url, setUrl] = useState('');
  const [error, setError] = useState<string | null>(null);
  const links = useMemo(() => linksOf(url), [url]);
  const many = links.length > 1;
  const [typeId, setTypeId] = useState<number | ''>('');
  const [star, setStar] = useState(false);
  const [run, setRun] = useState<LinkState[] | null>(null);
  const running = Boolean(run?.some((r) => r.state === 'waiting' || r.state === 'working'));

  const { data: lookups } = useQuery({
    queryKey: ['lookups', 'resources'],
    queryFn: () => getLookups('resources'),
    enabled: many,
  });
  // The admin's default type, shown chosen — the same one a single link's form starts with.
  const { data: defaultType } = useQuery({
    queryKey: ['setting', 'lookup.default.resource_type'],
    queryFn: () => getSetting('lookup.default.resource_type').catch(() => ''),
    enabled: many,
  });
  const [typeTouched, setTypeTouched] = useState(false);
  useEffect(() => {
    if (!typeTouched && defaultType && Number(defaultType)) setTypeId(Number(defaultType));
  }, [defaultType, typeTouched]);

  // "Paste page instead": for a site that refuses the server's fetch, the page as the user's own
  // browser shows it — pasted (the clipboard's HTML, else its text) or a saved .html file.
  const [pasting, setPasting] = useState(false);
  const pasteRef = useRef<HTMLTextAreaElement>(null);
  useEffect(() => {
    if (pasting) pasteRef.current?.focus();
  }, [pasting]);
  const scrape = useMutation({
    mutationFn: (page?: { html?: string; text?: string }) =>
      page ? scrapePasted(url.trim(), page) : scrapeUrl(url.trim()),
    onSuccess: (s) => {
      setError(null);
      setPasting(false);
      setUrl('');
      onScraped(
        {
          url: s.url,
          title: s.title,
          author: s.author,
          publisher: s.publisher,
          shortDescription: s.shortDescription,
          resourceYear: s.resourceYear,
          fullText: s.fullText,
        },
        s.warnings ?? [],
        // Kept out of the field set above: it isn't a Resource field, it's a file to fetch once
        // the record has an id to hang it on.
        s.imageUrl ?? '',
      );
    },
    // The backend's rejections are all written for a person — a bad URL, a private address, a
    // dead page — so show its words. And when there IS no answer, say THAT rather than blaming the
    // URL: a backend that is down used to be reported as "Could not fetch that page."
    onError: (e: unknown) => setError(errorDetail(e, 'Could not fetch that page.')),
  });

  /** Save every pasted link as a resource, one at a time (each a page fetch on the server). */
  const addAll = async () => {
    const list = links;
    const states: LinkState[] = list.map((u) => ({ url: u, state: 'waiting' }));
    setRun([...states]);
    const set = (i: number, st: Partial<LinkState>) => {
      states[i] = { ...states[i], ...st };
      setRun([...states]);
    };
    for (let i = 0; i < list.length; i++) {
      set(i, { state: 'working' });
      const base = { typeId: typeId === '' ? null : typeId, bookmarked: star, url: list[i] };
      let fields: Record<string, unknown> = { title: list[i] };
      let image = '';
      let note: string | undefined;
      try {
        const s = await scrapeUrl(list[i]);
        fields = {
          title: s.title || list[i],
          author: s.author,
          publisher: s.publisher,
          shortDescription: s.shortDescription,
          resourceYear: s.resourceYear,
          fullText: s.fullText,
        };
        if (s.url) base.url = s.url;
        image = s.imageUrl ?? '';
      } catch (e) {
        note = errorDetail(e, 'Could not fetch that page.');
      }
      try {
        const rec = await createEntity('resources', { ...fields, ...base });
        set(i, { state: note ? 'bare' : 'saved', note, id: rec.id as number });
        // The picture can only follow the record; it adds or it doesn't, and the run goes on.
        if (image && rec.id) setCoverFromUrl('resources', rec.id as number, image).catch(() => undefined);
      } catch (e) {
        set(i, { state: 'failed', note: errorDetail(e, 'Could not save it.') });
      }
    }
    // What was saved leaves the box; what failed stays there to try again.
    const failed = new Set(states.filter((r) => r.state === 'failed').map((r) => r.url));
    setUrl(list.filter((u) => failed.has(u)).join('\n'));
    qc.invalidateQueries({ queryKey: ['list', 'resources'] });
  };

  const go = () => {
    if (running || scrape.isPending) return;
    if (many) void addAll();
    else if (url.trim()) {
      setRun(null);
      scrape.mutate(undefined);
    }
  };

  const onPastePage = (e: React.ClipboardEvent) => {
    e.preventDefault();
    const html = e.clipboardData.getData('text/html');
    const text = e.clipboardData.getData('text/plain');
    if (html.trim()) scrape.mutate({ html });
    else if (text.trim()) scrape.mutate({ text });
    else setError('The clipboard had no page in it — copy the page (Ctrl+A, Ctrl+C) and paste again.');
  };
  const onPageFile = (file: File | undefined) => {
    if (!file) return;
    file.text().then(
      (content) => scrape.mutate(/\.html?$/i.test(file.name) || /<html|<body|<head/i.test(content) ? { html: content } : { text: content }),
      () => setError('Could not read that file.'),
    );
  };

  const types = lookups?.types ?? [];

  return (
    // Its own tinted, bordered panel. Unstyled it sat directly above the search field as another
    // bare row of the same shape, and the two were told apart only by their placeholder text —
    // which is a poor way to know which box you are typing into.
    <Box
      sx={(theme) => ({
        mb: 1,
        p: 1,
        borderRadius: 1,
        border: 1,
        borderColor: alpha(theme.palette.primary.main, 0.35),
        bgcolor: alpha(theme.palette.primary.main, 0.06),
      })}
    >
      <Stack direction="row" spacing={1} alignItems="flex-start">
        <TextField
          size="small"
          fullWidth
          autoFocus
          multiline
          maxRows={8}
          placeholder="Paste a URL to build a resource from it — or several, one per line…"
          value={url}
          onChange={(e) => setUrl(e.target.value)}
          // Enter fetches (Shift+Enter starts a new line); Escape backs out of a control that was
          // opened on purpose, so it should close it.
          onKeyDown={(e) => {
            if (e.key === 'Enter' && !e.shiftKey) {
              e.preventDefault();
              go();
            }
            if (e.key === 'Escape') onCancel();
          }}
          error={Boolean(error)}
          helperText={error ?? (many ? `${links.length} links — each saved as a resource` : undefined)}
          disabled={scrape.isPending || running}
        />
        {!many && (
          <Button
            size="small"
            variant="outlined"
            onClick={go}
            disabled={!url.trim() || scrape.isPending}
            startIcon={scrape.isPending ? <CircularProgress size={14} /> : <DownloadIcon />}
            sx={{ mt: 0.25, flexShrink: 0 }}
          >
            {scrape.isPending ? 'Fetching…' : 'Fetch'}
          </Button>
        )}
        <Tooltip title="Cancel">
          <IconButton size="small" onClick={onCancel} sx={{ mt: 0.25 }} aria-label="Cancel">
            <Close fontSize="small" />
          </IconButton>
        </Tooltip>
      </Stack>
      {!many && !pasting && (
        <Button
          size="small"
          startIcon={<ContentPasteIcon fontSize="small" />}
          onClick={() => setPasting(true)}
          disabled={scrape.isPending}
          sx={{ mt: 0.5, textTransform: 'none' }}
        >
          {error ? 'The site refused? Paste the page instead' : 'Paste page instead'}
        </Button>
      )}
      {!many && pasting && (
        <Box sx={{ mt: 1 }}>
          <Typography variant="body2" component="ol" sx={{ m: 0, pl: 2.5, '& li': { mb: 0.25 } }}>
            <li>
              In another browser tab, open the article.
            </li>
            <li>
              In that tab press <b>Ctrl+A</b> (select all), then <b>Ctrl+C</b> (copy).
            </li>
            <li>
              Come back here and press <b>Ctrl+V</b> in the box below.
            </li>
          </Typography>
          <TextField
            inputRef={pasteRef}
            fullWidth
            multiline
            minRows={3}
            size="small"
            placeholder="Paste the page here (Ctrl+V)"
            value=""
            onPaste={onPastePage}
            // Only a paste counts: the box holds nothing typed, so a stray key can't send half a page.
            onChange={() => undefined}
            onKeyDown={(e) => {
              if (e.key === 'Escape') setPasting(false);
            }}
            disabled={scrape.isPending}
            helperText={scrape.isPending ? 'Reading the page…' : undefined}
            sx={(theme) => ({
              mt: 1,
              '& .MuiOutlinedInput-root': { bgcolor: theme.palette.background.paper },
            })}
          />
          <Typography variant="caption" color="text.secondary" component="div" sx={{ mt: 0.75 }}>
            Or save the article in that tab (Ctrl+S, “Web page, HTML only”) and{' '}
            <Button component="label" size="small" sx={{ textTransform: 'none', p: 0, minWidth: 0, verticalAlign: 'baseline', fontSize: 'inherit' }}>
              choose the saved file
              <input
                hidden
                type="file"
                accept=".html,.htm,.txt,text/html,text/plain"
                onChange={(e) => {
                  onPageFile(e.target.files?.[0]);
                  e.target.value = '';
                }}
              />
            </Button>
            {' '}— it usually fills in more (summary, year, cover).
          </Typography>
          <Typography variant="caption" color="text.secondary" component="div" sx={{ mt: 0.5 }}>
            {url.trim()
              ? 'The link in the top box becomes the resource’s URL. Nothing is fetched from the site.'
              : 'Also put the article’s link in the top box (a saved file usually has it; a copied page doesn’t). Nothing is fetched from the site.'}
          </Typography>
          <Button size="small" onClick={() => setPasting(false)} sx={{ mt: 0.5, textTransform: 'none' }}>
            Cancel
          </Button>
        </Box>
      )}
      {many && (
        <Stack direction="row" spacing={1} alignItems="center" sx={{ mt: 1, flexWrap: 'wrap', rowGap: 1 }}>
          <TextField
            select
            size="small"
            label="Type"
            value={typeId}
            onChange={(e) => {
              setTypeTouched(true);
              setTypeId(e.target.value === '' ? '' : Number(e.target.value));
            }}
            sx={{ minWidth: 180, flex: 1 }}
            disabled={running}
          >
            <MenuItem value="">
              <em>None</em>
            </MenuItem>
            {types.map((o) => (
              <MenuItem key={o.id} value={o.id}>
                {o.code && o.name ? `${o.code} — ${o.name}` : o.name ?? o.code ?? ''}
              </MenuItem>
            ))}
          </TextField>
          <Tooltip title={star ? 'Saved bookmarked (starred)' : 'Bookmark them all (star)'}>
            <IconButton
              size="small"
              color={star ? 'primary' : 'default'}
              onClick={() => setStar((v) => !v)}
              aria-label="Bookmark them"
              aria-pressed={star}
              disabled={running}
            >
              {star ? <Star fontSize="small" /> : <StarBorder fontSize="small" />}
            </IconButton>
          </Tooltip>
          <Button
            size="small"
            variant="contained"
            onClick={go}
            disabled={running}
            startIcon={running ? <CircularProgress size={14} color="inherit" /> : <Add />}
          >
            {running ? 'Adding…' : `Add ${links.length}`}
          </Button>
        </Stack>
      )}
      {run && (
        <Box sx={{ mt: 1 }}>
          {run.map((r) => (
            <Typography
              key={r.url}
              variant="caption"
              component="div"
              noWrap
              title={r.note ? `${r.url}\n${r.note}` : r.url}
              color={r.state === 'failed' ? 'error' : r.state === 'bare' ? 'warning.main' : 'text.secondary'}
            >
              {{ waiting: '·', working: '…', saved: '✓', bare: '✓', failed: '✗' }[r.state]}{' '}
              {r.url}
              {r.state === 'bare' ? ' — saved with only its link (page not read)' : ''}
              {r.state === 'failed' ? ` — ${r.note}` : ''}
            </Typography>
          ))}
          {!running && (
            <Typography variant="caption" color="text.secondary">
              {run.filter((r) => r.state === 'saved' || r.state === 'bare').length} of {run.length} added
              {' · '}
              <Box component="span" sx={{ cursor: 'pointer', textDecoration: 'underline' }} onClick={() => setRun(null)}>
                clear
              </Box>
            </Typography>
          )}
        </Box>
      )}
    </Box>
  );
}
