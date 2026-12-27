import { getCalendarDays, type CalDay } from '../api/client';
import { useNavigate } from 'react-router-dom';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  addDays,
  addWeeks,
  format,
  getISOWeek,
  isSameDay,
  parseISO,
  startOfDay,
  startOfWeek,
} from 'date-fns';
import {
  Box,
  Button,
  FormControlLabel,
  IconButton,
  Switch,
  MenuItem,
  Stack,
  TextField,
  ToggleButton,
  ToggleButtonGroup,
  Tooltip,
  Typography,
} from '@mui/material';
import ChevronLeft from '@mui/icons-material/ChevronLeft';
import ChevronRight from '@mui/icons-material/ChevronRight';
import { DateCalendar } from '@mui/x-date-pickers/DateCalendar';
import {
  CalendarEvent,
  getCalendarEvents,
  getEntity,
  materialiseOccurrence,
  skipOccurrence,
  updateEntity,
} from '../api/client';
import { lookupStyle } from '../components/statusStyle';
import { SideNav } from '../components/SideNav';
import { EventDialog } from '../components/EventDialog';
import { DayFeed } from '../components/DayFeed';
import { CalendarParentPalette, PARENT_DRAG_TYPE, type ParentDrag } from '../components/CalendarParentPalette';
import { useModules } from '../hooks/useModules';
import { useAuth } from '../hooks/useAuth';
import { useCalendarPrefs } from '../hooks/useCalendarPrefs';
import { laneLayout, visibleHours } from '../util/calendarLanes';
import { useHour12 } from '../hooks/useHour12';
import { fmtHour, fmtMinutes, fmtTime } from '../util/clock';

const SLOT_PX = 26;
const GUTTER = 56;
/** Fallback block colour when an entry has no type (or its type has no configured colour). */
const MODULE_COLOR: Record<string, string> = {
  planners: '#0078d4',
  journals: '#8764b8',
  // Sprints are a third kind of thing on the same grid — a committed block of work rather than an
  // entry — so they get their own colour and their own border style (see eventStyle).
  sprints: '#107c41',
};

/**
 * An event's block styling. Colour comes from the entry's own TYPE (the same chip colour configured
 * on the Parameters page), so the calendar reads by category rather than by module. Journal and
 * planner types are separate lookups that can share a name/colour, so module identity is carried by
 * a second, non-colour channel instead: planners get a dashed border, journals a solid one, and
 * sprints a doubled one. Sprints have no type lookup, so they always take their module colour.
 */
function eventStyle(ev: CalendarEvent) {
  const typed = ev.typeName ? lookupStyle({ id: ev.typeId ?? 0, name: ev.typeName, style: ev.typeStyle }) : {};
  const bg = typed.backgroundColor ?? MODULE_COLOR[ev.module] ?? 'primary.main';
  return {
    bgcolor: bg,
    // Type colours are pastels meant for chips, so ink on them rather than the white used for the
    // saturated module fallback.
    color: typed.backgroundColor ? (typed.color ?? 'rgba(0,0,0,0.82)') : '#fff',
    border: '2px',
    borderStyle: ev.module === 'planners' ? 'dashed' : ev.module === 'sprints' ? 'double' : 'solid',
    borderColor: 'rgba(0,0,0,0.38)',
  };
}

function ymd(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(
    d.getDate(),
  ).padStart(2, '0')}`;
}

/** Local (no-timezone-shift) "yyyy-MM-ddTHH:mm:ss" — matches EventDialog's convention so the
 *  server (which stores LocalDateTime) gets exactly the wall-clock time shown on the grid. */
function toLocalDateTimeString(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(
    d.getMinutes(),
  )}:00`;
}

/**
 * A stable React key / identity for an event. A virtual occurrence has no id — every one of them
 * would key as `planners-null` — so the series slot stands in for it.
 */
function eventKey(ev: CalendarEvent): string {
  return ev.id != null ? `${ev.module}-${ev.id}` : `${ev.module}-s${ev.seriesId}-${ev.recurrenceId}`;
}

/**
 * The record id behind an event, materialising the occurrence first if it doesn't have one yet.
 * This is the single place the "materialise on touch" rule is applied on the client: everything
 * that needs an id — opening, resizing — goes through here, so a recurring habit costs one row for
 * the rule plus one per occurrence actually acted on. The call is idempotent server-side, so no
 * bookkeeping is needed about what has already been materialised.
 */
async function resolveId(ev: CalendarEvent): Promise<number | null> {
  if (ev.id != null) return ev.id;
  if (ev.seriesId == null || !ev.recurrenceId) return null;
  const row = await materialiseOccurrence(ev.seriesId, ev.recurrenceId);
  return row.id;
}

/** Free strips left and right of the events in a day column, to select a new slot beside one. */
const EVENT_MARGIN_L = '10px';
const EVENT_MARGIN_R = 'max(28px, 15%)';

/** An in-progress edge-drag on an existing event: which edge, and the live (snapped) preview. */
interface ResizeState {
  ev: CalendarEvent;
  day: Date;
  edge: 'start' | 'end';
  startClientY: number;
  origStartMin: number; // minutes-of-day, at drag start
  origEndMin: number;
  previewStartMin: number; // minutes-of-day, live during drag
  previewEndMin: number;
  moved: boolean; // true once the pointer has actually moved — suppresses the click-to-open
}

export function CalendarPage() {
  const hour12 = useHour12();
  const qc = useQueryClient();
  const { canWriteContent } = useAuth();
  const navigate = useNavigate();
  const { prefs, update } = useCalendarPrefs();
  const { enabled: enabledModules } = useModules();
  const enabledKeys = useMemo(() => (enabledModules.length ? new Set(enabledModules.map((m) => m.moduleKey)) : null), [enabledModules]);
  const isFeed = prefs.view === 'feed';
  const [anchor, setAnchor] = useState<Date>(new Date());
  const [slot, setSlot] = useState<{ start: Date; end: Date; parent?: ParentDrag } | null>(null);
  // Ticks the "now" line (and the today header highlight) forward without a page reload.
  const [now, setNow] = useState<Date>(new Date());
  useEffect(() => {
    const id = window.setInterval(() => setNow(new Date()), 30_000);
    return () => window.clearInterval(id);
  }, []);
  // Click-drag selection across adjacent slots in one day column.
  const [drag, setDrag] = useState<{ day: Date; startRow: number; endRow: number } | null>(null);
  // Edge-drag resize of an existing event (see ResizeState above).
  const [resize, setResize] = useState<ResizeState | null>(null);
  const resizeRef = useRef<ResizeState | null>(null);
  // A bookmarked goal / task dragged in from the palette: the slot it's over.
  const [dropAt, setDropAt] = useState<{ day: Date; row: number } | null>(null);

  const days = useMemo<Date[]>(() => {
    if (prefs.view !== 'week') return [anchor];
    const monday = startOfWeek(anchor, { weekStartsOn: 1 });
    return Array.from({ length: 7 }, (_, i) => addDays(monday, i));
  }, [anchor, prefs.view]);

  const rangeFrom = days[0];
  const rangeTo = days[days.length - 1];

  const { data } = useQuery({
    queryKey: ['calendar-events', ymd(rangeFrom), ymd(rangeTo)],
    queryFn: () => getCalendarEvents(ymd(rangeFrom), ymd(rangeTo)),
  });
  const events = data ?? [];
  const calDays = useQuery({
    queryKey: ['calendar-days', ymd(rangeFrom), ymd(rangeTo)],
    queryFn: () => getCalendarDays(ymd(rangeFrom), ymd(rangeTo)),
    enabled: prefs.threeCalendars,
    staleTime: 3_600_000,
  });
  const calByDate = useMemo(() => new Map((calDays.data?.days ?? []).map((d) => [d.date, d])), [calDays.data]);

  // The grid's hours: From–To, widened to take in this range's timed events, so an evening entry
  // after "To" is drawn on the grid rather than spilling under it.
  const hours = useMemo(
    () =>
      visibleHours(
        prefs.startHour,
        prefs.endHour,
        events.filter((e) => !isMultiDay(e)).map((e) => {
          const s = parseISO(e.start);
          const startMin = s.getHours() * 60 + s.getMinutes();
          const en = e.end ? parseISO(e.end) : null;
          return { startMin, endMin: en ? en.getHours() * 60 + en.getMinutes() : startMin + prefs.slotMinutes };
        }),
      ),
    [events, prefs.startHour, prefs.endHour, prefs.slotMinutes],
  );
  const viewStart = hours.start;
  const viewEnd = hours.end;
  const rows = Math.max(1, ((viewEnd - viewStart) * 60) / prefs.slotMinutes);
  const colHeight = rows * SLOT_PX;

  const navStep = (dir: 1 | -1) =>
    setAnchor((a) => (prefs.view !== 'week' ? addDays(a, dir) : addWeeks(a, dir)));

  // Open the event dialog for rows [loRow, hiRowExclusive) of a day — a single slot is one row.
  const openRange = useCallback(
    (day: Date, loRow: number, hiRowExclusive: number) => {
      if (!canWriteContent) return; // read-only users can't create calendar entries
      const startMin = viewStart * 60 + loRow * prefs.slotMinutes;
      const endMin = viewStart * 60 + hiRowExclusive * prefs.slotMinutes;
      const start = new Date(day);
      start.setHours(Math.floor(startMin / 60), startMin % 60, 0, 0);
      const end = new Date(day);
      end.setHours(Math.floor(endMin / 60), endMin % 60, 0, 0);
      setSlot({ start, end });
    },
    [viewStart, prefs.slotMinutes, canWriteContent],
  );

  // Persist a resized event's new start/end. The generic PUT applies every DTO field, so the
  // record is re-fetched first and only startDate/endDate are changed on top of it (same pattern
  // DetailPane uses for its star/urgent toggles) — a partial body would null out everything else.
  //
  // A virtual occurrence has no record to PUT, so resizing one materialises it first: dragging an
  // occurrence to a different time is exactly the "touch" the model waits for.
  const commitResize = useCallback(
    async (r: ResizeState) => {
      const id = await resolveId(r.ev);
      if (id == null) return;
      const full = await getEntity(r.ev.module, id);
      const start = new Date(r.day);
      start.setHours(Math.floor(r.previewStartMin / 60), r.previewStartMin % 60, 0, 0);
      const end = new Date(r.day);
      end.setHours(Math.floor(r.previewEndMin / 60), r.previewEndMin % 60, 0, 0);
      await updateEntity(r.ev.module, id, {
        ...full,
        startDate: toLocalDateTimeString(start),
        endDate: toLocalDateTimeString(end),
      });
      qc.invalidateQueries({ queryKey: ['calendar-events'] });
    },
    [qc],
  );

  // Drop a goal / task / resource on a slot: the usual new-entry form for an hour there, linked to it (and,
  // for a task, to the task's goal).
  const rowAt = (e: React.DragEvent<HTMLElement>) => {
    const rect = e.currentTarget.getBoundingClientRect();
    return Math.max(0, Math.min(rows - 1, Math.floor((e.clientY - rect.top) / SLOT_PX)));
  };
  const dropParent = (day: Date, row: number, d: ParentDrag) => {
    if (!canWriteContent) return;
    const startMin = viewStart * 60 + row * prefs.slotMinutes;
    const start = new Date(day);
    start.setHours(Math.floor(startMin / 60), startMin % 60, 0, 0);
    setSlot({ start, end: new Date(start.getTime() + 60 * 60_000), parent: d });
  };

  // Begin dragging an event's top (start) or bottom (end) edge. Mirrors AppShell's pane-resize
  // pattern: a single mousedown wires up its own window mousemove/mouseup pair (rather than an
  // effect keyed on drag state, which would tear down and re-add the listeners on every tick).
  const startEventResize = useCallback(
    (edge: 'start' | 'end', day: Date, ev: CalendarEvent, e: React.MouseEvent) => {
      if (!canWriteContent) return;
      e.preventDefault();
      e.stopPropagation();
      const start = parseISO(ev.start);
      const end = ev.end ? parseISO(ev.end) : new Date(start.getTime() + prefs.slotMinutes * 60_000);
      const origStartMin = start.getHours() * 60 + start.getMinutes();
      const origEndMin = end.getHours() * 60 + end.getMinutes();
      const startClientY = e.clientY;
      const dayStartMin = viewStart * 60;
      const dayEndMin = viewEnd * 60;
      const state: ResizeState = {
        ev, day, edge, startClientY, origStartMin, origEndMin,
        previewStartMin: origStartMin,
        previewEndMin: origEndMin,
        moved: false,
      };
      resizeRef.current = state;
      setResize(state);

      const onMove = (ev2: MouseEvent) => {
        const r = resizeRef.current;
        if (!r) return;
        const deltaMin = Math.round((ev2.clientY - startClientY) / SLOT_PX) * prefs.slotMinutes;
        const next: ResizeState =
          edge === 'start'
            ? { ...r, previewStartMin: Math.min(Math.max(dayStartMin, origStartMin + deltaMin), origEndMin - prefs.slotMinutes), moved: true }
            : { ...r, previewEndMin: Math.max(Math.min(dayEndMin, origEndMin + deltaMin), origStartMin + prefs.slotMinutes), moved: true };
        resizeRef.current = next;
        setResize(next);
      };
      const onUp = () => {
        window.removeEventListener('mousemove', onMove);
        window.removeEventListener('mouseup', onUp);
        const r = resizeRef.current;
        resizeRef.current = null;
        setResize(null);
        if (r && r.moved) commitResize(r);
      };
      window.addEventListener('mousemove', onMove);
      window.addEventListener('mouseup', onUp);
    },
    [canWriteContent, prefs.slotMinutes, viewStart, viewEnd, commitResize],
  );

  // Finish a drag on mouse-up (anywhere): turn the selected row span into a new event.
  useEffect(() => {
    if (!drag) return;
    const onUp = () => {
      setDrag((d) => {
        if (d) {
          const lo = Math.min(d.startRow, d.endRow);
          const hi = Math.max(d.startRow, d.endRow);
          openRange(d.day, lo, hi + 1);
        }
        return null;
      });
    };
    window.addEventListener('mouseup', onUp);
    return () => window.removeEventListener('mouseup', onUp);
  }, [drag, openRange]);

  return (
    <Box sx={{ display: 'flex', height: '100vh', overflow: 'hidden' }}>
      <SideNav />
      <Box sx={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
        {/* Toolbar */}
        <Stack
          direction="row"
          spacing={1.5}
          alignItems="center"
          sx={{ p: 1.5, borderBottom: 1, borderColor: 'divider', flexWrap: 'wrap' }}
          useFlexGap
        >
          <IconButton onClick={() => navStep(-1)} size="small">
            <ChevronLeft />
          </IconButton>
          <Button size="small" onClick={() => setAnchor(new Date())}>
            Today
          </Button>
          <IconButton onClick={() => navStep(1)} size="small">
            <ChevronRight />
          </IconButton>
          <Typography variant="h6" sx={{ fontWeight: 700, minWidth: 220 }}>
            {prefs.view === 'week' ? `${format(rangeFrom, 'MMM d')} – ${format(rangeTo, 'MMM d, yyyy')}` : format(rangeFrom, 'EEE, MMM d, yyyy')}
            <Typography component="span" variant="body2" color="text.secondary" sx={{ ml: 1 }}>
              · ISO week {getISOWeek(rangeFrom)}
            </Typography>
          </Typography>

          <Box sx={{ flex: 1 }} />

          <ToggleButtonGroup
            size="small"
            exclusive
            value={prefs.view}
            onChange={(_, v) => v && update({ view: v })}
          >
            <ToggleButton value="week">Week</ToggleButton>
            <ToggleButton value="day">Day</ToggleButton>
            <Tooltip title="Everything added on the day, in the order it was added">
              <ToggleButton value="feed">Feed</ToggleButton>
            </Tooltip>
          </ToggleButtonGroup>

          {!isFeed && (<>
          <TextField
            select
            size="small"
            label="Slot"
            value={prefs.slotMinutes}
            onChange={(e) => update({ slotMinutes: Number(e.target.value) as 15 | 30 | 60 })}
            sx={{ width: 90 }}
          >
            <MenuItem value={15}>15 min</MenuItem>
            <MenuItem value={30}>30 min</MenuItem>
            <MenuItem value={60}>60 min</MenuItem>
          </TextField>
          <TextField
            select
            size="small"
            label="From"
            value={prefs.startHour}
            onChange={(e) => update({ startHour: Number(e.target.value) })}
            sx={{ width: 90 }}
          >
            {Array.from({ length: 24 }, (_, h) => (
              <MenuItem key={h} value={h} disabled={h >= prefs.endHour}>
                {fmtHour(h, hour12)}
              </MenuItem>
            ))}
          </TextField>
          <TextField
            select
            size="small"
            label="To"
            value={prefs.endHour}
            onChange={(e) => update({ endHour: Number(e.target.value) })}
            sx={{ width: 90 }}
          >
            {Array.from({ length: 24 }, (_, h) => h + 1).map((h) => (
              <MenuItem key={h} value={h} disabled={h <= prefs.startHour}>
                {fmtHour(h, hour12)}
              </MenuItem>
            ))}
          </TextField>
          </>)}
          <Tooltip title="Each day's Shamsi and Hijri dates, and Iran's official occasions (Persian and Arabic)">
            <FormControlLabel
              sx={{ ml: 0.5 }}
              control={<Switch size="small" checked={prefs.threeCalendars} onChange={(e) => update({ threeCalendars: e.target.checked })} />}
              label={<Typography sx={{ fontSize: 13 }}>Shamsi · Hijri</Typography>}
            />
          </Tooltip>
        </Stack>

        {/* Grid + overview */}
        <Box sx={{ flex: 1, display: 'flex', overflow: 'hidden' }}>
          {isFeed ? (
            <Box sx={{ flex: 1, overflow: 'auto' }}>
              <DayFeed
                day={anchor}
                onDay={setAnchor}
                hidden={prefs.feedHidden ?? []}
                onHidden={(h) => update({ feedHidden: h })}
                enabledModules={enabledKeys}
                dates={prefs.threeCalendars && calByDate.get(ymd(anchor)) ? <DayDates day={calByDate.get(ymd(anchor))!} /> : undefined}
              />
            </Box>
          ) : (
          <Box sx={{ flex: 1, overflow: 'auto' }}>
            {/* Day headers */}
            <Box sx={{ display: 'flex', position: 'sticky', top: 0, bgcolor: 'background.paper', zIndex: 2 }}>
              <Box sx={{ width: GUTTER, flexShrink: 0 }} />
              {days.map((d) => (
                <Box
                  key={d.toISOString()}
                  sx={{
                    flex: 1,
                    textAlign: 'center',
                    py: 1,
                    borderBottom: 1,
                    borderLeft: 1,
                    borderColor: 'divider',
                    bgcolor: isSameDay(d, now) ? 'action.hover' : undefined,
                  }}
                >
                  <Typography variant="caption" color="text.secondary">
                    {format(d, 'EEE')}
                  </Typography>
                  <Typography variant="subtitle2" sx={{ fontWeight: 700, color: calByDate.get(ymd(d))?.holiday ? 'error.main' : undefined }}>
                    {format(d, 'd')}
                  </Typography>
                  {prefs.threeCalendars && calByDate.get(ymd(d)) && <DayDates day={calByDate.get(ymd(d))!} />}
                  {spanningEvents(events, d).map((ev) => (
                    <Tooltip key={eventKey(ev)} title={`${moduleSymbol(ev.module)} ${ev.title} (${format(parseISO(ev.start), 'd MMM')} – ${format(parseISO(ev.end!), 'd MMM')})`}>
                      <Box
                        onClick={() => {
                          if (ev.module === 'sprints') navigate('/sprints');
                          else if (ev.id != null) window.open(`/read/${ev.module}/${ev.id}`, '_blank', 'noopener');
                        }}
                        sx={{
                          ...eventStyle(ev),
                          mt: 0.5,
                          mx: 0.5,
                          px: 0.5,
                          fontSize: 12,
                          lineHeight: '18px',
                          borderRadius: 0.5,
                          overflow: 'hidden',
                          whiteSpace: 'nowrap',
                          textOverflow: 'ellipsis',
                          cursor: 'pointer',
                          textAlign: 'start',
                        }}
                      >
                        {ev.title}
                      </Box>
                    </Tooltip>
                  ))}
                </Box>
              ))}
            </Box>

            {/* Time grid (pt leaves room so the first hour label isn't clipped) */}
            <Box sx={{ display: 'flex', pt: '9px' }}>
              {/* Time gutter */}
              <Box sx={{ width: GUTTER, flexShrink: 0 }}>
                {Array.from({ length: rows }, (_, i) => {
                  const mins = viewStart * 60 + i * prefs.slotMinutes;
                  const onHour = mins % 60 === 0;
                  return (
                    <Box
                      key={i}
                      sx={{ height: SLOT_PX, position: 'relative', pr: 1 }}
                    >
                      {onHour && (
                        <Typography
                          variant="caption"
                          color="text.secondary"
                          sx={{
                            position: 'absolute',
                            top: 0,
                            right: 6,
                            transform: 'translateY(-50%)',
                            whiteSpace: 'nowrap',
                            lineHeight: 1,
                          }}
                        >
                          {fmtHour(Math.floor(mins / 60), hour12)}
                        </Typography>
                      )}
                    </Box>
                  );
                })}
              </Box>

              {/* Day columns */}
              {days.map((day) => (
                <Box
                  key={day.toISOString()}
                  onDragOver={(e) => {
                    if (!canWriteContent || !e.dataTransfer.types.includes(PARENT_DRAG_TYPE)) return;
                    e.preventDefault();
                    e.dataTransfer.dropEffect = 'copy';
                    const row = rowAt(e);
                    setDropAt((p) => (p && isSameDay(p.day, day) && p.row === row ? p : { day, row }));
                  }}
                  onDragLeave={(e) => {
                    if (!e.currentTarget.contains(e.relatedTarget as Node)) setDropAt(null);
                  }}
                  onDrop={(e) => {
                    const raw = e.dataTransfer.getData(PARENT_DRAG_TYPE);
                    setDropAt(null);
                    if (!raw || !canWriteContent) return;
                    e.preventDefault();
                    dropParent(day, rowAt(e), JSON.parse(raw) as ParentDrag);
                  }}
                  sx={{
                    flex: 1,
                    position: 'relative',
                    height: colHeight,
                    borderLeft: 1,
                    borderColor: 'divider',
                  }}
                >
                  {Array.from({ length: rows }, (_, i) => (
                    <Box
                      key={i}
                      onMouseDown={(e) => {
                        e.preventDefault();
                        setDrag({ day, startRow: i, endRow: i });
                      }}
                      onMouseEnter={() =>
                        setDrag((d) => (d && isSameDay(d.day, day) ? { ...d, endRow: i } : d))
                      }
                      sx={{
                        height: SLOT_PX,
                        borderTop: 1,
                        borderColor: (i * prefs.slotMinutes) % 60 === 0 ? 'divider' : 'grey.100',
                        cursor: 'pointer',
                        userSelect: 'none',
                        '&:hover': { bgcolor: 'action.hover' },
                      }}
                    />
                  ))}
                  {dropAt && isSameDay(dropAt.day, day) && (
                    <Box
                      sx={{
                        position: 'absolute', left: 2, right: 2, zIndex: 3, pointerEvents: 'none',
                        top: dropAt.row * SLOT_PX,
                        height: Math.min(rows - dropAt.row, Math.round(60 / prefs.slotMinutes)) * SLOT_PX,
                        border: 2, borderStyle: 'dashed', borderColor: 'secondary.main', borderRadius: 1,
                        bgcolor: 'secondary.main', opacity: 0.25,
                      }}
                    />
                  )}
                  {drag && isSameDay(drag.day, day) && (
                    <Box
                      sx={{
                        position: 'absolute',
                        left: 2,
                        right: 2,
                        top: Math.min(drag.startRow, drag.endRow) * SLOT_PX,
                        height: (Math.abs(drag.endRow - drag.startRow) + 1) * SLOT_PX,
                        bgcolor: 'primary.main',
                        opacity: 0.22,
                        borderRadius: 1,
                        pointerEvents: 'none',
                      }}
                    />
                  )}
                  {(() => {
                    const dayEvents = eventsForDay(events, day);
                    const lanes = laneLayout(
                      dayEvents.map((ev) => {
                        const s0 = parseISO(ev.start);
                        const startMin = s0.getHours() * 60 + s0.getMinutes();
                        const e0 = ev.end ? parseISO(ev.end) : null;
                        const endMin = e0 ? e0.getHours() * 60 + e0.getMinutes() : startMin;
                        // As drawn: at least one slot tall.
                        return { key: eventKey(ev), start: startMin, end: Math.max(endMin, startMin + Math.max(15, prefs.slotMinutes)) };
                      }),
                    );
                    return dayEvents.map((ev) => {
                    const isResizing =
                      resize && eventKey(resize.ev) === eventKey(ev) ? resize : null;
                    return (
                      <EventBlock
                        key={eventKey(ev)}
                        ev={ev}
                        startHour={viewStart}
                        slotMinutes={prefs.slotMinutes}
                        lane={lanes.get(eventKey(ev))?.lane ?? 0}
                        lanes={lanes.get(eventKey(ev))?.lanes ?? 1}
                        selecting={drag != null}
                        canResize={canWriteContent}
                        preview={isResizing}
                        onResizeStart={(edge, e) => startEventResize(edge, day, ev, e)}
                        onClick={async () => {
                          // A sprint has no /read page — it isn't a record you read, it's a board
                          // you work, so it opens on the Sprints page instead.
                          if (ev.module === 'sprints') {
                            navigate('/sprints');
                            return;
                          }
                          // Opening a virtual occurrence gives it a record — /read needs an id, and
                          // opening one is a deliberate act, not incidental browsing.
                          const id = await resolveId(ev);
                          if (id == null) return;
                          if (ev.virtual) qc.invalidateQueries({ queryKey: ['calendar-events'] });
                          window.open(`/read/${ev.module}/${id}`, '_blank', 'noopener');
                        }}
                        onSkip={
                          canWriteContent && ev.seriesId != null && ev.recurrenceId
                            ? async () => {
                                await skipOccurrence(ev.seriesId!, ev.recurrenceId!);
                                qc.invalidateQueries({ queryKey: ['calendar-events'] });
                              }
                            : undefined
                        }
                      />
                    );
                    });
                  })()}
                  <NowIndicator
                    day={day}
                    now={now}
                    startHour={viewStart}
                    endHour={viewEnd}
                    slotMinutes={prefs.slotMinutes}
                  />
                </Box>
              ))}
            </Box>
          </Box>
          )}

          {/* Mini-calendar overview */}
          <Box sx={{ width: 300, flexShrink: 0, borderLeft: 1, borderColor: 'divider', p: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
            <DateCalendar
              value={anchor}
              onChange={(d) => d && setAnchor(d as Date)}
              sx={{ width: 290, flexShrink: 0 }}
            />
            {!isFeed && canWriteContent && (
              <CalendarParentPalette recent={prefs.recentResources ?? 7} onRecent={(n) => update({ recentResources: n })} />
            )}
          </Box>
        </Box>
      </Box>

      {slot && (
        <EventDialog
          open
          start={slot.start}
          end={slot.end}
          parent={slot.parent}
          onClose={() => setSlot(null)}
          onCreated={() => setSlot(null)}
        />
      )}
    </Box>
  );
}

/** Ends on a later day than it starts — a sprint, typically. */
function isMultiDay(e: CalendarEvent): boolean {
  return !!e.end && !isSameDay(parseISO(e.start), parseISO(e.end));
}

/** Timed events starting on `day`. Multi-day ones are left out: as a block they ran from their
 * start time off the bottom of the first day; they are shown in the strip under the day headers. */
function eventsForDay(events: CalendarEvent[], day: Date): CalendarEvent[] {
  return events.filter((e) => !isMultiDay(e) && isSameDay(parseISO(e.start), day));
}

/** Multi-day events covering `day`, for the strip under the day headers. */
function spanningEvents(events: CalendarEvent[], day: Date): CalendarEvent[] {
  const d0 = startOfDay(day).getTime();
  return events.filter(
    (e) => isMultiDay(e) && startOfDay(parseISO(e.start)).getTime() <= d0 && startOfDay(parseISO(e.end!)).getTime() >= d0,
  );
}

/** Thin red "current time" bar, auto-advancing (see the 30s tick in CalendarPage), on today's
 * column. Outside the visible hours it stays, pinned dashed to the top or bottom edge with the time
 * and an arrow, rather than vanishing — which read as the line being gone. */
function NowIndicator({
  day,
  now,
  startHour,
  endHour,
  slotMinutes,
}: {
  day: Date;
  now: Date;
  startHour: number;
  endHour: number;
  slotMinutes: number;
}) {
  const hour12 = useHour12();
  if (!isSameDay(day, now)) return null;
  const minutesFromStart = now.getHours() * 60 + now.getMinutes() - startHour * 60;
  const span = (endHour - startHour) * 60;
  const before = minutesFromStart < 0;
  const after = minutesFromStart > span;
  const top = (Math.min(Math.max(minutesFromStart, 0), span) / slotMinutes) * SLOT_PX;

  return (
    <Box
      sx={{
        position: 'absolute',
        left: 0,
        right: 0,
        top: top - 1,
        ...(before || after
          ? { height: 0, borderTop: '2px dashed', borderColor: 'error.main' }
          : { height: 2, bgcolor: 'error.main' }),
        zIndex: 3,
        pointerEvents: 'none',
      }}
    >
      {(before || after) && (
        <Box
          sx={{
            position: 'absolute',
            right: 4,
            ...(before ? { top: 2 } : { bottom: 2 }),
            px: 0.5,
            fontSize: 11,
            fontWeight: 700,
            lineHeight: 1.4,
            color: 'error.main',
            bgcolor: 'background.paper',
            borderRadius: 0.5,
          }}
        >
          {fmtTime(now, hour12)} {before ? '▲' : '▼'}
        </Box>
      )}
      <Box
        sx={{
          position: 'absolute',
          left: -4,
          top: -3,
          width: 8,
          height: 8,
          borderRadius: '50%',
          bgcolor: 'error.main',
        }}
      />
    </Box>
  );
}

function EventBlock({
  ev,
  startHour,
  slotMinutes,
  canResize,
  preview,
  onResizeStart,
  onClick,
  onSkip,
  lane = 0,
  lanes = 1,
  selecting = false,
}: {
  /** A new range is being drag-selected in the grid. */
  selecting?: boolean;
  ev: CalendarEvent;
  startHour: number;
  slotMinutes: number;
  /** Side by side with overlapping events: this one's lane of `lanes` (calendarLanes.ts). */
  lane?: number;
  lanes?: number;
  canResize: boolean;
  preview: ResizeState | null;
  onResizeStart: (edge: 'start' | 'end', e: React.MouseEvent) => void;
  onClick: () => void;
  /** Present only on an occurrence of a recurring series: drop this one occurrence. */
  onSkip?: () => void;
}) {
  const hour12 = useHour12();
  const start = parseISO(ev.start);
  const end = ev.end ? parseISO(ev.end) : new Date(start.getTime() + slotMinutes * 60_000);
  // While this event's edge is being dragged, render the live (snapped) preview span instead of
  // its saved start/end — committed to the server only on mouse-up.
  const startMin = preview ? preview.previewStartMin : start.getHours() * 60 + start.getMinutes();
  const endMin = preview ? preview.previewEndMin : end.getHours() * 60 + end.getMinutes();
  const minutesFromStart = startMin - startHour * 60;
  const durationMin = Math.max(15, endMin - startMin);
  const top = Math.max(0, (minutesFromStart / slotMinutes) * SLOT_PX);
  const height = Math.max(SLOT_PX - 2, (durationMin / slotMinutes) * SLOT_PX - 2);

  return (
    <Tooltip
      title={
        <Box dir="auto">
          <Typography variant="body2" sx={{ fontWeight: 700 }}>
            <Box component="span" title={MODULE_SYMBOL_LABEL[ev.module]} sx={{ fontFamily: 'monospace', opacity: 0.85 }}>
              {moduleSymbol(ev.module)}
            </Box>{' '}
            {ev.title} ({fmtTime(start, hour12)})
          </Typography>
          {ev.seriesId != null && (
            <Typography variant="caption" sx={{ display: 'block' }}>
              {ev.virtual
                ? 'Repeat — opening or moving it makes it a record of its own'
                : 'One occurrence of a repeating plan'}
            </Typography>
          )}
          {ev.description && ev.description !== '?' && (
            <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>
              {ev.description}
            </Typography>
          )}
        </Box>
      }
      disableHoverListener={!!preview}
    >
      <Box
        onClick={() => {
          if (preview?.moved) return; // a just-finished drag shouldn't also open the record
          onClick();
        }}
        dir="auto"
        sx={{
          position: 'absolute',
          top,
          // Events keep a free strip on both sides of the day column (EVENT_MARGIN_L / _R): the
          // slots there stay clickable, so a new, overlapping event can be selected beside one.
          left: `calc(${EVENT_MARGIN_L} + (100% - ${EVENT_MARGIN_L} - ${EVENT_MARGIN_R}) * ${lane / lanes} + 1px)`,
          width: `calc((100% - ${EVENT_MARGIN_L} - ${EVENT_MARGIN_R}) / ${lanes} - 2px)`,
          // While a new range is being dragged out, let it pass over events.
          pointerEvents: selecting ? 'none' : undefined,
          height,
          ...eventStyle(ev),
          borderRadius: 1,
          px: 0.5,
          py: 0.25,
          fontSize: 12,
          overflow: 'hidden',
          cursor: 'pointer',
          opacity: preview ? 0.85 : 1,
          '&:hover': { filter: 'brightness(1.1)' },
          '&:hover .event-resize-handle': { opacity: 1 },
          '&:hover .event-skip': { opacity: 1 },
        }}
      >
        {onSkip && (
          <Box
            className="event-skip"
            component="span"
            title="Remove just this occurrence"
            onClick={(e) => {
              e.stopPropagation(); // the block itself opens the record
              onSkip();
            }}
            sx={{
              position: 'absolute',
              top: 0,
              right: 2,
              opacity: 0,
              px: 0.5,
              lineHeight: 1.2,
              fontWeight: 700,
              cursor: 'pointer',
              '&:hover': { bgcolor: 'rgba(255,255,255,0.45)', borderRadius: 0.5 },
            }}
          >
            ×
          </Box>
        )}
        {canResize && (
          <>
            <Box
              className="event-resize-handle"
              onMouseDown={(e) => onResizeStart('start', e)}
              sx={{
                position: 'absolute',
                top: 0,
                left: 0,
                right: 0,
                height: 6,
                cursor: 'ns-resize',
                opacity: 0,
                '&:hover': { bgcolor: 'rgba(255,255,255,0.5)' },
              }}
            />
            <Box
              className="event-resize-handle"
              onMouseDown={(e) => onResizeStart('end', e)}
              sx={{
                position: 'absolute',
                bottom: 0,
                left: 0,
                right: 0,
                height: 6,
                cursor: 'ns-resize',
                opacity: 0,
                '&:hover': { bgcolor: 'rgba(255,255,255,0.5)' },
              }}
            />
          </>
        )}
        {ev.seriesId != null && <span title="Repeats">⟳ </span>}
        {fmtMinutes(startMin, hour12)} {ev.title}
      </Box>
    </Tooltip>
  );
}

const FA_DIGITS = (n: number) => String(n).replace(/[0-9]/g, (c) => '۰۱۲۳۴۵۶۷۸۹'[Number(c)]);
const AR_DIGITS = (n: number) => String(n).replace(/[0-9]/g, (c) => '٠١٢٣٤٥٦٧٨٩'[Number(c)]);

/**
 * Under a day's number: its Shamsi date (Persian) and Hijri date (Arabic), then Iran's official
 * occasions for the day — in Arabic (Persian when there is no Arabic), with the Persian in the
 * tooltip. A holiday's are in red. When the
 * official Hijri date differs from the arithmetic one shown, it is given in the tooltip.
 */
function DayDates({ day }: { day: CalDay }) {
  const h = day.hijri;
  const o = day.hijriOfficial;
  const differs = o && (o.day !== h.day || o.month !== h.month);
  return (
    <Box sx={{ mt: 0.25 }}>
      <Tooltip title={`${day.shamsi.day} ${day.shamsi.monthName} ${day.shamsi.year} · ${h.day} ${h.monthName} ${h.year}${differs ? ` (official Hijri: ${o!.day} ${o!.monthName})` : ''}`}>
        <Typography dir="rtl" sx={{ fontSize: 11, color: 'text.secondary', lineHeight: 1.4 }}>
          {FA_DIGITS(day.shamsi.day)} {day.shamsi.monthNative} · {AR_DIGITS(h.day)} {h.monthNative}
          {differs ? ' *' : ''}
        </Typography>
      </Tooltip>
      {day.occasions.map((oc, i) => (
        <Tooltip key={i} title={<Box dir="rtl" sx={{ textAlign: 'right' }}>{oc.fa}</Box>}>
          <Box
            dir="rtl"
            sx={{
              mt: 0.25,
              mx: 0.5,
              px: 0.5,
              fontSize: 11,
              lineHeight: '16px',
              textAlign: 'right',
              borderRadius: 0.5,
              bgcolor: oc.holiday ? 'error.light' : 'action.selected',
              color: oc.holiday ? 'error.contrastText' : 'text.primary',
              overflow: 'hidden',
              display: '-webkit-box',
              WebkitLineClamp: 2,
              WebkitBoxOrient: 'vertical',
            }}
          >
            {oc.ar || oc.fa}
          </Box>
        </Tooltip>
      ))}
    </Box>
  );
}

/** One letter per calendar source, shown in the event tooltips: J journal, P planner, S sprint, N local note. */
const MODULE_SYMBOL: Record<string, string> = { journals: 'J', planners: 'P', sprints: 'S', localnotes: 'N' };
const MODULE_SYMBOL_LABEL: Record<string, string> = {
  journals: 'Journal',
  planners: 'Planner',
  sprints: 'Sprint',
  localnotes: 'Local note',
};

function moduleSymbol(module: string): string {
  return `[${MODULE_SYMBOL[module] ?? '?'}]`;
}
