import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient, keepPreviousData } from '@tanstack/react-query';
import {
  Alert,
  Box,
  Button,
  Chip,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  List,
  ListItemButton,
  ListItemText,
  MenuItem,
  Paper,
  Stack,
  Tab,
  Tabs,
  TextField,
  Typography,
} from '@mui/material';
import {
  ImportResult,
  NOTE_FOLDER_MODULES,
  appendNoteTo,
  appendNoteToDiary,
  archiveNote,
  errorDetail,
  fileNoteInto,
  listEntities,
} from '../api/client';
import { ENTITIES, ENTITY_BY_KEY } from '../config/entities';
import { dirOf } from '../util/rtl';

/** What the dialog needs to know about a note — both note pages have these under their own names. */
export interface FilingNote {
  filename: string;
  title?: string;
  /** The type letter from the file name (J, T, R…). */
  typeCode?: string;
  moduleKey?: string;
  moduleLabel?: string;
  /** Companion-folder files. */
  files?: number;
  timestamp?: string;
  courseId?: number;
  courseName?: string;
  deptId?: number;
  deptName?: string;
}

type Mode = 'new' | 'append' | 'folder';
type Outcome = ImportResult & { mode: Mode | 'diary' | 'archive'; path?: string };

/** Records a note can be added to: the modules with a text to add to (indicators have none). */
const APPEND_MODULES = ENTITIES.map((e) => e.key).filter((k) => k !== 'indicators');

/**
 * Where a note goes once it has been read — the work inbox's triage, for notes:
 *
 * - **New record**: what Import always did (the page supplies how, e.g. with a resource type).
 * - **Add to a record**: the note goes below an existing record's text, stamped with its own time.
 *   A journal note has a shortcut to its day's Diary page, which is where most of them belong.
 * - **Into a folder**: the note itself, with its companion folder, moves into a record's
 *   repository-1 folder (a course, a department, a resource, a task, a goal, a writing) and lives
 *   there with the record's other files.
 *
 * Each one takes the note out of the notes folder, so the dialog says where it went.
 */
export function NoteFilingDialog({
  note,
  dir,
  initialMode = 'new',
  onNew,
  newBlocked,
  newDetail,
  onDone,
  onClose,
}: {
  note: FilingNote;
  /** The notes folder, when it is not the configured one. */
  dir?: string;
  initialMode?: Mode;
  /** Creates the new record; the page knows what that takes. Absent: no "New record" tab. */
  onNew?: () => Promise<ImportResult>;
  /** Why a new record cannot be made from this note (missing type, priority…), if it cannot. */
  newBlocked?: string;
  /** What the new record will be, in a sentence or two. */
  newDetail?: React.ReactNode;
  onDone?: (res: ImportResult) => void;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const navigate = useNavigate();
  const [mode, setMode] = useState<Mode>(onNew ? initialMode : initialMode === 'new' ? 'append' : initialMode);
  const [outcome, setOutcome] = useState<Outcome | null>(null);
  const isJournal = note.typeCode?.toUpperCase() === 'J' || note.moduleKey === 'journals';
  const day = note.timestamp ? new Date(note.timestamp) : null;

  const finish = (res: ImportResult, m: Outcome['mode'], path?: string) => {
    setOutcome({ ...res, mode: m, path });
    // The folder changed under both note pages, and a record changed or appeared.
    ['local-notes', 'local-notes-config', 'import-notes'].forEach((k) => qc.invalidateQueries({ queryKey: [k] }));
    qc.invalidateQueries({ queryKey: ['archived-notes'] });
    if (m === 'archive') return;
    qc.invalidateQueries({ queryKey: ['list', res.module] });
    qc.invalidateQueries({ queryKey: ['record', res.module, res.id] });
    qc.invalidateQueries({ queryKey: ['diary'] });
    onDone?.(res);
  };

  const run = useMutation({
    mutationFn: async (a: { kind: Mode | 'diary' | 'archive'; module?: string; id?: number }) => {
      if (a.kind === 'archive') {
        await archiveNote(note.filename, dir);
        return { res: { module: '', id: undefined as unknown as number, displayTitle: note.title ?? note.filename }, path: undefined };
      }
      if (a.kind === 'new') return { res: await onNew!(), path: undefined };
      if (a.kind === 'diary') return { res: await appendNoteToDiary(note.filename, dir), path: undefined };
      if (a.kind === 'append') return { res: await appendNoteTo(note.filename, a.module!, a.id!, dir), path: undefined };
      const f = await fileNoteInto(note.filename, a.module!, a.id!, dir);
      return { res: f as ImportResult, path: f.path };
    },
    onSuccess: ({ res, path }, a) => finish(res, a.kind, path),
  });

  const title = note.title || note.filename;
  const [target, setTarget] = useState<{ module: string; id: number; title: string } | null>(null);

  if (outcome) {
    const label = ENTITY_BY_KEY[outcome.module]?.label ?? outcome.module;
    const what =
      outcome.mode === 'archive'
        ? 'Archived'
        : outcome.mode === 'new'
        ? `Created ${label} #${outcome.id}`
        : outcome.mode === 'diary'
          ? `Added to the Diary of ${day?.toLocaleDateString() ?? 'its day'}`
          : outcome.mode === 'append'
            ? `Added to ${label} #${outcome.id}`
            : `Moved into the folder of ${label} #${outcome.id}`;
    return (
      <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
        <DialogTitle>Done</DialogTitle>
        <DialogContent>
          <Stack spacing={1}>
            <Alert severity="success">{what}</Alert>
            <Typography dir={dirOf(outcome.displayTitle ?? '')}>{outcome.displayTitle || '(untitled)'}</Typography>
            <Typography variant="caption" color="text.secondary">
              {outcome.mode === 'archive' ? (
                <>
                  The note{note.files ? ' and its companion folder' : ''} moved to <code>archived/</code>: kept as it
                  is, out of the list. <strong>Archived</strong> on Local notes lists it and brings it back.
                </>
              ) : outcome.mode === 'folder' ? (
                <>
                  The note is now <code style={{ wordBreak: 'break-all' }}>{outcome.path}</code>
                  {note.files ? ', with its companion folder beside it' : ''}.
                </>
              ) : (
                <>
                  The note has moved to <code>.imported/</code> and has left the notes folder.
                </>
              )}
            </Typography>
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={onClose}>Close</Button>
          {outcome.mode !== 'archive' && outcome.id != null && (
            <Button variant="contained" onClick={() => navigate(`/${outcome.module}?select=${outcome.id}`)}>
              Open the record
            </Button>
          )}
        </DialogActions>
      </Dialog>
    );
  }

  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle sx={{ pb: 0 }}>File this note</DialogTitle>
      <DialogContent>
        <Typography dir={dirOf(title)} sx={{ fontWeight: 600, mt: 1 }}>
          {title}
        </Typography>
        <Typography variant="caption" sx={{ fontFamily: 'monospace' }} color="text.secondary">
          {note.filename}
        </Typography>
        <Tabs
          value={mode}
          onChange={(_, v: Mode) => {
            setMode(v);
            setTarget(null);
          }}
          variant="fullWidth"
          sx={{ mt: 1, mb: 2, borderBottom: 1, borderColor: 'divider' }}
        >
          {onNew && <Tab value="new" label="New record" />}
          <Tab value="append" label="Add to a record" />
          <Tab value="folder" label="Into a folder" />
        </Tabs>

        {mode === 'new' && (
          <Stack spacing={1}>
            {newDetail}
            <Typography variant="body2" color="text.secondary">
              {note.files ? `Its ${note.files} companion file${note.files === 1 ? '' : 's'} go to the record's folder. ` : ''}
              The note then moves to <code>.imported/</code>.
            </Typography>
            {newBlocked && <Alert severity="warning">{newBlocked}</Alert>}
          </Stack>
        )}

        {mode === 'append' && (
          <Stack spacing={1.5}>
            {isJournal && (
              <Paper variant="outlined" sx={{ p: 1.5, borderColor: 'primary.main' }}>
                <Typography variant="body2" sx={{ mb: 1 }}>
                  A journal note: add it to the <strong>Diary</strong> of{' '}
                  <strong>{day?.toLocaleDateString(undefined, { dateStyle: 'full' }) ?? 'its day'}</strong> (that
                  day&rsquo;s summary journal, made if the day has none), as a{' '}
                  <code>[{day ? day.toTimeString().slice(0, 5) : 'HH:mm'}]</code> entry.
                </Typography>
                <Button variant="contained" size="small" disabled={run.isPending || !day} onClick={() => run.mutate({ kind: 'diary' })}>
                  Add to the day&rsquo;s Diary
                </Button>
              </Paper>
            )}
            <Typography variant="body2" color="text.secondary">
              {isJournal ? 'Or add it to another record' : 'Add it to the end of a record’s text'}, stamped{' '}
              <code>[date time]</code> with when it was written. The note then moves to <code>.imported/</code>.
            </Typography>
            <RecordPicker modules={APPEND_MODULES} initialModule={note.moduleKey} value={target} onChange={setTarget} />
          </Stack>
        )}

        {mode === 'folder' && (
          <Stack spacing={1.5}>
            <Typography variant="body2" color="text.secondary">
              {note.files ? 'The note and its companion folder move' : 'The note moves'} into the record&rsquo;s folder in
              repository 1 and stay there with its files — nothing is left in the notes folder.
            </Typography>
            {(note.courseId || note.deptId) && (
              <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap>
                {note.courseId && (
                  <Chip
                    label={`Course: ${note.courseName ?? note.courseId}`}
                    color={target?.module === 'courses' && target.id === note.courseId ? 'primary' : 'default'}
                    onClick={() => setTarget({ module: 'courses', id: note.courseId!, title: note.courseName ?? '' })}
                  />
                )}
                {note.deptId && (
                  <Chip
                    label={`Department: ${note.deptName ?? note.deptId}`}
                    color={target?.module === 'departments' && target.id === note.deptId ? 'primary' : 'default'}
                    onClick={() => setTarget({ module: 'departments', id: note.deptId!, title: note.deptName ?? '' })}
                  />
                )}
              </Stack>
            )}
            <RecordPicker
              modules={[...NOTE_FOLDER_MODULES]}
              initialModule={note.courseId ? 'courses' : note.moduleKey}
              value={target}
              onChange={setTarget}
            />
          </Stack>
        )}

        {run.isError && (
          <Alert severity="error" sx={{ mt: 2 }}>
            {errorDetail(run.error, 'That did not work.')}
          </Alert>
        )}
      </DialogContent>
      <DialogActions>
        {/* Not now, but keep it: out of the list into archived/, one click from coming back. */}
        <Button
          color="inherit"
          disabled={run.isPending}
          onClick={() => run.mutate({ kind: 'archive' })}
          sx={{ mr: 'auto' }}
        >
          Archive
        </Button>
        <Button onClick={onClose}>Cancel</Button>
        {mode === 'new' && (
          <Button variant="contained" disabled={run.isPending || Boolean(newBlocked)} onClick={() => run.mutate({ kind: 'new' })}>
            {run.isPending ? 'Creating…' : 'Create the record'}
          </Button>
        )}
        {mode !== 'new' && (
          <Button
            variant="contained"
            disabled={run.isPending || !target}
            onClick={() => target && run.mutate({ kind: mode, module: target.module, id: target.id })}
          >
            {run.isPending
              ? 'Working…'
              : !target
                ? 'Pick a record'
                : mode === 'append'
                  ? `Add to ${ENTITY_BY_KEY[target.module]?.label.replace(/s$/, '').toLowerCase() ?? ''} #${target.id}`
                  : `Move into its folder`}
          </Button>
        )}
      </DialogActions>
    </Dialog>
  );
}

/** A module, a search box, and the matching records (the latest touched when the box is empty). */
function RecordPicker({
  modules,
  initialModule,
  value,
  onChange,
}: {
  modules: string[];
  initialModule?: string;
  value: { module: string; id: number; title: string } | null;
  onChange: (v: { module: string; id: number; title: string } | null) => void;
}) {
  const [module, setModule] = useState(initialModule && modules.includes(initialModule) ? initialModule : modules[0]);
  const [q, setQ] = useState('');
  const { data, isFetching } = useQuery({
    queryKey: ['note-target', module, q.trim()],
    queryFn: () => listEntities(module, { q: q.trim() || undefined, size: 8, sort: 'lastUpdated,desc' }),
    placeholderData: keepPreviousData,
    staleTime: 30_000,
  });
  const rows = data?.content ?? [];
  return (
    <Box>
      <Stack direction="row" spacing={1}>
        <TextField
          select
          size="small"
          label="In"
          value={module}
          onChange={(e) => {
            setModule(e.target.value);
            onChange(null);
          }}
          sx={{ minWidth: 150 }}
        >
          {modules.map((m) => (
            <MenuItem key={m} value={m}>
              {ENTITY_BY_KEY[m]?.label ?? m}
            </MenuItem>
          ))}
        </TextField>
        <TextField
          size="small"
          fullWidth
          autoFocus
          placeholder="Search by title or words…"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          inputProps={{ dir: 'auto' }}
        />
      </Stack>
      <List dense sx={{ maxHeight: 260, overflow: 'auto', mt: 0.5 }}>
        {rows.map((r) => {
          const t = String(r.displayTitle ?? r.title ?? r.summary ?? `#${r.id}`);
          const sel = value?.module === module && value.id === r.id;
          return (
            <ListItemButton key={r.id} selected={sel} onClick={() => onChange({ module, id: r.id as number, title: t })}>
              {/* An Arabic title reads right to left and sits on the right, its number under it. */}
              <ListItemText
                dir={dirOf(t) === 'rtl' ? 'rtl' : undefined}
                sx={{ textAlign: dirOf(t) === 'rtl' ? 'right' : 'left' }}
                primary={t}
                secondary={`#${r.id}`}
                primaryTypographyProps={{ noWrap: true }}
              />
            </ListItemButton>
          );
        })}
        {!isFetching && rows.length === 0 && (
          <Typography variant="caption" color="text.secondary" sx={{ px: 2 }}>
            Nothing matches.
          </Typography>
        )}
      </List>
      {value && value.module !== module && (
        <Typography variant="caption" color="primary">
          Chosen: {ENTITY_BY_KEY[value.module]?.label} · {value.title || `#${value.id}`}
        </Typography>
      )}
    </Box>
  );
}
