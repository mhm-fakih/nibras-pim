#!/usr/bin/env python3
"""
Telegram voice notes → the day's Nibras journal, via Telegram's own transcription.

For each voice note (and round video note) in a Telegram group — by default the one titled
"تسجيلات" — oldest first:
  1. asks Telegram for the note's transcription (messages.transcribeAudio: the text you get by
     tapping the transcribe button; a note already transcribed in the app returns that text again).
     A note Telegram won't transcribe is skipped and left in the group;
  2. downloads the audio as audio_YYYYmmdd_HHMMSS.<ext> (the time it was sent, local time);
  3. hands both to the faster-whisper script with --transcript, so the rest is exactly as for a
     recorded note: the Claude clean-up, "[h:mm AM] 🎙 audio_….ogg" + text appended to that day's
     smm journal, the audio uploaded into the journal's Repo 1 folder, and the hourly .txt copy;
  4. once it is in the journal, deletes the message from the group (for everyone).
A caption on the voice note is added under the transcript.

Usage (through run.sh, which loads config.env):
  ./run.sh voice --dry-run          # list the notes and their transcriptions; change nothing
  ./run.sh voice                    # journal them, then delete them from the group
  ./run.sh voice --keep             # journal them, leave them in the group
  ./run.sh voice --chat -100123…    # another group (its id from ./run.sh telegram --list)
  options: --limit N (latest N messages looked at, default 200), -l ar|en|fr, --no-enhance

Notes already journaled are remembered (~/.local/state/nibras/telegram-voice-journal.json), so a
run that journaled a note but could not delete it won't journal it twice next time.

Needs the login made by telegram_chat_download.py (session_name.session beside this script) and
the whisper script (../voice/auto-audio2text-fw.py, run with A2T_PYTHON, default ~/.ai/bin/python).
"""

import argparse
import asyncio
import json
import os
import subprocess
import sys
import tempfile
from datetime import datetime, timezone

from telethon import TelegramClient, errors, utils
from telethon.tl.functions.messages import TranscribeAudioRequest

API_ID = os.environ.get("TG_API_ID", "")
API_HASH = os.environ.get("TG_API_HASH", "")
SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
DEFAULT_TITLE = "تسجيلات"
# The whisper script beside this folder (capture/voice/), run with the Python that has its packages.
WHISPER_SCRIPT = os.path.expanduser(os.environ.get(
    "WHISPER_SCRIPT", os.path.join(os.path.dirname(SCRIPT_DIR), "voice", "auto-audio2text-fw.py")))
WHISPER_PYTHON = os.path.expanduser(os.environ.get("A2T_PYTHON", "~/.ai/bin/python"))
STATE_FILE = os.path.expanduser("~/.local/state/nibras/telegram-voice-journal.json")


def load_done() -> set:
    try:
        with open(STATE_FILE, encoding="utf-8") as f:
            return set(json.load(f))
    except (OSError, ValueError):
        return set()


def save_done(done: set) -> None:
    os.makedirs(os.path.dirname(STATE_FILE), exist_ok=True)
    tmp = STATE_FILE + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(sorted(done), f)
    os.replace(tmp, STATE_FILE)


async def find_chat(client, spec: str | None):
    """The dialog whose id is `spec`, else the group titled DEFAULT_TITLE."""
    async for d in client.iter_dialogs():
        if spec:
            if spec.lstrip("-").isdigit() and int(spec) in (utils.get_peer_id(d.entity), d.entity.id):
                return d
        elif (d.is_group or d.is_channel) and (d.name or "").strip() == DEFAULT_TITLE:
            return d
    raise SystemExit(f"No chat {'with id ' + spec if spec else 'titled ' + DEFAULT_TITLE!r} found.")


async def transcription(client, chat, msg) -> tuple[str | None, str | None]:
    """(text, None), or (None, why not). Waits while Telegram is still transcribing."""
    for _ in range(20):
        try:
            r = await client(TranscribeAudioRequest(peer=chat.entity, msg_id=msg.id))
        except errors.RPCError as e:
            return None, f"Telegram refused: {e.__class__.__name__} {getattr(e, 'message', '')}".strip()
        if not r.pending:
            text = (r.text or "").strip()
            return (text, None) if text else (None, "empty transcription")
        await asyncio.sleep(3)
    return None, "still transcribing after a minute"


def journal(audio: str, text: str, language: str, enhance: bool) -> bool:
    """Run the whisper script on the audio with this transcript; True when it reached the journal."""
    with tempfile.NamedTemporaryFile("w", suffix=".txt", encoding="utf-8", delete=False) as f:
        f.write(text)
        tpath = f.name
    try:
        cmd = [WHISPER_PYTHON, WHISPER_SCRIPT, "--transcript", tpath, "-l", language, audio]
        if not enhance:
            cmd.insert(2, "--no-enhance")
        return subprocess.run(cmd).returncode == 0
    finally:
        os.remove(tpath)


async def main(args) -> int:
    client = TelegramClient(os.path.join(SCRIPT_DIR, "session_name"), int(API_ID), API_HASH)
    await client.connect()
    try:
        if not await client.is_user_authorized():
            print("Not logged in. Run ./run.sh telegram once interactively to sign in.", file=sys.stderr)
            return 1
        chat = await find_chat(client, args.chat)
        print(f"Chat: {chat.name} (id {utils.get_peer_id(chat.entity)})")
        msgs = [m async for m in client.iter_messages(chat.entity, limit=args.limit)
                if m.voice or m.video_note]
        msgs.reverse()                                   # oldest first
        if not msgs:
            print("No voice notes.")
            return 0
        done = load_done()
        cid = utils.get_peer_id(chat.entity)
        journaled = deleted = skipped = failed = 0
        with tempfile.TemporaryDirectory(prefix="tg-voice-") as tmp:
            for m in msgs:
                key = f"{cid}:{m.id}"
                when = m.date.replace(tzinfo=timezone.utc).astimezone().replace(tzinfo=None)
                label = f"#{m.id} {when:%Y-%m-%d %H:%M}"
                if key not in done:
                    text, why = await transcription(client, chat, m)
                    if text is None:
                        print(f"{label}: skipped — {why}")
                        skipped += 1
                        continue
                    if (m.message or "").strip():
                        text += "\n\n📝 " + m.message.strip()
                    if args.dry_run:
                        print(f"\n{label}:\n{text}")
                        continue
                    ext = ".mp4" if m.video_note else ".ogg"
                    audio = os.path.join(tmp, f"audio_{when:%Y%m%d_%H%M%S}{ext}")
                    await client.download_media(m, file=audio)
                    if not journal(audio, text, args.language, not args.no_enhance):
                        print(f"{label}: NOT in the journal — kept in Telegram")
                        failed += 1
                        continue
                    done.add(key)
                    save_done(done)
                    journaled += 1
                elif args.dry_run:
                    print(f"{label}: already journaled earlier")
                    continue
                if not args.keep:
                    try:
                        await client.delete_messages(chat.entity, [m.id], revoke=True)
                        deleted += 1
                    except Exception as e:  # noqa: BLE001 — report it and go on
                        print(f"{label}: journaled, but could not delete it: {e}")
        if not args.dry_run:
            print(f"\n{journaled} journaled, {deleted} deleted from Telegram, "
                  f"{skipped} skipped (no transcription), {failed} failed.")
        return 1 if failed else 0
    finally:
        await client.disconnect()


def parse_args():
    p = argparse.ArgumentParser(description="Telegram voice notes → Nibras journal (Telegram's transcription).")
    p.add_argument("--chat", help=f"chat id (default: the group titled {DEFAULT_TITLE})")
    p.add_argument("--limit", type=int, default=200, help="latest N messages looked at (default 200)")
    p.add_argument("-l", "--language", default="ar", choices=["ar", "en", "fr"])
    p.add_argument("--no-enhance", action="store_true", help="skip the Claude clean-up")
    p.add_argument("--keep", action="store_true", help="don't delete the notes from Telegram")
    p.add_argument("--dry-run", action="store_true", help="only print the transcriptions")
    return p.parse_args()


if __name__ == "__main__":
    a = parse_args()
    if not (API_ID.isdigit() and API_HASH):
        sys.exit("TG_API_ID / TG_API_HASH are not set (config.env); run via run.sh.")
    if not os.path.isfile(WHISPER_SCRIPT) and not a.dry_run:
        sys.exit(f"Whisper script not found: {WHISPER_SCRIPT}")
    sys.exit(asyncio.run(main(a)))
