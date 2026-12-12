import { useEffect, useMemo, useRef, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  Box,
  Button,
  Checkbox,
  Chip,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControlLabel,
  List,
  ListItemButton,
  ListItemText,
  MenuItem,
  Stack,
  Tab,
  Tabs,
  TextField,
  Tooltip,
  Typography,
} from '@mui/material';
import { alpha } from '@mui/material/styles';
import { SideNav } from '../components/SideNav';
import {
  Capture,
  CaptureState,
  WorkRef,
  createCaptures,
  editCapture,
  linkCapture,
  listCaptures,
  lookupWork,
  promoteCapture,
  setCaptureState,
  splitCapture,
} from '../api/client';
import { errorDetail } from '../util/errors';
import { dirOf } from '../util/rtl';

/**
 * The work inbox: captures (free text, kept as typed) triaged one at a time — linked to an existing
 * task or goal, made into a new one, split, archived (state "parked") or dropped. See docs/dev/work-inbox.md.
 */

type View = 'raw' | 'goal' | 'parked' | 'dropped' | 'done';

const VIEWS: { key: View; label: string; states: CaptureState[] }[] = [
  { key: 'raw', label: 'Inbox', states: ['raw'] },
  { key: 'goal', label: 'Under a goal', states: ['linked'] },
  { key: 'done', label: 'Linked / made', states: ['linked', 'promoted', 'split'] },
  { key: 'parked', label: 'Archived', states: ['parked'] },
  { key: 'dropped', label: 'Dropped', states: ['dropped'] },
];

const ALL_STATES: CaptureState[] = ['raw', 'linked', 'promoted', 'split', 'parked', 'dropped'];

/** Whether a capture shows on a tab (a capture linked to a goal shows under "Under a goal", not "Linked / made"). */
function inView(view: View, c: Capture): boolean {
  if (!VIEWS.find((v) => v.key === view)!.states.includes(c.state)) return false;
  if (view === 'goal') return c.goalId != null;
  if (view === 'done') return !(c.state === 'linked' && c.goalId != null);
  return true;
}

/** The key that does what a button does, shown on the selected capture's buttons. */
function Key({ k, show }: { k: string; show: boolean }) {
  if (!show) return null;
  return (
    <Box
      component="kbd"
      sx={{
        ml: 0.75,
        px: 0.5,
        minWidth: 16,
        lineHeight: '16px',
        fontSize: 11,
        fontFamily: 'monospace',
        textTransform: 'none',
        textAlign: 'center',
        border: 1,
        borderColor: 'divider',
        borderRadius: 0.5,
        color: 'text.secondary',
      }}
    >
      {k}
    </Box>
  );
}

const COLUMNS = [
  { code: 'not-s', label: 'Next' },
  { code: 'inp', label: 'Doing' },
  { code: 'Waiting', label: 'Waiting' },
];

function isTyping(e: KeyboardEvent): boolean {
  const t = e.target as HTMLElement | null;
  return !!t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT' || t.isContentEditable);
}

function firstLine(t: string): string {
  return t.split('\n').find((l) => l.trim())?.trim().slice(0, 200) ?? '';
}

function when(iso: string): string {
  const d = new Date(iso);
  return d.toLocaleString(undefined, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
}

type Dlg =
  | { kind: 'link'; c: Capture }
  | { kind: 'task'; c: Capture }
  | { kind: 'goal'; c: Capture }
  | { kind: 'split'; c: Capture }
  | { kind: 'edit'; c: Capture }
  | null;

export function InboxPage() {
  const qc = useQueryClient();
  const [view, setView] = useState<View>('raw');
  const states = VIEWS.find((v) => v.key === view)!.states;
  const { data, isLoading, error } = useQuery({
    queryKey: ['captures', view],
    queryFn: () => listCaptures(states),
  });
  const items = useMemo(() => (data ?? []).filter((c) => inView(view, c)), [data, view]);
  // Every capture once, for the count on each tab.
  const everything = useQuery({ queryKey: ['captures', 'all'], queryFn: () => listCaptures(ALL_STATES) });
  const counts = useMemo(() => {
    const out = {} as Record<View, number>;
    for (const v of VIEWS) out[v.key] = (everything.data ?? []).filter((c) => inView(v.key, c)).length;
    return out;
  }, [everything.data]);
  const [sel, setSel] = useState(0);
  /** Set by an arrow / j / k move, so the effect below scrolls only for those. */
  const keyMove = useRef(false);
  const [dlg, setDlg] = useState<Dlg>(null);
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const current = items[Math.min(sel, Math.max(0, items.length - 1))];

  const refresh = () => {
    qc.invalidateQueries({ queryKey: ['captures'] });
    qc.invalidateQueries({ queryKey: ['my-work'] });
  };

  const run = async (p: Promise<unknown>, ok: string) => {
    try {
      await p;
      setMsg({ ok: true, text: ok });
      refresh();
    } catch (e) {
      setMsg({ ok: false, text: errorDetail(e, 'That did not work.') });
    }
  };

  const accept = (c: Capture, r: WorkRef) =>
    run(linkCapture(c.id, r.module, r.id), `Linked to ${r.module === 'tasks' ? 'task' : 'goal'} “${r.title}”`);

  // Keyboard triage (no dialog open, not typing).
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (dlg || isTyping(e) || e.ctrlKey || e.metaKey || e.altKey) return;
      if (document.querySelector('.MuiDialog-root')) return;
      if (e.key === 'ArrowDown' || e.key === 'j') { keyMove.current = true; setSel((i) => Math.min(i + 1, items.length - 1)); e.preventDefault(); return; }
      if (e.key === 'ArrowUp' || e.key === 'k') { keyMove.current = true; setSel((i) => Math.max(i - 1, 0)); e.preventDefault(); return; }
      if (!current) return;
      const n = Number(e.key);
      if (n >= 1 && n <= 6 && current.suggestions[n - 1]) { e.preventDefault(); accept(current, current.suggestions[n - 1]); return; }
      const open = (kind: NonNullable<Dlg>['kind']) => { e.preventDefault(); setDlg({ kind, c: current } as Dlg); };
      switch (e.key) {
        case 'l': open('link'); break;
        case 'n': open('task'); break;
        case 'g': if (current.state === 'raw') open('goal'); break;
        case 's': open('split'); break;
        case 'e': open('edit'); break;
        case 'a':
        case 'p': e.preventDefault(); run(setCaptureState(current.id, 'parked'), 'Archived'); break;
        case 'd': e.preventDefault(); run(setCaptureState(current.id, 'dropped'), 'Dropped'); break;
        case 'u': if (current.state === 'parked' || current.state === 'dropped' || (current.state === 'linked' && current.goalId != null)) { e.preventDefault(); run(setCaptureState(current.id, 'raw'), 'Back in the inbox'); } break;
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  useEffect(() => {
    if (sel > items.length - 1) setSel(Math.max(0, items.length - 1));
  }, [items.length, sel]);

  // A card chosen with the keys is brought to the middle of the list, so it never moves out of
  // view; one clicked with the mouse is already where the user is looking, so it stays put.
  useEffect(() => {
    if (!keyMove.current) return;
    keyMove.current = false;
    document.querySelector(`[data-capture-index="${sel}"]`)?.scrollIntoView({ block: 'center', behavior: 'smooth' });
  }, [sel]);

  return (
    <Box sx={{ display: 'flex', height: '100vh', overflow: 'hidden' }}>
      <SideNav />
      <Box sx={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
        <Box sx={{ px: 3, pt: 2 }}>
          <Stack direction="row" alignItems="baseline" spacing={2}>
            <Typography variant="h6" sx={{ fontWeight: 700 }}>
              Work inbox
            </Typography>
            <Typography variant="body2" color="text.secondary" sx={{ flex: 1 }}>
              Write freely; link to a task or goal when you have a minute.
            </Typography>
            <Button component={RouterLink} to="/kanban" size="small">
              My work board
            </Button>
          </Stack>
          <QuickCapture onDone={(n) => { setMsg({ ok: true, text: n === 1 ? 'Captured' : `${n} captures added` }); refresh(); }} />
          <Tabs value={view} onChange={(_, v) => { setView(v); setSel(0); }} sx={{ minHeight: 36, '& .MuiTab-root': { minHeight: 36, py: 0 } }}>
            {VIEWS.map((v) => (
              <Tab key={v.key} value={v.key} label={everything.data ? `${v.label} (${v.key === view && data ? items.length : counts[v.key]})` : v.label} />
            ))}
          </Tabs>
        </Box>
        {msg && (
          <Alert severity={msg.ok ? 'success' : 'error'} onClose={() => setMsg(null)} sx={{ mx: 3, mt: 1, py: 0 }}>
            {msg.text}
          </Alert>
        )}
        <Box sx={{ flex: 1, overflowY: 'auto', px: 3, py: 1.5 }}>
          {isLoading && <Typography color="text.secondary">Loading…</Typography>}
          {error && <Alert severity="error">{errorDetail(error, 'Could not load the inbox.')}</Alert>}
          {!isLoading && items.length === 0 && (
            <Typography color="text.secondary" sx={{ mt: 2 }}>
              {view === 'raw' ? 'The inbox is empty. Press w anywhere to capture something.' : 'Nothing here.'}
            </Typography>
          )}
          <Stack spacing={1.25} sx={{ maxWidth: 900 }}>
            {items.map((c, i) => (
              <Box key={c.id} data-capture-index={i}>
              <CaptureCard
                c={c}
                active={i === sel}
                onSelect={() => setSel(i)}
                onAccept={(r) => accept(c, r)}
                onOpen={(kind) => { setSel(i); setDlg({ kind, c } as Dlg); }}
                onState={(s, label) => run(setCaptureState(c.id, s), label)}
              />
              </Box>
            ))}
          </Stack>
          {items.length > 0 && (
            <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 2 }}>
              {view === 'parked' || view === 'dropped'
                ? 'Keys (selected capture): ↑/↓ or j/k move · u back to the inbox'
                : 'Keys (selected capture): ↑/↓ or j/k move · 1–6 accept a suggestion · l link · n new task · g new goal · s split · e edit · a archive · d drop' +
                  (view === 'goal' ? ' · u back to the inbox' : '')}
            </Typography>
          )}
        </Box>
      </Box>
      {dlg?.kind === 'link' && (
        <LinkDialog c={dlg.c} onClose={() => setDlg(null)} onPick={(r) => { setDlg(null); accept(dlg.c, r); }} />
      )}
      {(dlg?.kind === 'task' || dlg?.kind === 'goal') && (
        <PromoteDialog
          c={dlg.c}
          module={dlg.kind === 'task' ? 'tasks' : 'goals'}
          onClose={() => setDlg(null)}
          onDone={(text) => { setDlg(null); setMsg({ ok: true, text }); refresh(); }}
        />
      )}
      {dlg?.kind === 'split' && (
        <TextDialog
          title="Split into several captures"
          hint="One capture per line — edit the lines as needed."
          initial={dlg.c.text.split('\n').map((l) => l.trim()).filter(Boolean).join('\n')}
          action="Split"
          onClose={() => setDlg(null)}
          onSave={async (t) => {
            await splitCapture(dlg.c.id, t.split('\n'));
            setDlg(null);
            setMsg({ ok: true, text: 'Split' });
            refresh();
          }}
        />
      )}
      {dlg?.kind === 'edit' && (
        <TextDialog
          title="Edit capture"
          initial={dlg.c.text}
          action="Save"
          onClose={() => setDlg(null)}
          onSave={async (t) => {
            await editCapture(dlg.c.id, t);
            setDlg(null);
            refresh();
          }}
        />
      )}
    </Box>
  );
}

function QuickCapture({ onDone }: { onDone: (n: number) => void }) {
  const [text, setText] = useState('');
  const [perLine, setPerLine] = useState(false);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState('');
  const save = async () => {
    if (!text.trim() || busy) return;
    setBusy(true);
    setErr('');
    try {
      const made = await createCaptures(text, 'inbox', perLine);
      setText('');
      onDone(made.length);
    } catch (e) {
      setErr(errorDetail(e, 'Could not save.'));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Box sx={{ my: 1.5, maxWidth: 900 }}>
      <TextField
        fullWidth
        multiline
        minRows={2}
        maxRows={10}
        size="small"
        placeholder="New work — as it comes (Ctrl+Enter to capture)"
        value={text}
        onChange={(e) => setText(e.target.value)}
        inputProps={{ dir: 'auto', style: { unicodeBidi: 'plaintext' } }}
        onKeyDown={(e) => {
          if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
            e.preventDefault();
            save();
          }
        }}
      />
      <Stack direction="row" alignItems="center" spacing={1} sx={{ mt: 0.5 }}>
        <FormControlLabel
          control={<Checkbox size="small" checked={perLine} onChange={(e) => setPerLine(e.target.checked)} />}
          label={<Typography variant="body2">One capture per line</Typography>}
        />
        <Box sx={{ flex: 1 }} />
        {err && <Typography variant="body2" color="error">{err}</Typography>}
        <Button variant="contained" size="small" onClick={save} disabled={!text.trim() || busy}>
          Capture
        </Button>
      </Stack>
    </Box>
  );
}

function RefChip({ r, n, onClick }: { r: WorkRef; n?: number; onClick: () => void }) {
  const isTask = r.module === 'tasks';
  return (
    <Tooltip title={`${isTask ? 'Task' : 'Goal'} ${r.id}${r.status ? ` · ${r.status}` : ''}${r.hinted ? ' · from your hint' : ''} — click to link`}>
      <Chip
        size="small"
        variant={r.hinted ? 'filled' : 'outlined'}
        color={isTask ? 'primary' : 'secondary'}
        onClick={onClick}
        label={
          <Box component="span" dir={dirOf(r.title)} sx={{ unicodeBidi: 'isolate' }}>
            {n != null && <b>{n}&nbsp;</b>}
            {isTask ? 'T' : 'G'}: {r.title.length > 60 ? `${r.title.slice(0, 60)}…` : r.title}
          </Box>
        }
        sx={{ maxWidth: 420 }}
      />
    </Tooltip>
  );
}

function CaptureCard({
  c,
  active,
  onSelect,
  onAccept,
  onOpen,
  onState,
}: {
  c: Capture;
  active: boolean;
  onSelect: () => void;
  onAccept: (r: WorkRef) => void;
  onOpen: (kind: 'link' | 'task' | 'goal' | 'split' | 'edit') => void;
  onState: (s: 'parked' | 'dropped' | 'raw', label: string) => void;
}) {
  const raw = c.state === 'raw';
  const underGoal = c.state === 'linked' && c.goalId != null;
  return (
    <Box
      onClick={onSelect}
      sx={{
        border: 1,
        borderColor: active ? 'primary.main' : 'divider',
        borderRadius: 1,
        p: 1.5,
        bgcolor: active ? (t) => alpha(t.palette.primary.main, 0.04) : 'background.paper',
      }}
    >
      <Typography
        variant="body1"
        dir="auto"
        sx={{ whiteSpace: 'pre-wrap', unicodeBidi: 'plaintext', textAlign: 'start', mb: 0.75 }}
      >
        {c.text}
      </Typography>
      <Typography variant="caption" color="text.secondary">
        {when(c.dateCreated)} · {c.source === 'note' && c.sourceRef ? `note ${c.sourceRef}` : c.source ?? 'web'}
        {c.createdBy ? ` · ${c.createdBy}` : ''}
        {underGoal && (
          <>
            {' · under goal '}
            <b dir={dirOf(c.goalTitle)}>{c.goalTitle}</b>
          </>
        )}
      </Typography>
      {raw && c.suggestions.length > 0 && (
        <Stack direction="row" flexWrap="wrap" useFlexGap spacing={0.75} sx={{ mt: 1 }}>
          {c.suggestions.slice(0, 6).map((r, i) => (
            <RefChip key={r.module + r.id} r={r} n={i + 1} onClick={() => onAccept(r)} />
          ))}
        </Stack>
      )}
      {c.links.length > 0 && (
        <Stack direction="row" flexWrap="wrap" useFlexGap spacing={0.75} sx={{ mt: 1 }}>
          {c.links.map((l) => (
            <Chip
              key={l.module + l.recordId + l.kind}
              size="small"
              component={RouterLink}
              to={`/${l.module}?select=${l.recordId}`}
              clickable
              label={`${l.kind === 'created' ? 'Made' : 'Linked to'} ${l.module === 'tasks' ? 'task' : 'goal'}: ${l.title ?? l.recordId}`}
            />
          ))}
        </Stack>
      )}
      <Stack direction="row" flexWrap="wrap" useFlexGap spacing={0.5} sx={{ mt: 1 }}>
        {(raw || underGoal) && (
          <>
            <Button size="small" onClick={() => onOpen('link')}>Link…<Key k="l" show={active} /></Button>
            <Button size="small" onClick={() => onOpen('task')}>New task<Key k="n" show={active} /></Button>
            {raw && <Button size="small" onClick={() => onOpen('goal')}>New goal<Key k="g" show={active} /></Button>}
            <Button size="small" onClick={() => onOpen('split')}>Split<Key k="s" show={active} /></Button>
            <Button size="small" onClick={() => onOpen('edit')}>Edit<Key k="e" show={active} /></Button>
            <Button size="small" color="inherit" onClick={() => onState('parked', 'Archived')}>Archive<Key k="a" show={active} /></Button>
            <Button size="small" color="inherit" onClick={() => onState('dropped', 'Dropped')}>Drop<Key k="d" show={active} /></Button>
          </>
        )}
        {underGoal && (
          <Button size="small" color="inherit" onClick={() => onState('raw', 'Back in the inbox')}>Back to inbox<Key k="u" show={active} /></Button>
        )}
        {(c.state === 'parked' || c.state === 'dropped') && (
          <Button size="small" onClick={() => onState('raw', 'Back in the inbox')}>Back to inbox<Key k="u" show={active} /></Button>
        )}
      </Stack>
    </Box>
  );
}

function useLookup(q: string) {
  const [debounced, setDebounced] = useState(q);
  useEffect(() => {
    const t = setTimeout(() => setDebounced(q), 250);
    return () => clearTimeout(t);
  }, [q]);
  return useQuery({
    queryKey: ['work-lookup', debounced],
    queryFn: () => lookupWork(debounced, 15),
    enabled: debounced.trim().length > 0,
  });
}

function LinkDialog({ c, onClose, onPick }: { c: Capture; onClose: () => void; onPick: (r: WorkRef) => void }) {
  const [q, setQ] = useState('');
  const { data, isFetching } = useLookup(q);
  const list = q.trim() ? data ?? [] : c.suggestions;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Link to a task or goal</DialogTitle>
      <DialogContent>
        <TextField
          autoFocus
          fullWidth
          size="small"
          placeholder="Search by words, or t12 / g12 / a goal code"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          inputProps={{ dir: 'auto' }}
          onKeyDown={(e) => {
            if (e.key === 'Enter' && list[0]) {
              e.preventDefault();
              onPick(list[0]);
            }
          }}
        />
        <List dense sx={{ mt: 1 }}>
          {list.map((r) => (
            <ListItemButton key={r.module + r.id} onClick={() => onPick(r)}>
              <ListItemText
                primary={<span dir={dirOf(r.title)}>{r.title}</span>}
                secondary={`${r.module === 'tasks' ? 'Task' : 'Goal'} ${r.id}${r.status ? ` · ${r.status}` : ''}`}
              />
            </ListItemButton>
          ))}
          {q.trim() && !isFetching && list.length === 0 && (
            <Typography variant="body2" color="text.secondary" sx={{ p: 1 }}>
              No open task or goal matches.
            </Typography>
          )}
        </List>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
      </DialogActions>
    </Dialog>
  );
}

function PromoteDialog({
  c,
  module,
  onClose,
  onDone,
}: {
  c: Capture;
  module: 'tasks' | 'goals';
  onClose: () => void;
  onDone: (msg: string) => void;
}) {
  const hintedGoal = c.suggestions.find((r) => r.module === 'goals' && r.hinted);
  const [title, setTitle] = useState(firstLine(c.text).replace(/(^|\s)>\S+/g, '').trim());
  const [goal, setGoal] = useState<{ id: number; title: string } | null>(
    c.goalId != null ? { id: c.goalId, title: c.goalTitle ?? `Goal ${c.goalId}` } : hintedGoal ? { id: hintedGoal.id, title: hintedGoal.title } : null,
  );
  const [status, setStatus] = useState('not-s');
  const [q, setQ] = useState('');
  const { data } = useLookup(q);
  const goalHits = (q.trim() ? data ?? [] : c.suggestions).filter((r) => r.module === 'goals');
  const [err, setErr] = useState('');
  const isTask = module === 'tasks';

  const save = async () => {
    setErr('');
    try {
      await promoteCapture(c.id, { module, title, goalId: isTask ? goal?.id ?? null : null, statusCode: isTask ? status : null });
      onDone(isTask ? `Task “${title}” made${goal ? ` under “${goal.title}”` : ''}` : `Goal “${title}” made`);
    } catch (e) {
      setErr(errorDetail(e, 'Could not make the record.'));
    }
  };

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{isTask ? 'New task from this capture' : 'New goal from this capture'}</DialogTitle>
      <DialogContent>
        <TextField
          autoFocus
          fullWidth
          size="small"
          label="Title"
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          inputProps={{ dir: 'auto' }}
          helperText="Hints such as ?status p2 ! (date )date apply. The whole capture becomes the description."
          sx={{ mt: 1 }}
          onKeyDown={(e) => {
            if (e.key === 'Enter') {
              e.preventDefault();
              save();
            }
          }}
        />
        {isTask && (
          <>
            <TextField select size="small" label="Column" value={status} onChange={(e) => setStatus(e.target.value)} sx={{ mt: 2, minWidth: 160 }}>
              {COLUMNS.map((col) => (
                <MenuItem key={col.code} value={col.code}>{col.label}</MenuItem>
              ))}
            </TextField>
            <Typography variant="subtitle2" sx={{ mt: 2 }}>
              Goal{' '}
              {goal ? (
                <Chip size="small" color="secondary" label={goal.title} onDelete={() => setGoal(null)} sx={{ ml: 1, maxWidth: 380 }} />
              ) : (
                <Typography component="span" variant="body2" color="text.secondary">(none)</Typography>
              )}
            </Typography>
            <TextField
              fullWidth
              size="small"
              placeholder="Find a goal by words or code"
              value={q}
              onChange={(e) => setQ(e.target.value)}
              inputProps={{ dir: 'auto' }}
              sx={{ mt: 1 }}
            />
            <List dense>
              {goalHits.slice(0, 6).map((r) => (
                <ListItemButton key={r.id} selected={goal?.id === r.id} onClick={() => setGoal({ id: r.id, title: r.title })}>
                  <ListItemText primary={<span dir={dirOf(r.title)}>{r.title}</span>} secondary={`Goal ${r.id}${r.status ? ` · ${r.status}` : ''}`} />
                </ListItemButton>
              ))}
            </List>
          </>
        )}
        {err && <Alert severity="error" sx={{ mt: 1 }}>{err}</Alert>}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!title.trim()}>
          {isTask ? 'Make task' : 'Make goal'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

function TextDialog({
  title,
  hint,
  initial,
  action,
  onClose,
  onSave,
}: {
  title: string;
  hint?: string;
  initial: string;
  action: string;
  onClose: () => void;
  onSave: (text: string) => Promise<void>;
}) {
  const [text, setText] = useState(initial);
  const [err, setErr] = useState('');
  const save = async () => {
    setErr('');
    try {
      await onSave(text);
    } catch (e) {
      setErr(errorDetail(e, 'Could not save.'));
    }
  };
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        {hint && <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{hint}</Typography>}
        <TextField
          autoFocus
          fullWidth
          multiline
          minRows={4}
          value={text}
          onChange={(e) => setText(e.target.value)}
          inputProps={{ dir: 'auto', style: { unicodeBidi: 'plaintext' } }}
          onKeyDown={(e) => {
            if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
              e.preventDefault();
              save();
            }
          }}
        />
        {err && <Alert severity="error" sx={{ mt: 1 }}>{err}</Alert>}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!text.trim()}>
          {action}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
