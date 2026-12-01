import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  Button,
  Checkbox,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControlLabel,
  Snackbar,
  TextField,
  Typography,
} from '@mui/material';
import { createCaptures } from '../api/client';
import { errorDetail } from '../util/errors';

/** Fired (on window) to open the capture box from a button. */
export const OPEN_CAPTURE_EVENT = 'nibras:capture';

function isTyping(e: KeyboardEvent): boolean {
  const t = e.target as HTMLElement | null;
  if (!t) return false;
  return t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT' || t.isContentEditable;
}

/**
 * The work inbox's quick box: free text, saved as it was typed, to be linked to a task or goal
 * later (on the Inbox page). Opened with `w` from anywhere, or the side rail's Capture button.
 */
export function CaptureDialog() {
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [open, setOpen] = useState(false);
  const [text, setText] = useState('');
  const [perLine, setPerLine] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [done, setDone] = useState(0);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'w' || e.ctrlKey || e.metaKey || e.altKey || isTyping(e)) return;
      if (document.querySelector('.MuiDialog-root')) return; // another dialog owns the keyboard
      e.preventDefault();
      setOpen(true);
    };
    const onOpen = () => setOpen(true);
    window.addEventListener('keydown', onKey);
    window.addEventListener(OPEN_CAPTURE_EVENT, onOpen);
    return () => {
      window.removeEventListener('keydown', onKey);
      window.removeEventListener(OPEN_CAPTURE_EVENT, onOpen);
    };
  }, []);

  const lines = text.split('\n').filter((l) => l.trim()).length;

  const save = async () => {
    if (!text.trim() || busy) return;
    setBusy(true);
    setError('');
    try {
      const made = await createCaptures(text, 'web', perLine);
      setDone(made.length);
      setText('');
      setOpen(false);
      qc.invalidateQueries({ queryKey: ['captures'] });
      qc.invalidateQueries({ queryKey: ['my-work'] });
    } catch (e) {
      setError(errorDetail(e, 'Could not save the capture.'));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <Dialog open={open} onClose={() => setOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle sx={{ pb: 0.5 }}>Capture work</DialogTitle>
        <DialogContent>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            Write it as it comes — it goes to the Inbox, to link to a task or goal later. Optional hints:{' '}
            <code>&gt;CODE</code> a goal, <code>&gt;t12</code> a task, and the usual <code>?status p2 !</code>.
          </Typography>
          <TextField
            autoFocus
            fullWidth
            multiline
            minRows={4}
            maxRows={16}
            value={text}
            onChange={(e) => setText(e.target.value)}
            inputProps={{ dir: 'auto', style: { unicodeBidi: 'plaintext' } }}
            placeholder="What needs doing?"
            onKeyDown={(e) => {
              if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
                e.preventDefault();
                save();
              }
            }}
          />
          <FormControlLabel
            sx={{ mt: 0.5 }}
            control={<Checkbox size="small" checked={perLine} onChange={(e) => setPerLine(e.target.checked)} />}
            label={<Typography variant="body2">One capture per line{perLine && lines > 1 ? ` (${lines})` : ''}</Typography>}
          />
          {error && <Alert severity="error" sx={{ mt: 1 }}>{error}</Alert>}
        </DialogContent>
        <DialogActions>
          <Typography variant="caption" color="text.secondary" sx={{ flex: 1, pl: 2 }}>
            Ctrl+Enter saves
          </Typography>
          <Button onClick={() => setOpen(false)}>Cancel</Button>
          <Button variant="contained" onClick={save} disabled={!text.trim() || busy}>
            Capture
          </Button>
        </DialogActions>
      </Dialog>
      <Snackbar
        open={done > 0}
        autoHideDuration={4000}
        onClose={() => setDone(0)}
        message={done === 1 ? 'Captured to the Inbox' : `${done} captures added to the Inbox`}
        action={
          <Button color="inherit" size="small" onClick={() => { setDone(0); navigate('/inbox'); }}>
            Open Inbox
          </Button>
        }
      />
    </>
  );
}
