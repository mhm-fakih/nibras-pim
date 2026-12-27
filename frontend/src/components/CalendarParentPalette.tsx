import { type ReactNode, useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Box, TextField, Typography } from '@mui/material';
import { EntityRecord, listEntities } from '../api/client';
import { dirOf } from '../util/rtl';

/** The drag payload's MIME type: a goal, task or resource dragged onto the calendar grid. */
export const PARENT_DRAG_TYPE = 'application/x-nibras-parent';

export type ParentKind = 'goal' | 'task' | 'resource';

export const PARENT_ICON: Record<ParentKind, string> = { goal: '🎯', task: '☑', resource: '📚' };

export interface ParentDrag {
  kind: ParentKind;
  id: number;
  title: string;
  /** A task's own goal, so the new entry is linked to both. */
  goalId?: number;
  goalTitle?: string;
  courseId?: number;
  departmentId?: number;
}

function toDrag(kind: ParentKind, r: EntityRecord): ParentDrag {
  return {
    kind,
    id: r.id,
    title: r.displayTitle || `#${r.id}`,
    goalId: kind === 'task' ? r.goal?.id : undefined,
    goalTitle: kind === 'task' ? r.goal?.name : undefined,
    courseId: r.course?.id,
    departmentId: r.department?.id,
  };
}

/** A task still to do: no status, or an active one. */
const isOpen = (r: EntityRecord) => !r.status || r.status.active !== false;

/**
 * The bookmarked goals and open tasks, and the `recent` most recently updated bookmarked resources,
 * each draggable onto the calendar grid; dropping one creates the usual new-entry form at that
 * time, linked to it (task_id / goal_id / book_id). Typing 2+ letters searches all goals, tasks
 * and resources instead.
 */
export function CalendarParentPalette({ recent, onRecent }: { recent: number; onRecent: (n: number) => void }) {
  const [input, setInput] = useState('');
  const [term, setTerm] = useState('');
  useEffect(() => {
    const t = setTimeout(() => setTerm(input.trim().length >= 2 ? input.trim() : ''), 250);
    return () => clearTimeout(t);
  }, [input]);
  const searching = term.length >= 2;

  const goals = useQuery({
    queryKey: ['bookmarked', 'goals', 'palette', term],
    queryFn: () => listEntities('goals', searching ? { q: term, size: 30 } : { bookmarked: true, size: 200 }),
    staleTime: 60_000,
  });
  const tasks = useQuery({
    queryKey: ['bookmarked', 'tasks', 'palette', term],
    queryFn: () => listEntities('tasks', searching ? { q: term, size: 30 } : { bookmarked: true, size: 200 }),
    staleTime: 60_000,
  });
  const resources = useQuery({
    queryKey: ['bookmarked', 'resources', 'palette', term, recent],
    queryFn: () => listEntities('resources', searching ? { q: term, size: 30 }
      : { bookmarked: true, size: recent, sort: 'lastUpdated,desc' }),
    enabled: searching || recent > 0,
    staleTime: 60_000,
  });
  const byTitle = (a: EntityRecord, b: EntityRecord) => (a.displayTitle ?? '').localeCompare(b.displayTitle ?? '');
  const goalRows = [...(goals.data?.content ?? [])].sort(byTitle);
  const taskRows = [...(tasks.data?.content ?? [])].filter(isOpen).sort(byTitle);
  // Kept in last-updated order (most recent first) when not searching.
  const resourceRows = recent > 0 || searching ? resources.data?.content ?? [] : [];

  const item = (kind: ParentKind, r: EntityRecord) => {
    const d = toDrag(kind, r);
    const rtl = dirOf(d.title) === 'rtl';
    return (
      <Box
        key={`${kind}-${r.id}`}
        draggable
        onDragStart={(e) => {
          e.dataTransfer.setData(PARENT_DRAG_TYPE, JSON.stringify(d));
          e.dataTransfer.setData('text/plain', d.title);
          e.dataTransfer.effectAllowed = 'copy';
        }}
        title={`Drag onto the calendar to plan or log time on this ${kind}`}
        dir={rtl ? 'rtl' : 'ltr'}
        sx={{
          px: 0.75, py: 0.25, mb: 0.25, fontSize: 13, borderRadius: 0.5, cursor: 'grab',
          textAlign: rtl ? 'right' : 'left', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis',
          border: 1, borderColor: 'divider', '&:hover': { bgcolor: 'action.hover' },
        }}
      >
        {PARENT_ICON[kind]} {d.title}
      </Box>
    );
  };

  const section = (label: string, kind: ParentKind, rows: EntityRecord[], loading: boolean, extra?: ReactNode) => (
    <Box sx={{ mb: 1 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5 }}>
        <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 700 }}>
          {label} ({rows.length})
        </Typography>
        {extra}
      </Box>
      {rows.map((r) => item(kind, r))}
      {!loading && rows.length === 0 && (
        <Typography variant="caption" color="text.disabled" sx={{ display: 'block' }}>
          {searching ? 'No match' : kind === 'resource' && recent === 0 ? 'Set a number to list some' : `No bookmarked ${kind}s`}
        </Typography>
      )}
    </Box>
  );

  return (
    <Box sx={{ mt: 1, display: 'flex', flexDirection: 'column', minHeight: 0, flex: 1 }}>
      <Typography variant="subtitle2" sx={{ fontWeight: 700 }}>Drag onto the calendar</Typography>
      <TextField
        size="small"
        variant="standard"
        placeholder="2+ letters searches goals, tasks, resources"
        value={input}
        onChange={(e) => setInput(e.target.value)}
        inputProps={{ dir: 'auto' }}
        sx={{ mb: 0.5 }}
      />
      <Box sx={{ overflow: 'auto', flex: 1, minHeight: 0 }}>
        {section(searching ? 'Goals' : 'Bookmarked goals', 'goal', goalRows, goals.isLoading)}
        {section(searching ? 'Open tasks' : 'Bookmarked open tasks', 'task', taskRows, tasks.isLoading)}
        {section(searching ? 'Resources' : 'Recently updated bookmarked resources', 'resource', resourceRows, resources.isLoading,
          !searching && (
            <TextField
              type="number"
              variant="standard"
              size="small"
              value={recent}
              onChange={(e) => onRecent(Math.max(0, Math.min(100, Math.floor(Number(e.target.value) || 0))))}
              inputProps={{ min: 0, max: 100, title: 'How many to list (0 hides them)', style: { width: 36, fontSize: 12, padding: 0 } }}
            />
          ))}
      </Box>
    </Box>
  );
}
