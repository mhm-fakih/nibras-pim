#!/usr/bin/env python3
"""
Part of capture/ — run it as `capture/run.sh rec [args]`, which uses the Python that has
faster-whisper, anthropic, sounddevice and yaml (A2T_PYTHON in config.env, default ~/.ai/bin/python).

Record (or take) a voice note, transcribe it locally with faster-whisper, then let Claude clean up
the text. A copy of auto-audio2text.py, which used openai-whisper (too slow on this laptop).

  ./auto-audio2text-fw.py                 record from the default mic: Space pauses/resumes, Enter stops
  ./auto-audio2text-fw.py FILE [FILE...]  transcribe existing audio files (any ffmpeg format)
      -l ar|en|fr   language (default ar)      --no-enhance   skip the Claude step

Transcription: faster-whisper, int8 on the CPU, greedy decoding (beam 1) and no carry-over of the
previous segment's text (condition_on_previous_text=False) — about 1.7x the audio length with the
medium model here, and no repetition loops. VAD trims the silences.

Enhancement: the raw transcript goes to Claude, which fixes misheard words, adds punctuation and
keeps the speaker's wording (dialect and English terms included). The API key comes from
ANTHROPIC_API_KEY, else the file api_key_file (~/.config/anthropic/api-key, mode 600); without
one the raw text is kept and a note says so. Both texts are saved.

Journal: each note is appended to that day's smm journal in Nibras (created if the day has none),
as "[9:45 AM] 🎙 audio_YYYYmmdd_HHMMSS.ogg" then the (enhanced) text, and the audio (Opus .ogg,
small) is uploaded into the journal's repo-1 folder. Login from the desktop knotes app's
config.json unless set in the config. --no-journal skips it.

Output: <transcript_dir>/<YYYYmmdd_HH>.txt (one file per hour, appended), as before.

  ./auto-audio2text-fw.py --transcript TEXT.txt FILE
      skip Whisper: TEXT.txt is FILE's transcript from elsewhere (e.g. Telegram's own voice
      transcription, see capture/telegram/telegram_voice_journal.py). The Claude step, journal entry
      and audio upload are the same. Exits 1 when the note could not be added to the journal.
"""
import argparse
import datetime
import os
import sys
import threading
import time

import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
# The config holds the Nibras login, so it lives outside the repo (600-mode, created on first run).
CONFIG_FILE = os.path.expanduser(os.environ.get("A2T_CONFIG", "~/.config/nibras/audio2text_fw_config.yaml"))

DEFAULT_CONFIG = {
    # Beside the script, like the old one's vcn-auto/ and vcn-notes-auto*.txt
    "audio_dir": os.path.expanduser("~/dev/python-projects/vcn-auto"),
    "transcript_dir": os.path.expanduser("~/dev/python-projects/vcn-auto-text"),
    "sample_rate": 16000,
    # A CTranslate2 (faster-whisper) model folder. medium was converted from ~/mdd/whisper/medium.pt.
    "model_dir": os.path.expanduser("~/mdd/whisper/ct2/medium"),
    "cpu_threads": 4,
    "pause_newline_sec": 1.0,   # a silence this long (s) starts a new line in the transcript
    "enhance": True,
    "claude_model": "claude-opus-5-5",
    # The Anthropic API key lives in its own 600-mode file, not in this script or the config.
    "api_key_file": os.path.expanduser("~/.config/anthropic/api-key"),
    # Nibras: append each note to that day's smm journal (created if missing) and upload its audio
    # into the journal's repo-1 folder. The login is read from the desktop knotes app's config.json
    # (backend_url / backend_user / backend_password) unless nibras_url etc. are set here.
    "journal": True,
    "nibras_credentials_from": os.path.join(os.path.dirname(os.path.dirname(HERE)), "desktop", "config.json"),
    "nibras_url": "",
    "nibras_user": "",
    "nibras_password": "",
    "audio_upload_format": "ogg",   # ogg = Opus 32 kbit/s via ffmpeg (~0.25 MB/min); wav = as recorded
}

LANG_NAMES = {"ar": "Arabic", "en": "English", "fr": "French"}

ENHANCE_SYSTEM = """You correct speech-to-text transcripts of personal voice notes.
The text was produced by Whisper running locally and contains recognition errors.

Each line of the transcript is what was said between two pauses. Keep every line break exactly
where it is: never join lines or move words between them, and add no new breaks. Within a line, fix
misheard words where the intended word is clear from context, add punctuation, and remove
accidental repetitions caused by the recognizer. Keep the speaker's own wording,
dialect and order of ideas; do not summarize, translate, explain or add anything. Technical or
English terms spoken inside Arabic speech (file, HTML, repo, Nibras...) may be written in Latin
script when that is clearly what was said. Where a passage is too garbled to recover, keep it as
is and mark it with [?].

Reply with the corrected transcript only, no preface or notes."""


def load_config():
    if os.path.exists(CONFIG_FILE):
        with open(CONFIG_FILE, encoding="utf-8") as f:
            cfg = yaml.safe_load(f) or {}
        return {**DEFAULT_CONFIG, **cfg}
    os.makedirs(os.path.dirname(CONFIG_FILE), exist_ok=True)
    with open(os.open(CONFIG_FILE, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600), "w", encoding="utf-8") as f:
        yaml.safe_dump(DEFAULT_CONFIG, f, allow_unicode=True)
    return dict(DEFAULT_CONFIG)


# ---- recording (unchanged behaviour: default input device, Enter stops) ----------------------

def record_audio(config):
    """Record from the default mic. Space pauses/resumes, Enter stops (Ctrl+C stops too).

    The USB mic's hardware mute button pauses too: it sends no key or mixer event, the mic just
    turns its signal into a flat line (2 sample values, ±3 in 16-bit), which no live mic produces
    even in a silent room (that peaks in the hundreds). A flat stretch of `mute_detect_sec` is
    treated like Space: the muted time is left out and the transcript starts a new line after it;
    speech resumes it the moment the signal moves. `mic_mute_pauses: false` in the config turns it off."""
    import numpy as np
    import select
    import sounddevice as sd
    import termios
    import tty
    from scipy.io.wavfile import write

    os.makedirs(config["audio_dir"], exist_ok=True)
    stamp = datetime.datetime.now().strftime("%Y%m%d_%H%M%S")
    path = os.path.join(config["audio_dir"], f"audio_{stamp}.wav")
    rate = config["sample_rate"]
    frames, stop, paused = [], threading.Event(), threading.Event()
    pauses = []   # sample offsets where Space paused: each starts a new line in the transcript
    detect_mute = config.get("mic_mute_pauses", True)
    flat_limit = 16 / 32768                                    # peak-to-peak of a muted (flat) signal
    hold_needed = int(rate * float(config.get("mute_detect_sec", 0.3)))
    held = []                    # flat blocks not yet judged: a mute, or a blip of a live signal?
    muted = threading.Event()    # the mic's hardware mute is on

    def callback(indata, frame_count, t, status):
        if stop.is_set() or paused.is_set():
            return
        block = indata.copy()
        if detect_mute and float(block.max() - block.min()) < flat_limit:
            if muted.is_set():
                return
            held.append(block)
            if sum(len(b) for b in held) >= hold_needed:      # flat long enough: it's the mute
                held.clear()
                muted.set()
                pauses.append(sum(len(f) for f in frames))
            return
        muted.clear()
        if held:                                               # a blip, not a mute: keep it
            frames.extend(held)
            held.clear()
        frames.append(block)

    red, yellow, dim, reset = "\033[1;31m", "\033[1;33m", "\033[2m", "\033[0m"

    def status():
        secs = sum(len(f) for f in frames) / rate
        if paused.is_set():
            state = f"{yellow}PAUSED{reset}  (Space resumes)"
        elif muted.is_set():
            state = f"{yellow}MIC MUTED{reset}  (unmute to resume)"
        else:
            state = f"{red}● recording{reset} (Space pauses)"
        sys.stdout.write(f"\r{state} · {secs:5.0f}s · Enter stops\033[K")
        sys.stdout.flush()

    fd = sys.stdin.fileno()
    old = termios.tcgetattr(fd)
    try:
        tty.setcbreak(fd)   # single keys, no echo; restored below whatever happens
        with sd.InputStream(device=None, channels=1, samplerate=rate, callback=callback):
            while not stop.is_set():
                status()
                if select.select([sys.stdin], [], [], 0.5)[0]:
                    key = sys.stdin.read(1)
                    if key == " ":
                        if paused.is_set():
                            paused.clear()
                        else:
                            paused.set()
                            pauses.append(sum(len(f) for f in frames))
                    elif key in ("\n", "\r"):
                        stop.set()
    except KeyboardInterrupt:
        pass
    finally:
        termios.tcsetattr(fd, termios.TCSADRAIN, old)
        print()
    if not frames:
        print("No audio recorded.")
        return None
    total = sum(len(f) for f in frames)
    write(path, rate, np.concatenate(frames, axis=0))
    print(f"Saved {path} ({total / rate:.0f}s)")
    return path, sorted({p for p in pauses if 0 < p < total})


# ---- transcription -------------------------------------------------------------------------

_model = None


def get_model(config):
    global _model
    if _model is None:
        from faster_whisper import WhisperModel
        t = time.time()
        _model = WhisperModel(config["model_dir"], device="cpu", compute_type="int8",
                              cpu_threads=int(config.get("cpu_threads", 4)))
        print(f"Model loaded in {time.time() - t:.1f}s ({config['model_dir']})")
    return _model


def transcribe(path, config, language, pauses=()):
    """`pauses`: sample offsets where the recording was paused with Space. The paused-out time
    leaves no silence in the file, so each part between pauses is transcribed on its own and
    always starts a new line; within a part, a silence of pause_newline_sec does too."""
    t = time.time()
    model = get_model(config)
    if pauses:
        from scipy.io.wavfile import read
        rate, audio = read(path)
        audio = audio.astype("float32") / (32768.0 if audio.dtype.kind == "i" else 1.0)
        if audio.ndim > 1:
            audio = audio.mean(axis=1)
        cuts = [0, *pauses, len(audio)]
        parts = [audio[a:b] for a, b in zip(cuts, cuts[1:]) if b - a > rate // 4]
    else:
        parts = [path]
    gap = float(config.get("pause_newline_sec", 1.0))
    lines, duration = [], 0.0
    for part in parts:
        segments, info = model.transcribe(
            part, language=language, beam_size=1, condition_on_previous_text=False, vad_filter=True)
        duration += info.duration
        # Timestamps stay on the original timeline with vad_filter, so the gap is the real silence.
        start_new, prev_end = True, None
        for s in segments:                                       # the generator runs here
            piece = s.text.strip()
            if not piece:
                continue
            if not start_new and s.start - prev_end < gap:
                lines[-1] += " " + piece
            else:
                lines.append(piece)
            start_new, prev_end = False, s.end
    text = "\n".join(lines).strip()
    return text, duration, time.time() - t


# ---- Claude clean-up -----------------------------------------------------------------------

def read_key_file(config):
    path = config.get("api_key_file") or DEFAULT_CONFIG["api_key_file"]
    try:
        with open(os.path.expanduser(path), encoding="utf-8") as f:
            return f.read().strip() or None
    except OSError:
        return None


def enhance(text, config, language):
    """The corrected text, or (None, reason) when it can't run."""
    if not text:
        return None, "empty transcript"
    key = os.environ.get("ANTHROPIC_API_KEY") or read_key_file(config)
    if not key:
        return None, f"no API key (ANTHROPIC_API_KEY or {config.get('api_key_file')})"
    try:
        import anthropic
    except ImportError:
        return None, "the anthropic package is not installed"
    client = anthropic.Anthropic(api_key=key)
    t = time.time()
    try:
        # output_config / fallbacks go through extra_body: the installed SDK (0.49) predates them.
        # fallbacks "default": if a safety classifier declines, the API re-runs the request on a
        # fallback model in the same call instead of returning nothing.
        resp = client.messages.create(
            model=config.get("claude_model", "claude-opus-5-5"),
            max_tokens=16000,
            system=ENHANCE_SYSTEM,
            messages=[{"role": "user", "content":
                       f"Language: {LANG_NAMES.get(language, language)}\n\n<transcript>\n{text}\n</transcript>"}],
            extra_headers={"anthropic-beta": "server-side-fallback-2026-07-01"},
            extra_body={"thinking": {"type": "adaptive"}, "output_config": {"effort": "medium"},
                        "fallbacks": "default"},
        )
    except anthropic.AuthenticationError:
        return None, "the API key was rejected"
    except anthropic.RateLimitError:
        return None, "rate limited, try again later"
    except anthropic.APIStatusError as e:
        return None, f"API error {e.status_code}: {e.message}"
    except anthropic.APIConnectionError:
        return None, "could not reach the API"
    if resp.stop_reason == "refusal":
        return None, "Claude declined this text"
    out = "".join(b.text for b in resp.content if getattr(b, "type", "") == "text").strip()
    if not out:
        return None, f"no text returned (stop_reason {resp.stop_reason})"
    print(f"Enhanced by {resp.model} in {time.time() - t:.1f}s "
          f"({resp.usage.input_tokens} in / {resp.usage.output_tokens} out tokens)")
    return out, None


# ---- Nibras journal ------------------------------------------------------------------------

class Nibras:
    """Just enough of the Nibras API: login, append to a day's smm journal, upload a file."""

    def __init__(self, config):
        url, user, pw = config.get("nibras_url"), config.get("nibras_user"), config.get("nibras_password")
        src = config.get("nibras_credentials_from")
        if src and not (url and user and pw):
            try:
                with open(os.path.expanduser(src), encoding="utf-8") as f:
                    d = __import__("json").load(f)
                url = url or d.get("backend_url")
                user = user or d.get("backend_user")
                pw = pw or d.get("backend_password")
            except (OSError, ValueError):
                pass
        if not (url and user and pw):
            raise RuntimeError("no Nibras login (set nibras_url/nibras_user/nibras_password or "
                               "nibras_credentials_from in the config)")
        import requests
        self.http = requests.Session()
        self.base, self.user, self.pw, self.token = url.rstrip("/"), user, pw, None

    def _call(self, method, path, **kw):
        """One API call. While the server can't be reached (e.g. restarting after a deploy, which
        takes ~40 s) it retries every 10 s for up to 3 minutes before giving up."""
        import requests
        deadline = time.time() + 180
        while True:
            try:
                return self._call_once(method, path, **kw)
            except (requests.ConnectionError, requests.Timeout) as e:
                if time.time() >= deadline:
                    raise RuntimeError(f"Nibras unreachable for 3 minutes: {e.__class__.__name__}") from e
                print("(Nibras not reachable — retrying in 10 s…)")
                for f in kw.get("files", {}).values():   # rewind an upload before resending it
                    if isinstance(f, tuple) and hasattr(f[1], "seek"):
                        f[1].seek(0)
                time.sleep(10)

    def _call_once(self, method, path, **kw):
        for attempt in (1, 2):
            if not self.token:
                r = self.http.post(self.base + "/api/auth/login",
                                   json={"username": self.user, "password": self.pw}, timeout=20)
                if r.status_code != 200:
                    raise RuntimeError(f"Nibras login failed (HTTP {r.status_code})")
                self.token = r.json().get("token")
            r = self.http.request(method, self.base + path, timeout=120,
                                  headers={"Authorization": f"Bearer {self.token}"}, **kw)
            if r.status_code == 401 and attempt == 1:
                self.token = None          # expired: log in again once
                continue
            if r.status_code >= 400:
                raise RuntimeError(f"Nibras {method} {path}: HTTP {r.status_code} {r.text[:200]}")
            return r

    def append_diary(self, day, entry):
        """Appends to the day's smm journal (the server creates it if missing); returns its id."""
        r = self._call("POST", f"/api/journals/diary/{day.isoformat()}/append", json={"entry": entry})
        return r.json()["id"]

    def upload(self, journal_id, path):
        with open(path, "rb") as f:
            self._call("POST", f"/api/attachments/journals/{journal_id}/file", params={"repo": 1},
                       files={"file": (os.path.basename(path), f)})


_nibras = None


def recorded_at(path):
    """When the note was recorded: audio_YYYYmmdd_HHMMSS in the name, else the file's mtime."""
    import re
    # 20261207_094512, 2026-12-07_09-45-12, 2026_12_07-094512 …
    m = re.search(r"(\d{4})[-_]?(\d{2})[-_]?(\d{2})[-_](\d{2})[-_]?(\d{2})[-_]?(\d{2})", os.path.basename(path))
    if m:
        try:
            return datetime.datetime.strptime("".join(m.groups()), "%Y%m%d%H%M%S")
        except ValueError:
            pass
    return datetime.datetime.fromtimestamp(os.path.getmtime(path))


def upload_copy(path, when, config):
    """The file to upload, named audio_YYYYmmdd_HHMMSS.<ext>: Opus .ogg (small) unless wav is set."""
    import subprocess
    import tempfile
    base = "audio_" + when.strftime("%Y%m%d_%H%M%S")
    if config.get("audio_upload_format", "ogg") != "ogg":
        return path, False
    out = os.path.join(tempfile.mkdtemp(prefix="a2t-"), base + ".ogg")
    r = subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", path, "-ac", "1", "-c:a", "libopus",
                        "-b:a", "32k", "-application", "voip", out], capture_output=True, text=True)
    if r.returncode != 0:
        print(f"(ffmpeg failed, uploading the original: {r.stderr.strip()[:200]})")
        return path, False
    return out, True


def to_journal(path, text, config):
    """Append '[h:mm AM] 🎙 file' + text to that day's smm journal, then upload the audio there."""
    global _nibras
    when = recorded_at(path)
    up, temp = upload_copy(path, when, config)
    name = os.path.basename(up)
    entry = f"[{when.strftime('%I:%M %p').lstrip('0')}] 🎙 {name}\n{text}"
    try:
        if _nibras is None:
            _nibras = Nibras(config)
        jid = _nibras.append_diary(when.date(), entry)
        _nibras.upload(jid, up)
        print(f"Added to the {when:%d-%m-%Y} journal (J{jid}), audio {name} in its repo-1 folder")
        return None
    except Exception as e:        # the transcript is still saved locally
        print(f"(not added to the journal: {e})")
        return str(e)
    finally:
        if temp:
            try:
                os.remove(up)
                os.rmdir(os.path.dirname(up))
            except OSError:
                pass


# ---- output --------------------------------------------------------------------------------

def save(path, language, raw, duration, secs, enhanced, note, config):
    os.makedirs(config["transcript_dir"], exist_ok=True)
    out = os.path.join(config["transcript_dir"], datetime.datetime.now().strftime("%Y%m%d_%H") + ".txt")
    with open(out, "a", encoding="utf-8") as f:
        f.write(f"\n\n--- {os.path.basename(path)} ---\n")
        how = f"transcribed in {secs:.0f}s" if secs else "transcript given (not Whisper)"
        f.write(f"Language: {language} · audio {duration:.0f}s · {how}\n\n")
        if enhanced:
            f.write(enhanced + "\n\n[raw]\n")
        elif note:
            f.write(f"[not enhanced: {note}]\n")
        f.write(raw + "\n" + "-" * 50)
    return out


def process(path, config, language, do_enhance, do_journal, transcript=None, pauses=()):
    """Transcribe (or take `transcript`), clean up, save; returns the journal error, if any."""
    if transcript is None:
        print(f"\nTranscribing {os.path.basename(path)} ({language})…")
        raw, duration, secs = transcribe(path, config, language, pauses)
        print(f"{duration:.0f}s of audio in {secs:.0f}s\n\n{raw}\n")
    else:
        raw, duration, secs = transcript.strip(), audio_seconds(path), 0
        print(f"\n{os.path.basename(path)}: transcript given ({len(raw)} chars)\n\n{raw}\n")
    enhanced, note = (None, "disabled") if not do_enhance else enhance(raw, config, language)
    if enhanced:
        print(f"Enhanced:\n{enhanced}\n")
        n_raw, n_enh = len(raw.splitlines()), len(enhanced.splitlines())
        if n_raw != n_enh:
            print(f"(note: Claude returned {n_enh} lines for the transcript's {n_raw})")
    elif do_enhance:
        print(f"(not enhanced: {note})")
    print(f"Saved to {save(path, language, raw, duration, secs, enhanced, note, config)}")
    if do_journal and (enhanced or raw):
        return to_journal(path, enhanced or raw, config)
    return None


def audio_seconds(path):
    """The audio's length via ffprobe, 0 when it can't tell."""
    import subprocess
    r = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path],
                       capture_output=True, text=True)
    try:
        return float(r.stdout.strip())
    except ValueError:
        return 0.0


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("files", nargs="*", help="audio files to transcribe (default: record)")
    ap.add_argument("-l", "--language", default="ar", choices=sorted(LANG_NAMES))
    ap.add_argument("--no-enhance", action="store_true", help="skip the Claude clean-up")
    ap.add_argument("--no-journal", action="store_true", help="don't add it to the Nibras journal")
    ap.add_argument("--transcript", metavar="TEXT_FILE",
                    help="use this text as the (single) FILE's transcript instead of running Whisper")
    args = ap.parse_args()
    if args.transcript and len(args.files) != 1:
        ap.error("--transcript needs exactly one audio FILE")
    config = load_config()
    do_enhance = bool(config.get("enhance", True)) and not args.no_enhance
    do_journal = bool(config.get("journal", True)) and not args.no_journal

    if args.transcript:
        with open(args.transcript, encoding="utf-8") as f:
            text = f.read()
        if not text.strip():
            sys.exit("the transcript is empty")
        err = process(args.files[0], config, args.language, do_enhance, do_journal, transcript=text)
        sys.exit(1 if err else 0)
    if args.files:
        for f in args.files:
            process(f, config, args.language, do_enhance, do_journal)
        return

    language = args.language
    while True:
        choice = input(f"Language [ar/en/fr, Enter = {language}]: ").strip().lower()
        if choice in LANG_NAMES:
            language = choice
        rec = record_audio(config)
        if rec:
            path, pauses = rec
            process(path, config, language, do_enhance, do_journal, pauses=pauses)
        if input("\nRecord another? [Y/n]: ").strip().lower().startswith("n"):
            break


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit(130)
