import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Box, Button, IconButton, Tooltip, Typography } from '@mui/material';
import { alpha } from '@mui/material/styles';
import ChevronLeft from '@mui/icons-material/ChevronLeft';
import ChevronRight from '@mui/icons-material/ChevronRight';
import { SideNav } from '../components/SideNav';
import { DiaryDay, coverUrl, exportFulltext, getDiary, getDiaryPage, saveDiaryPage } from '../api/client';
import { AuthImage } from '../components/AuthImage';
import { QUICK_NOTE_SPACE } from '../components/GlobalQuickNote';
import { errorDetail } from '../util/errors';
import { dirOf } from '../util/rtl';

/**
 * Diary: the day's summary journal (type smm), written like a page in a notes app — the days on
 * the left, the page on the right, saved as you type. The page is the journal's description; the
 * journal itself is only created on the day's first words.
 */

const SAVE_DELAY_MS = 900;

function ymd(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function parseYmd(s: string | null): Date | null {
  const m = s?.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  return m ? new Date(+m[1], +m[2] - 1, +m[3]) : null;
}

function countWords(t: string): number {
  const s = t.trim();
  return s ? s.split(/\s+/).length : 0;
}

function previewOf(t: string): string {
  for (const line of t.split('\n')) {
    const s = line.replace(/^\s*(#+|[-*+>]|\d+[.)])\s*/, '').trim();
    if (s) return s.length > 140 ? `${s.slice(0, 140)}…` : s;
  }
  return '';
}

export function DiaryPage() {
  const [params, setParams] = useSearchParams();
  const today = ymd(new Date());
  const date = parseYmd(params.get('date')) ? params.get('date')! : today;
  const selected = parseYmd(date)!;
  const [month, setMonth] = useState(() => new Date(selected.getFullYear(), selected.getMonth(), 1));

  const select = useCallback(
    (d: string) => {
      const next = new URLSearchParams(params);
      next.set('date', d);
      setParams(next, { replace: true });
      const nd = parseYmd(d)!;
      setMonth(new Date(nd.getFullYear(), nd.getMonth(), 1));
    },
    [params, setParams],
  );

  const from = ymd(month);
  const to = ymd(new Date(month.getFullYear(), month.getMonth() + 1, 0));
  const { data: written } = useQuery({ queryKey: ['diary', from, to], queryFn: () => getDiary(from, to) });

  // Every day of the month up to today, newest first; written days carry their preview.
  const days = useMemo(() => {
    const byDate = new Map((written ?? []).map((d) => [d.date, d]));
    const out: { date: string; day?: DiaryDay }[] = [];
    const last = new Date(month.getFullYear(), month.getMonth() + 1, 0);
    for (let d = last; d >= month; d = new Date(d.getFullYear(), d.getMonth(), d.getDate() - 1)) {
      const key = ymd(d);
      if (key > today && key !== date) continue;
      out.push({ date: key, day: byDate.get(key) });
    }
    return out;
  }, [written, month, today, date]);

  const shiftMonth = (n: number) => setMonth(new Date(month.getFullYear(), month.getMonth() + n, 1));
  const shiftDay = (n: number) => select(ymd(new Date(selected.getFullYear(), selected.getMonth(), selected.getDate() + n)));

  // Alt+↑ / Alt+↓: the newer / older day, as the list reads.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!e.altKey || e.ctrlKey || e.metaKey) return;
      if (e.key === 'ArrowUp') { e.preventDefault(); shiftDay(1); }
      if (e.key === 'ArrowDown') { e.preventDefault(); shiftDay(-1); }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  const monthLabel = month.toLocaleDateString(undefined, { month: 'long', year: 'numeric' });

  return (
    <Box sx={{ display: 'flex', height: '100vh', overflow: 'hidden' }}>
      <SideNav />
      {/* the days */}
      <Box
        sx={{
          width: 320,
          flexShrink: 0,
          display: 'flex',
          flexDirection: 'column',
          borderRight: 1,
          borderColor: 'divider',
          bgcolor: (t) => (t.palette.mode === 'dark' ? alpha(t.palette.common.white, 0.02) : alpha(t.palette.common.black, 0.015)),
        }}
      >
        <Box sx={{ px: 2, pt: 2, pb: 1 }}>
          <Typography variant="h6" sx={{ fontWeight: 700, mb: 0.5 }}>
            Diary
          </Typography>
          <Box sx={{ display: 'flex', alignItems: 'center' }}>
            <IconButton size="small" onClick={() => shiftMonth(-1)} aria-label="Previous month">
              <ChevronLeft fontSize="small" />
            </IconButton>
            <Typography variant="body2" sx={{ flex: 1, textAlign: 'center', fontWeight: 600 }}>
              {monthLabel}
            </Typography>
            <IconButton size="small" onClick={() => shiftMonth(1)} aria-label="Next month" disabled={ymd(month) >= today.slice(0, 8) + '01'}>
              <ChevronRight fontSize="small" />
            </IconButton>
            <Button size="small" onClick={() => select(today)} sx={{ ml: 0.5, minWidth: 0 }}>
              Today
            </Button>
          </Box>
        </Box>
        <Box sx={{ flex: 1, overflowY: 'auto' }}>
          {days.map(({ date: d, day }) => (
            <DayRow key={d} date={d} day={day} active={d === date} isToday={d === today} onClick={() => select(d)} />
          ))}
        </Box>
      </Box>
      {/* the page */}
      <Box sx={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column' }}>
        <DiaryEditor key={date} date={date} month={[from, to]} />
      </Box>
    </Box>
  );
}

function DayRow({ date, day, active, isToday, onClick }: { date: string; day?: DiaryDay; active: boolean; isToday: boolean; onClick: () => void }) {
  const d = parseYmd(date)!;
  const title = d.toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'short' });
  return (
    <Box
      onClick={onClick}
      sx={{
        px: 2,
        py: 1.25,
        cursor: 'pointer',
        borderBottom: 1,
        borderColor: 'divider',
        borderLeft: 3,
        borderLeftColor: active ? 'primary.main' : 'transparent',
        bgcolor: active ? (t) => alpha(t.palette.primary.main, 0.08) : 'transparent',
        '&:hover': { bgcolor: active ? undefined : 'action.hover' },
      }}
    >
      <Box sx={{ display: 'flex', alignItems: 'baseline', gap: 1 }}>
        <Typography variant="body2" sx={{ fontWeight: 600, flex: 1 }}>
          {title}
        </Typography>
        {isToday && (
          <Typography variant="caption" color="primary" sx={{ fontWeight: 600 }}>
            Today
          </Typography>
        )}
      </Box>
      {day && day.preview ? (
        <Typography
          variant="body2"
          color="text.secondary"
          dir={dirOf(day.preview)}
          sx={{
            textAlign: 'start',
            mt: 0.25,
            overflow: 'hidden',
            display: '-webkit-box',
            WebkitLineClamp: 2,
            WebkitBoxOrient: 'vertical',
            fontSize: '0.82rem',
          }}
        >
          {day.preview}
        </Typography>
      ) : (
        <Typography variant="caption" color="text.disabled" sx={{ fontStyle: 'italic' }}>
          {day ? 'Empty page' : 'Not written'}
        </Typography>
      )}
      {day && day.words > 0 && (
        <Typography variant="caption" color="text.disabled" sx={{ display: 'block', mt: 0.25 }}>
          {day.words} {day.words === 1 ? 'word' : 'words'}
        </Typography>
      )}
    </Box>
  );
}

type Status = 'loading' | 'idle' | 'dirty' | 'saving' | 'saved' | 'error' | 'conflict';

/** One day's page. Keyed by date, so switching days unmounts it — and an unsaved change is saved then. */
function DiaryEditor({ date, month }: { date: string; month: [string, string] }) {
  const qc = useQueryClient();
  const { data, error, refetch } = useQuery({
    queryKey: ['diary-page', date],
    queryFn: () => getDiaryPage(date),
    staleTime: 0,
    gcTime: 0,
    refetchOnWindowFocus: false,
  });
  const [text, setText] = useState('');
  const [status, setStatus] = useState<Status>('loading');
  const [message, setMessage] = useState('');
  const textRef = useRef('');
  const savedRef = useRef('');
  const versionRef = useRef<number | null>(null);
  const idRef = useRef<number | null>(null);
  const loadedRef = useRef(false);
  const timer = useRef<number | undefined>(undefined);
  const chain = useRef<Promise<void>>(Promise.resolve());
  const areaRef = useRef<HTMLTextAreaElement>(null);
  const spacerRef = useRef<HTMLDivElement>(null);

  // Take the page as loaded — once; later refetches don't overwrite what is being typed.
  useEffect(() => {
    if (!data || loadedRef.current) return;
    loadedRef.current = true;
    textRef.current = savedRef.current = data.description ?? '';
    versionRef.current = data.version;
    idRef.current = data.id;
    setText(textRef.current);
    setStatus('idle');
    requestAnimationFrame(() => {
      const a = areaRef.current;
      if (a) {
        a.focus();
        a.setSelectionRange(a.value.length, a.value.length);
      }
    });
  }, [data]);

  const save = useCallback(() => {
    window.clearTimeout(timer.current);
    chain.current = chain.current.then(async () => {
      const body = textRef.current;
      if (!loadedRef.current || body === savedRef.current) return;
      setStatus('saving');
      try {
        const res = await saveDiaryPage(date, body, versionRef.current);
        const created = idRef.current == null && res.id != null;
        savedRef.current = body;
        versionRef.current = res.version;
        idRef.current = res.id;
        setStatus(textRef.current === body ? 'saved' : 'dirty');
        // The list's row, updated in place rather than refetched on every pause in typing.
        qc.setQueryData<DiaryDay[]>(['diary', ...month], (rows) => {
          if (!rows || res.id == null) return rows;
          const row: DiaryDay = { date, id: res.id, preview: previewOf(body), words: countWords(body), lastUpdated: res.lastUpdated };
          const rest = rows.filter((r) => r.date !== date);
          return [...rest, row].sort((a, b) => b.date.localeCompare(a.date));
        });
        // A new day journal gets its repo-1 file, as a click on the day in the mini-calendar does.
        if (created && res.id != null) exportFulltext('journals', res.id, false).catch(() => {});
      } catch (e) {
        const st = (e as { response?: { status?: number } }).response?.status;
        setStatus(st === 409 ? 'conflict' : 'error');
        setMessage(errorDetail(e, 'Could not save this page.'));
      }
    });
    return chain.current;
  }, [date, month, qc]);

  const onChange = (v: string) => {
    textRef.current = v;
    setText(v);
    setStatus((s) => (s === 'conflict' ? s : 'dirty'));
    window.clearTimeout(timer.current);
    timer.current = window.setTimeout(save, SAVE_DELAY_MS);
  };

  // Leaving the day (or the page) with words not yet saved: save them now.
  useEffect(() => {
    const beforeUnload = (e: BeforeUnloadEvent) => {
      if (textRef.current !== savedRef.current) {
        save();
        e.preventDefault();
      }
    };
    window.addEventListener('beforeunload', beforeUnload);
    return () => {
      window.removeEventListener('beforeunload', beforeUnload);
      if (textRef.current !== savedRef.current) save();
    };
  }, [save]);

  // The page grows with its text, so the whole column scrolls as one sheet.
  useLayoutEffect(() => {
    const a = areaRef.current;
    if (!a) return;
    // At least the column's height (so a click anywhere below the text lands in it), and no more
    // than the text needs — so an empty or short page shows no scrollbar.
    // The 'auto' reset briefly shrinks the column's content, which clamps its scroll to the top —
    // typing at the bottom of a long page jumped to its start. Keep the scroll position across it.
    const scroller = a.parentElement;
    const column = (scroller?.clientHeight ?? 0) - (spacerRef.current?.offsetHeight ?? 0);
    const top = scroller?.scrollTop ?? 0;
    a.style.height = 'auto';
    a.style.height = `${Math.max(a.scrollHeight, column)}px`;
    if (scroller) scroller.scrollTop = top;
  }, [text]);

  const reload = async () => {
    loadedRef.current = false;
    await refetch();
  };

  const d = parseYmd(date)!;
  const heading = d.toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  const words = countWords(text);
  const statusText: Record<Status, string> = {
    loading: 'Loading…',
    idle: data?.id ? 'Saved' : 'New page',
    dirty: 'Unsaved',
    saving: 'Saving…',
    saved: 'Saved',
    error: 'Not saved',
    conflict: 'Changed elsewhere',
  };

  if (error) {
    return (
      <Box sx={{ p: 4 }}>
        <Typography color="error">{errorDetail(error, 'Could not load this day.')}</Typography>
        <Button onClick={() => refetch()} sx={{ mt: 1 }}>
          Retry
        </Button>
      </Box>
    );
  }

  return (
    <>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, px: 4, py: 1.5, borderBottom: 1, borderColor: 'divider' }}>
        {/* The day journal's cover (cover.<ext> in its repo-1 folder); hidden when there is none. */}
        {data?.id != null && (
          <AuthImage
            url={coverUrl('journals', data.id)}
            sx={{ width: 48, height: 48, objectFit: 'cover', borderRadius: 1, flexShrink: 0 }}
          />
        )}
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography variant="h6" sx={{ fontWeight: 700, lineHeight: 1.3 }} noWrap>
            {heading}
          </Typography>
          {data?.summary && (
            <Typography variant="caption" color="text.secondary" dir={dirOf(data.summary)} sx={{ display: 'block', textAlign: 'start' }} noWrap>
              {data.summary}
            </Typography>
          )}
        </Box>
        <Typography variant="caption" color="text.secondary">
          {words} {words === 1 ? 'word' : 'words'}
        </Typography>
        <Tooltip title={status === 'error' || status === 'conflict' ? message : 'Saved as you type (Ctrl+S saves now)'}>
          <Typography
            variant="caption"
            sx={{ minWidth: 92, textAlign: 'right', color: status === 'error' || status === 'conflict' ? 'error.main' : 'text.secondary' }}
          >
            {statusText[status]}
          </Typography>
        </Tooltip>
        {status === 'error' && (
          <Button size="small" onClick={() => save()}>
            Retry
          </Button>
        )}
        {status === 'conflict' && (
          <Tooltip title="Discard what is typed here and load the page as it is now saved">
            <Button size="small" color="error" onClick={reload}>
              Reload
            </Button>
          </Tooltip>
        )}
      </Box>
      <Box sx={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', alignItems: 'center' }}
          onClick={(e) => { if (e.target === e.currentTarget) areaRef.current?.focus(); }}>
        <Box
          component="textarea"
          ref={areaRef}
          value={text}
          disabled={status === 'loading'}
          dir="auto"
          spellCheck
          placeholder={status === 'loading' ? '' : 'Write about the day…'}
          onChange={(e: React.ChangeEvent<HTMLTextAreaElement>) => onChange(e.target.value)}
          onBlur={() => save()}
          onKeyDown={(e: React.KeyboardEvent<HTMLTextAreaElement>) => {
            if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
              e.preventDefault();
              save();
            }
          }}
          sx={{
            width: '100%',
            maxWidth: 820,
            flexShrink: 0,
            boxSizing: 'border-box',
            overflow: 'hidden',
            display: 'block',
            px: 4,
            py: 3,
            border: 'none',
            outline: 'none',
            resize: 'none',
            bgcolor: 'transparent',
            color: 'text.primary',
            font: 'inherit',
            fontSize: '1.05rem',
            lineHeight: 1.75,
            textAlign: 'start',
            unicodeBidi: 'plaintext',
            '&::placeholder': { color: 'text.disabled' },
          }}
        />
        {/* Room under the last line for the corner quick-add bar (open or minimised), so the end of
            the page can scroll clear of it; a sibling, so the textarea's own sizing is untouched. */}
        <Box ref={spacerRef} aria-hidden sx={{ flexShrink: 0, height: QUICK_NOTE_SPACE }} />
      </Box>
    </>
  );
}
