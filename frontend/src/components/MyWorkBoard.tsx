import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, Box, Button, Chip, Collapse, Link, Stack, Tooltip, Typography } from '@mui/material';
import { alpha } from '@mui/material/styles';
import Star from '@mui/icons-material/Star';
import ExpandMore from '@mui/icons-material/ExpandMore';
import ExpandLess from '@mui/icons-material/ExpandLess';
import {
  BoardCard,
  BoardColumn,
  BoardRow,
  deferBoardTask,
  getMyWork,
  linkCapture,
  moveBoardTask,
  promoteCapture,
  setCaptureState,
} from '../api/client';
import { errorDetail } from '../util/errors';
import { dirOf } from '../util/rtl';

/**
 * "My work": open tasks by status column, a row per goal (starred goals, and goals with a card),
 * then No goal; the inbox's captures in the first column. Drag a task to change its status (column)
 * or goal (row); drag a capture onto a goal's Inbox cell to link it, or into a status column to
 * make it a task there. The rules for what shows are in docs/dev/work-inbox.md.
 */

const COLUMNS: { key: BoardColumn; label: string }[] = [
  { key: 'inbox', label: 'Inbox' },
  { key: 'next', label: 'Next' },
  { key: 'doing', label: 'Doing' },
  { key: 'waiting', label: 'Waiting' },
  { key: 'done', label: 'Done this week' },
];
const STATUS_FOR: Record<Exclude<BoardColumn, 'inbox'>, string> = { next: 'not-s', doing: 'inp', waiting: 'Waiting', done: 'done' };
const DRAG_TYPE = 'application/x-nibras-card';
const INBOX_SHOWN = 8;

interface Dragged {
  kind: 'task' | 'capture';
  id: number;
  goalId: number | null;
  column: BoardColumn;
}

function shortDate(iso: string): string {
  return new Date(iso).toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
}

export function MyWorkBoard() {
  const qc = useQueryClient();
  const { data, isLoading, error } = useQuery({ queryKey: ['my-work'], queryFn: getMyWork });
  const [msg, setMsg] = useState<string>('');
  const [reviewOpen, setReviewOpen] = useState(false);
  const [over, setOver] = useState<string | null>(null);

  const refresh = () => {
    qc.invalidateQueries({ queryKey: ['my-work'] });
    qc.invalidateQueries({ queryKey: ['captures'] });
  };
  const act = async (p: Promise<unknown>) => {
    setMsg('');
    try {
      await p;
    } catch (e) {
      setMsg(errorDetail(e, 'That move did not work.'));
    }
    refresh();
  };

  const drop = (d: Dragged, row: BoardRow, column: BoardColumn) => {
    const goalChanged = (d.goalId ?? null) !== (row.goalId ?? null);
    if (d.kind === 'task') {
      if (column === 'inbox') return; // tasks don't go back to the inbox
      if (column === d.column && !goalChanged) return;
      act(moveBoardTask(d.id, column === d.column ? null : column, goalChanged, row.goalId));
      return;
    }
    // a capture
    if (column === 'inbox') {
      if (!goalChanged) return;
      act(row.goalId != null ? linkCapture(d.id, 'goals', row.goalId) : setCaptureState(d.id, 'raw'));
      return;
    }
    act(promoteCapture(d.id, { module: 'tasks', goalId: row.goalId, statusCode: STATUS_FOR[column] }));
  };

  if (isLoading) return <Typography color="text.secondary" sx={{ p: 2 }}>Loading…</Typography>;
  if (error || !data) return <Alert severity="error" sx={{ m: 2 }}>{errorDetail(error, 'Could not load the board.')}</Alert>;

  const w = data.warnings;
  const cellKey = (row: BoardRow, col: BoardColumn) => `${row.goalId ?? 'none'}:${col}`;

  return (
    <Box sx={{ flex: 1, overflow: 'auto', px: 2, pb: 3 }}>
      {/* warnings */}
      <Stack direction="row" flexWrap="wrap" useFlexGap spacing={0.75} sx={{ mb: 1 }}>
        <Tooltip title={`Tasks in Doing; the limit is ${w.wipLimit}. Move what you aren't actually doing to Next or Waiting.`}>
          <Chip size="small" color={w.doing > w.wipLimit ? 'error' : 'default'} label={`Doing ${w.doing} / ${w.wipLimit}`} />
        </Tooltip>
        {w.rawCaptures > 0 && (
          <Chip size="small" color="info" component={RouterLink} to="/inbox" clickable label={`${w.rawCaptures} in the inbox`} />
        )}
        {w.goalsWithoutNext > 0 && (
          <Tooltip title="Starred goals with no open task: give each a next step.">
            <Chip size="small" color="warning" label={`${w.goalsWithoutNext} goal${w.goalsWithoutNext > 1 ? 's' : ''} without a next task`} />
          </Tooltip>
        )}
        {w.withoutGoal > 0 && (
          <Tooltip title="Open tasks on the board that belong to no goal — drag one onto a goal's row.">
            <Chip size="small" variant="outlined" label={`${w.withoutGoal} without a goal`} />
          </Tooltip>
        )}
        {w.staleCards > 0 && (
          <Tooltip title="Open cards unchanged for 14 days or more.">
            <Chip size="small" variant="outlined" color="warning" label={`${w.staleCards} stale`} />
          </Tooltip>
        )}
        {data.review.length > 0 && (
          <Tooltip title="Tasks marked in progress or waiting but untouched for months, and tasks past due by more than 14 days — kept off the board.">
            <Chip
              size="small"
              variant="outlined"
              clickable
              onClick={() => setReviewOpen((o) => !o)}
              label={`${data.review.length} to review (${w.quietDoing} quiet in progress, ${w.quietWaiting} quiet waiting, ${w.longOverdue} long past due)`}
            />
          </Tooltip>
        )}
      </Stack>
      {msg && <Alert severity="error" onClose={() => setMsg('')} sx={{ mb: 1, py: 0 }}>{msg}</Alert>}

      {/* today */}
      <Box sx={{ mb: 1.5, p: 1, borderRadius: 1, bgcolor: (t) => alpha(t.palette.primary.main, 0.05) }}>
        <Typography variant="overline" sx={{ lineHeight: 1.5, color: 'text.secondary' }}>
          Today — due or overdue, urgent, and in progress
        </Typography>
        {data.today.length === 0 ? (
          <Typography variant="body2" color="text.secondary">Nothing due or urgent, and nothing in progress.</Typography>
        ) : (
          <Stack direction="row" spacing={1} sx={{ overflowX: 'auto', pb: 0.5 }}>
            {data.today.map((c) => (
              <Box key={c.id} sx={{ minWidth: 220, maxWidth: 260, flexShrink: 0 }}>
                <TaskCard c={c} />
              </Box>
            ))}
          </Stack>
        )}
      </Box>

      {/* review */}
      <Collapse in={reviewOpen}>
        <Box sx={{ mb: 1.5, p: 1, border: 1, borderColor: 'divider', borderRadius: 1 }}>
          <Stack direction="row" alignItems="center">
            <Typography variant="overline" sx={{ flex: 1, color: 'text.secondary' }}>
              Review — claimed but quiet, or long past due. Drag one onto the board, or decide here.
            </Typography>
            <Button size="small" startIcon={<ExpandLess />} onClick={() => setReviewOpen(false)}>Hide</Button>
          </Stack>
          <Stack spacing={0.5} sx={{ maxHeight: 360, overflowY: 'auto' }}>
            {data.review.map((c) => (
              <Stack key={c.id} direction="row" alignItems="center" spacing={1}>
                <Box sx={{ flex: 1, minWidth: 0 }}>
                  <TaskCard c={c} compact />
                </Box>
                <Button size="small" onClick={() => act(moveBoardTask(c.id, 'next', false, null))}>Next</Button>
                <Button size="small" onClick={() => act(moveBoardTask(c.id, 'doing', false, null))}>Doing</Button>
                <Button size="small" onClick={() => act(moveBoardTask(c.id, 'done', false, null))}>Done</Button>
                <Tooltip title="Set to Deferred: off the board and out of this list">
                  <Button size="small" color="inherit" onClick={() => act(deferBoardTask(c.id))}>Defer</Button>
                </Tooltip>
              </Stack>
            ))}
          </Stack>
        </Box>
      </Collapse>

      {/* the grid */}
      <Box sx={{ display: 'grid', gridTemplateColumns: `repeat(${COLUMNS.length}, minmax(210px, 1fr))`, columnGap: 1, minWidth: 1100 }}>
        {COLUMNS.map((c) => (
          <Typography
            key={c.key}
            variant="subtitle2"
            sx={{ position: 'sticky', top: 0, zIndex: 1, bgcolor: 'background.default', py: 0.5, borderBottom: 2, borderColor: 'divider' }}
          >
            {c.label}
            {c.key === 'doing' && w.doing > w.wipLimit && (
              <Typography component="span" variant="caption" color="error" sx={{ ml: 1 }}>
                over the limit of {w.wipLimit}
              </Typography>
            )}
          </Typography>
        ))}
        {data.rows.map((row) => {
          const empty = COLUMNS.every((c) => row.cells[c.key].length === 0);
          return (
            <Box key={row.goalId ?? 'none'} sx={{ display: 'contents' }}>
              <Stack
                direction="row"
                alignItems="center"
                spacing={0.75}
                sx={{ gridColumn: '1 / -1', mt: 1.5, mb: 0.5, pb: 0.25, borderBottom: 1, borderColor: 'divider' }}
              >
                {row.starred && <Star fontSize="small" sx={{ color: 'warning.main' }} />}
                {row.goalId != null ? (
                  <Link component={RouterLink} to={`/goals?select=${row.goalId}`} underline="hover" color="inherit" dir={dirOf(row.title)} sx={{ fontWeight: 700 }}>
                    {row.title}
                  </Link>
                ) : (
                  <Typography sx={{ fontWeight: 700 }} color="text.secondary">No goal</Typography>
                )}
                {row.code && <Typography variant="caption" color="text.secondary">{row.code}</Typography>}
                {row.noNextTask && <Chip size="small" color="warning" variant="outlined" label="no next task" />}
                {empty && row.goalId != null && (
                  <Typography variant="caption" color="text.disabled">drop a capture or a task here</Typography>
                )}
              </Stack>
              {COLUMNS.map((col) => {
                const k = cellKey(row, col.key);
                const cards = row.cells[col.key];
                const shown = col.key === 'inbox' ? cards.slice(0, INBOX_SHOWN) : cards;
                return (
                  <Box
                    key={k}
                    onDragOver={(e) => {
                      if (!e.dataTransfer.types.includes(DRAG_TYPE)) return;
                      e.preventDefault();
                      if (over !== k) setOver(k);
                    }}
                    onDragLeave={() => setOver((o) => (o === k ? null : o))}
                    onDrop={(e) => {
                      e.preventDefault();
                      setOver(null);
                      try {
                        drop(JSON.parse(e.dataTransfer.getData(DRAG_TYPE)) as Dragged, row, col.key);
                      } catch {
                        /* not one of ours */
                      }
                    }}
                    sx={{
                      minHeight: 40,
                      p: 0.5,
                      borderRadius: 1,
                      bgcolor: over === k ? (t) => alpha(t.palette.primary.main, 0.12) : col.key === 'inbox' ? 'action.hover' : 'transparent',
                      outline: over === k ? 2 : 0,
                      outlineStyle: 'dashed',
                      outlineColor: 'primary.main',
                    }}
                  >
                    <Stack spacing={0.5}>
                      {shown.map((c) => (c.kind === 'capture' ? <CaptureCard key={`c${c.id}`} c={c} /> : <TaskCard key={c.id} c={c} />))}
                      {cards.length > shown.length && (
                        <Link component={RouterLink} to="/inbox" variant="caption">
                          {cards.length - shown.length} more in the Inbox
                        </Link>
                      )}
                    </Stack>
                  </Box>
                );
              })}
            </Box>
          );
        })}
      </Box>
      {!reviewOpen && data.review.length > 0 && (
        <Button size="small" startIcon={<ExpandMore />} onClick={() => setReviewOpen(true)} sx={{ mt: 2 }}>
          Show the {data.review.length} tasks to review
        </Button>
      )}
    </Box>
  );
}

function dragProps(c: BoardCard) {
  return {
    draggable: true,
    onDragStart: (e: React.DragEvent) => {
      const d: Dragged = { kind: c.kind, id: c.id, goalId: c.goalId, column: c.column };
      e.dataTransfer.setData(DRAG_TYPE, JSON.stringify(d));
      e.dataTransfer.effectAllowed = 'move';
    },
  };
}

function TaskCard({ c, compact }: { c: BoardCard; compact?: boolean }) {
  const done = c.column === 'done';
  return (
    <Tooltip title={`${c.statusName ?? 'No status'} · on the board because: ${c.why.join(', ')}`} placement="top" enterDelay={600}>
      <Box
        {...dragProps(c)}
        sx={{
          p: compact ? 0.5 : 0.75,
          border: 1,
          borderColor: c.overdue ? 'error.light' : 'divider',
          borderLeft: 3,
          borderLeftColor: c.urgent ? 'error.main' : c.starred ? 'warning.main' : 'divider',
          borderRadius: 1,
          bgcolor: 'background.paper',
          cursor: 'grab',
          opacity: done ? 0.6 : 1,
        }}
      >
        <Link
          component={RouterLink}
          to={`/tasks?select=${c.id}`}
          underline="hover"
          color="inherit"
          dir={dirOf(c.title)}
          sx={{ display: 'block', textAlign: 'start', fontSize: '0.85rem', lineHeight: 1.35, textDecoration: done ? 'line-through' : undefined }}
        >
          {c.title}
        </Link>
        <Stack direction="row" flexWrap="wrap" useFlexGap spacing={0.5} sx={{ mt: 0.25 }}>
          {c.starred && <Star sx={{ fontSize: 14, color: 'warning.main' }} />}
          {c.urgent && <Typography variant="caption" color="error" sx={{ fontWeight: 700 }}>urgent</Typography>}
          {c.endDate && (
            <Typography variant="caption" color={c.overdue ? 'error' : c.dueToday ? 'warning.main' : 'text.secondary'}>
              {c.overdue ? 'overdue ' : 'due '}
              {shortDate(c.endDate)}
            </Typography>
          )}
          {c.priority != null && c.priority > 0 && <Typography variant="caption" color="text.secondary">p{c.priority}</Typography>}
          {c.fromCapture && <Typography variant="caption" color="info.main">from inbox</Typography>}
          {c.stale && !done && (
            <Tooltip title={c.lastUpdated ? `Unchanged since ${shortDate(c.lastUpdated)}` : 'Unchanged for a while'}>
              <Typography variant="caption" color="warning.main">stale</Typography>
            </Tooltip>
          )}
        </Stack>
      </Box>
    </Tooltip>
  );
}

function CaptureCard({ c }: { c: BoardCard }) {
  const text = c.text ?? c.title;
  return (
    <Tooltip title="A capture: drag onto a goal's Inbox cell to file it there, or into a column to make it a task" placement="top" enterDelay={600}>
      <Box
        {...dragProps(c)}
        sx={{
          p: 0.75,
          borderRadius: 1,
          border: 1,
          borderStyle: 'dashed',
          borderColor: 'text.disabled',
          bgcolor: (t) => alpha(t.palette.text.primary, 0.04),
          color: 'text.secondary',
          cursor: 'grab',
        }}
      >
        <Typography
          variant="body2"
          dir="auto"
          sx={{
            fontSize: '0.82rem',
            whiteSpace: 'pre-wrap',
            unicodeBidi: 'plaintext',
            textAlign: 'start',
            overflow: 'hidden',
            display: '-webkit-box',
            WebkitLineClamp: 4,
            WebkitBoxOrient: 'vertical',
          }}
        >
          {text}
        </Typography>
      </Box>
    </Tooltip>
  );
}
