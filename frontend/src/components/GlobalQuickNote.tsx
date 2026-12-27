import { useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { useLocation } from 'react-router-dom';
import { Box, Paper, Snackbar } from '@mui/material';
import { QuickNoteBar } from './QuickNoteBar';

/*
 * The quick add bar (a note, or a line on today's board) on every page, not only the module pages.
 *
 * The module pages (AppShell) keep their own bar at the foot of the detail pane; every other
 * signed-in page — Kanban, Inbox, Quran, Calendar, Dashboards… — gets this copy, pinned to the
 * bottom-right corner. A page's own bar registers through [useOwnQuickNote] while it is shown, so
 * there are never two. The chrome-free views (a record read on its own, slides, the checklist screen) have none.
 */

let owners = 0;
const listeners = new Set<() => void>();
const notify = () => listeners.forEach((l) => l());
const subscribe = (l: () => void) => {
  listeners.add(l);
  return () => listeners.delete(l);
};

/** Called by every quick add bar a page shows itself (not the corner one), so the corner one stays away. */
export function useOwnQuickNote(active: boolean): void {
  useEffect(() => {
    if (!active) return;
    owners++;
    notify();
    return () => {
      owners--;
      notify();
    };
  }, [active]);
}

/** Pages shown without the app around them: no quick add there. */
const BARE = [/^\/read\//, /^\/slides/, /^\/checklists\/view/];

/** CSS variable with the space the corner bar covers at the bottom of the window (its height + the
 *  16px gap; 0px when there is none), so a page can pad its end and its last line scroll clear of it. */
export const QUICK_NOTE_SPACE = 'var(--quick-note-space, 0px)';

export function GlobalQuickNote() {
  const pageHasOwn = useSyncExternalStore(subscribe, () => owners > 0);
  const { pathname } = useLocation();
  const [toast, setToast] = useState<string | null>(null);
  const shown = !(pageHasOwn || BARE.some((r) => r.test(pathname)));
  const paperRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const root = document.documentElement.style;
    const el = paperRef.current;
    if (!shown || !el) {
      root.setProperty('--quick-note-space', '0px');
      return;
    }
    // Follows the bar as it opens, minimises or grows with its text.
    const ro = new ResizeObserver(() => root.setProperty('--quick-note-space', `${el.offsetHeight + 16}px`));
    ro.observe(el);
    return () => {
      ro.disconnect();
      root.setProperty('--quick-note-space', '0px');
    };
  }, [shown]);
  if (!shown) return null;
  return (
    <>
      <Paper
        ref={paperRef}
        elevation={6}
        sx={{
          position: 'fixed',
          right: 16,
          bottom: 16,
          width: { xs: 'calc(100vw - 32px)', sm: 440 },
          maxHeight: '60vh',
          overflow: 'auto',
          zIndex: (t) => t.zIndex.snackbar - 1,
          borderRadius: 2,
        }}
      >
        <Box sx={{ '& > div': { borderTop: 0 } }}>
          <QuickNoteBar floating onSaved={(msg) => setToast(msg)} />
        </Box>
      </Paper>
      <Snackbar
        open={!!toast}
        autoHideDuration={3000}
        onClose={() => setToast(null)}
        message={toast}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}
      />
    </>
  );
}
