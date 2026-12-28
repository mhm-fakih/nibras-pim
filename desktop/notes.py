"""Plain-text note storage — the desktop port of the Android app's note layer.

A note is just a text file on disk whose *name* encodes its tags:

    <timestamp>~<type>~p<priority>~<category>.md
    e.g.  2026_06_10-143025~W~p3~A.md

The priority token always carries a ``p`` prefix so it can be found unambiguously
regardless of the timestamp format; the token before it is the type, the token after
it is the category. Empty type/category are allowed (``...~~p3~.md``).

This module is deliberately free of any GUI code so it is easy to read, test, and
reuse. It matches the Kotlin ``NoteFiles``/``NoteRepository`` byte-for-byte, so notes
created here and on the phone live happily in the same (e.g. Syncthing-synced) folder.
"""

from __future__ import annotations

import os
import re
import shutil
import time
from dataclasses import dataclass, field
from datetime import datetime

# Arabic (and its supplements / presentation forms) → treat the note as right-to-left.
_RTL = re.compile(r"[؀-ۿݐ-ݿࢠ-ࣿﭐ-﷿ﹰ-﻿]")
_PRIORITY = re.compile(r"^p(\d+)$")

# Which program is saving notes ("desktop", "terminal"), for its usage count; None = not counted.
USAGE_APP: str | None = None


def record_usage(app: str, action: str, count: int = 1) -> None:
    """Append one line to the suite's usage log, ~/.local/share/nibras/usage/<app>.log (or
    $NIBRAS_USAGE_DIR): local time, action, count. The backend's App usage indicators add these
    up once a day. Never raises — counting must not get in the way of the program."""
    if not app or count <= 0:
        return
    try:
        folder = os.path.expanduser(os.environ.get("NIBRAS_USAGE_DIR") or "~/.local/share/nibras/usage")
        os.makedirs(folder, exist_ok=True)
        with open(os.path.join(folder, f"{app}.log"), "a", encoding="utf-8") as f:
            f.write(f"{datetime.now():%Y-%m-%dT%H:%M:%S}\t{action}\t{count}\n")
    except OSError:
        pass


# Canonical note-file name — the single rule for *counting* notes, shared across desktop/terminal/
# mobile/backend: <timestamp>~<type>~p<priority>~<subject>.md (type/subject may be empty; an optional
# -N de-dup suffix is allowed). Only these .md files count; foreign .md and legacy files are ignored,
# and listing is never recursive.
_NOTE_NAME = re.compile(r"^\d{4}_\d{2}_\d{2}-\d{6}(-\d+)?~[^~]*~[pP]\d+~[^~]*\.md$")


def fmt_count(n: int) -> str:
    """A count for display, grouped in threes: ``19123`` → ``"19,123"``.

    Always a comma, never the locale's separator. The app's numbers sit inches from tag codes and
    file-name timestamps that are locale-independent by design, and under a locale that groups with
    a full stop "19.123" reads as a decimal — a folder of nineteen thousand notes would look like
    nineteen. Every user-visible count goes through here so they can't drift apart.
    """
    return f"{n:,}"


def _cap(text: str, max_chars: int, tail_chars: int = 0) -> str:
    """Shorten ``text`` to fit a card. With ``tail_chars`` > 0 the last ``tail_chars`` characters are
    kept too, joined to the head by an ellipsis, so the start *and* the end stay visible — a long
    note's conclusion is often the part worth seeing. Shared by ``Note.title`` and
    ``Note.card_preview`` so the two settings mean exactly the same thing in both."""
    if tail_chars > 0:
        if len(text) > max_chars + tail_chars + 1:
            return text[:max_chars].rstrip() + " … " + text[-tail_chars:].lstrip()
        return text
    if len(text) > max_chars:
        return text[:max_chars].rstrip() + "…"
    return text


# ---------------------------------------------------------------- sentence highlighting
#
# A note marks a highlighted sentence the way Obsidian and GitHub-flavoured markdown do, ``==like
# this==``, so the marking is just text: it survives Syncthing, reads fine in any editor, and means
# the same thing on the phone. The desktop's reading mode hides the markers and paints the run
# instead — see KnotesWindow._editor_render.
HIGHLIGHT_MARK = "=="

# Companion file holding time marks — one timestamp per line, e.g. "[0:43]" — written beside the
# media it belongs to (``talk.mp3`` → ``talk.tmk``). See Note.time_mark_count.
TIME_MARK_EXT = ".tmk"

# What ends a sentence: . ! ? … plus the Arabic ؟ ؛ (different code points from the Latin ones, and
# a note is as likely to be in Arabic as in English), and the line break, which ends one whatever
# precedes it. Commas don't: a click highlights a whole sentence, the same rules as the phone's
# util/Clauses.kt and the web's util/highlights.ts, so a highlight lands on the same text anywhere.
SENTENCE_BREAKS = frozenset(".!?…\n" + "؟؛")


def search_snippets(text: str, query: str, radius: int = 60,
                    limit: int = 3) -> tuple[list[tuple[str, str, str]], int]:
    """Where [query] occurs in [text]: up to [limit] ``(before, match, after)`` excerpts, and the
    total number of matches.

    For a search result's card: the card shows a note's start, and in a long note the line that
    matched is usually far below it. Case-insensitive, on the text as read (highlight markers
    removed), with each excerpt's line breaks folded to spaces and cut at a word where it can be.
    Matches close enough to share an excerpt are not listed twice.
    """
    if not query:
        return [], 0
    plain = split_highlights(text)[0]
    low, q = plain.lower(), query.lower()
    hits, at = [], low.find(q)
    while at >= 0:
        hits.append(at)
        at = low.find(q, at + len(q))
    out: list[tuple[str, str, str]] = []
    covered = -1
    for at in hits:
        if at < covered or len(out) >= limit:
            continue
        start, end = max(0, at - radius), min(len(plain), at + len(q) + radius)
        if start > 0:
            space = plain.find(" ", start, at)
            start = space + 1 if space >= 0 else start
        if end < len(plain):
            space = plain.rfind(" ", at + len(q), end)
            end = space if space >= 0 else end
        fold = lambda t: re.sub(r"\s+", " ", t)
        before = ("…" if start > 0 else "") + fold(plain[start:at]).lstrip()
        after = fold(plain[at + len(q):end]).rstrip() + ("…" if end < len(plain) else "")
        out.append((before, plain[at:at + len(q)], after))
        covered = end
    return out, len(hits)


def split_highlights(text: str) -> tuple[str, list[bool]]:
    """Split ``text`` into its plain reading form and a per-character "is highlighted" flag.

    An unpaired ``==`` is left as literal text — a note is allowed to contain one, and eating it
    would silently change what the file says. This is the exact inverse of :func:`apply_highlights`
    for any text that round-trips through it.
    """
    plain: list[str] = []
    flags: list[bool] = []
    i, n = 0, len(text)
    while i < n:
        if text.startswith(HIGHLIGHT_MARK, i):
            close = text.find(HIGHLIGHT_MARK, i + len(HIGHLIGHT_MARK) + 1)  # +1: never empty
            if close != -1:
                body = text[i + len(HIGHLIGHT_MARK):close]
                plain.append(body)
                flags.extend([True] * len(body))
                i = close + len(HIGHLIGHT_MARK)
                continue
        plain.append(text[i])
        flags.append(False)
        i += 1
    return "".join(plain), flags


def apply_highlights(plain: str, flags: list[bool]) -> str:
    """Put the ``==`` markers back around each highlighted run.

    Whitespace at the edges of a run is pushed OUTSIDE the markers: ``== text ==`` isn't recognised
    as a highlight by the markdown renderers this notation is borrowed from, so a clause that picked
    up a trailing space would come back as literal text next time it was read.
    """
    out: list[str] = []
    i, n = 0, len(plain)
    while i < n:
        if not flags[i]:
            out.append(plain[i])
            i += 1
            continue
        run_end = i
        while run_end < n and flags[run_end]:
            run_end += 1
        start, end = i, run_end
        while start < end and plain[start].isspace():
            out.append(plain[start])
            start += 1
        tail = ""
        while end > start and plain[end - 1].isspace():
            end -= 1
            tail = plain[end] + tail
        if start < end:
            out.append(HIGHLIGHT_MARK + plain[start:end] + HIGHLIGHT_MARK)
        out.append(tail)
        i = run_end
    return "".join(out)


# A stretch of note text split into ``(text, highlighted)`` runs — what a view needs to render a
# note: the words, and which of them are marked.
Runs = list[tuple[str, bool]]


def _group_runs(chars: list[tuple[str, bool]]) -> Runs:
    """Collapse per-character ``(char, highlighted)`` pairs into runs of the same flag."""
    runs: Runs = []
    for char, hot in chars:
        if runs and runs[-1][1] == hot:
            runs[-1] = (runs[-1][0] + char, hot)
        else:
            runs.append((char, hot))
    return runs


def _word_char(c: str | None) -> bool:
    return c is not None and (c.isalnum() or c == "_")


def _ends_sentence(text: str, i: int) -> bool:
    """Does ``text[i]`` end a sentence *here*?

    A bare membership test in SENTENCE_BREAKS is not enough. A "." ends a sentence — but it also
    sits inside `#A.tafsir`, `notes.sqlite`, `3.14` and a URL, and treating those as sentence ends
    chops a sentence through the middle of a token (`#A.==tafsir #I==.digprod`). So a "." between
    two word characters doesn't break. And a run of terminators ("?!", "...") ends the sentence
    once, after the last of them, so the trailing dots aren't sentences of their own.
    """
    ch = text[i]
    if ch not in SENTENCE_BREAKS:
        return False
    if ch == "\n":
        return True
    nxt = text[i + 1] if i + 1 < len(text) else None
    if nxt is not None and nxt in SENTENCE_BREAKS:
        return False
    if ch == "." and _word_char(text[i - 1] if i > 0 else None) and _word_char(nxt):
        return False
    return True


def sentence_spans(plain: str) -> list[tuple[int, int]]:
    """Every sentence of ``plain`` as a ``[start, end)`` range, trimmed of surrounding whitespace."""
    out: list[tuple[int, int]] = []

    def add(s: int, e: int) -> None:
        while s < e and plain[s].isspace():
            s += 1
        while e > s and plain[e - 1].isspace():
            e -= 1
        if s < e:
            out.append((s, e))

    start = 0
    for i in range(len(plain)):
        if _ends_sentence(plain, i):
            add(start, i + 1)
            start = i + 1
    add(start, len(plain))
    return out


def sentence_bounds(plain: str, offset: int) -> tuple[int, int]:
    """The sentence a click at ``offset`` is aimed at, as a ``[start, end)`` range of ``plain``.

    Inside a sentence: that one. In the gap after a sentence on the same line (the empty run past
    the end of a short line is the commonest way to aim at it): the one before. In the indent
    before one: the one after. Anywhere else — a blank line between paragraphs — empty, which the
    caller treats as "nothing to highlight" rather than guessing at a neighbour.
    """
    spans = sentence_spans(plain)
    if not spans:
        return 0, 0
    offset = min(max(offset, 0), len(plain))
    for s, e in spans:
        if s <= offset < e:
            return s, e
    before = [sp for sp in spans if sp[1] <= offset]
    after = [sp for sp in spans if sp[0] > offset]
    if before and "\n" not in plain[before[-1][1]:offset]:
        return before[-1]
    if after and "\n" not in plain[offset:after[0][0]]:
        return after[0]
    return 0, 0


def toggle_highlight(text: str, start: int, end: int) -> str | None:
    """Flip the highlight on ``plain[start:end]`` of note ``text``; the new text, or None.

    Fully highlighted (whitespace aside) → cleared; anything less — nothing, or an older clause-
    sized highlight inside the sentence — → the whole range highlighted, so markers never nest.
    None when the range is empty, or when the result would not read back as exactly the same
    reading text with exactly the intended highlights: the guard that keeps a stray "=" (or an
    eaten one, where the note itself contains "==") out of the file.
    """
    plain, flags = split_highlights(text)
    if start < 0 or end > len(plain) or start >= end:
        return None
    before = list(flags)
    on = not all(flags[i] or plain[i].isspace() for i in range(start, end))
    for i in range(start, end):
        flags[i] = on
    updated = apply_highlights(plain, flags)
    again, after = split_highlights(updated)
    if again != plain:
        return None
    for i, ch in enumerate(plain):
        if ch.isspace():
            continue
        want = on if start <= i < end else before[i]
        if after[i] != want:
            return None
    return updated


def is_rtl(text: str) -> bool:
    return bool(_RTL.search(text))


def reads_rtl(text: str) -> bool:
    """Whether ``text`` reads right-to-left: its first letter is Arabic (or Hebrew). Digits and
    punctuation are neutral, so "2026_10 محاضرة.mp3" is RTL and "lecture محاضرة.mp3" is not —
    the rule the phone's Bidi.isRtlLine uses, unlike is_rtl's "any Arabic at all"."""
    for ch in text:
        if _RTL.match(ch):
            return True
        if ch.isalpha():
            return False
    return False


def is_note_file(name: str) -> bool:
    """True only for `.md` files whose name matches the canonical note format."""
    return bool(_NOTE_NAME.match(name))


# Extensions whose CONTENT is prose we can adopt as a note body. Anything else — a .drawio, a PDF,
# an image, a spreadsheet — is an artifact, not text: promoting it attaches the file to a new note
# instead of reinterpreting its bytes as the body (see NoteRepository.promote).
#
# Extension, deliberately, and not "does it decode as UTF-8": a .drawio is valid XML and an .svg or
# a .csv is plain ASCII, so a decode test waves all of them through and lands their markup in a
# note body. The question isn't whether the bytes are text, it's whether they're *the note*.
PLAIN_TEXT_EXTS = (".md", ".txt")


def is_plain_text(name: str) -> bool:
    """Whether a file's content can stand as a note body — judged by extension only."""
    return os.path.splitext(name)[1].lower() in PLAIN_TEXT_EXTS


# A note's attached files live in a sibling folder named after the note's stem with this suffix
# (e.g. ``2026_06_10-143025~N~p2~F.md`` → ``2026_06_10-143025~N~p2~F.d/``). It sits next to the .md
# so it's easy to see and sync; listing is by .md files only, so the folder never shows as a note.
COMPANION_SUFFIX = ".d"


def companion_dir(note_path: str) -> str:
    """The folder holding a note's attached files, next to the .md (may not exist yet)."""
    stem, _ext = os.path.splitext(note_path)
    return stem + COMPANION_SUFFIX


def inbox_entries(inbox_dir: str, keep_out: list[str]) -> list[str]:
    """The files and folders directly inside ``inbox_dir``, newest first, as absolute paths.

    Dotfiles are skipped, and so is anything in ``keep_out`` or holding one of them: the notes
    folders themselves often live in the inbox (``~/new/knotes``), and offering one of those to be
    moved into a note would move the whole repository inside itself.
    """
    root = os.path.realpath(os.path.expanduser(inbox_dir)) if inbox_dir else ""
    if not root or not os.path.isdir(root):
        return []
    guarded = [os.path.realpath(os.path.expanduser(p)) for p in keep_out if p]
    out = []
    for name in os.listdir(root):
        if name.startswith("."):
            continue
        path = os.path.join(root, name)
        real = os.path.realpath(path)
        if any(g == real or g.startswith(real + os.sep) for g in guarded):
            continue
        out.append(path)

    def mtime(p: str) -> float:
        try:
            return os.lstat(p).st_mtime
        except OSError:
            return 0.0
    return sorted(out, key=mtime, reverse=True)


def companion_search_names(note_path: str) -> list[str]:
    """Every file and folder name inside a note's companion folder, at any depth, lowercased — what
    the search box matches against besides the note itself. Empty when there is no folder."""
    d = companion_dir(note_path)
    if not os.path.isdir(d):
        return []
    names = []
    for _root, dirs, files in os.walk(d):
        names.extend(n.lower() for n in dirs)
        names.extend(n.lower() for n in files)
    return names


def companion_entry_names(folder: str) -> list[str]:
    """The names directly inside a companion folder, folders ending in ``/``, sorted."""
    if not os.path.isdir(folder):
        return []
    return sorted((n + ("/" if os.path.isdir(os.path.join(folder, n)) else "") for n in os.listdir(folder)),
                  key=str.lower)


def files_list(names: list[str]) -> str:
    """The block a merge appends under a part's text: its attached files, one per line."""
    if not names:
        return ""
    return "\n\nFiles:\n" + "\n".join(f"- {n}" for n in names)


def companion_files(note_path: str) -> list[str]:
    """Absolute paths of the files attached to a note (its companion folder's contents), sorted."""
    d = companion_dir(note_path)
    if not os.path.isdir(d):
        return []
    return sorted(os.path.join(d, f) for f in os.listdir(d) if os.path.isfile(os.path.join(d, f)))


def now_token(fmt: str) -> str:
    """Current time formatted with a ``strftime`` pattern, falling back to the default."""
    try:
        return datetime.now().strftime(fmt)
    except (ValueError, TypeError):
        return datetime.now().strftime("%Y_%m_%d-%H%M%S")


def mtime_token(path: str, fmt: str) -> str:
    """A file/folder's own last-modified time formatted the same way as :func:`now_token` — used
    when promoting a non-conforming item, so it lands at its real chronological position instead
    of jumping to "now"."""
    try:
        return datetime.fromtimestamp(os.path.getmtime(path)).strftime(fmt)
    except (ValueError, TypeError, OSError):
        return datetime.fromtimestamp(os.path.getmtime(path)).strftime("%Y_%m_%d-%H%M%S")


# The "-2", "-3", … build_name appends when a name is already taken (see _NOTE_NAME's optional
# group). Only ever stripped as a fallback — see parse_created.
_DEDUP_SUFFIX = re.compile(r"-\d+$")


def parse_created(timestamp: str, fmt: str, fallback_epoch: float) -> float:
    """A note's creation time (its filename timestamp token, parsed as ``fmt``) as a Unix epoch —
    for sorting by "date created" independent of the file's own mtime (which a metadata-only edit
    still bumps, since the note file gets rewritten/renamed). Falls back to ``fallback_epoch``
    (the note's mtime) when the token doesn't match ``fmt`` — a foreign note, or one written before
    the format was last changed.

    A ``-N`` de-dup suffix (build_name adds one when two notes would take the same name) is retried
    without the suffix, or every de-duplicated note would fall back to its mtime and report the day
    it was last *written* as the day it was created. The retry happens only after the whole token
    has already failed, so a ``fmt`` whose own final field is numeric — ``%Y-%m-%d-%H-%M-%S`` — is
    never mistaken for a suffixed one.
    """
    for token in (timestamp, _DEDUP_SUFFIX.sub("", timestamp or "")):
        try:
            return datetime.strptime(token, fmt).timestamp()
        except (ValueError, TypeError):
            continue
    return fallback_epoch


# ---------------------------------------------------------------- markdown styling
# Reading mode styles the note's markdown IN PLACE: the markers stay on screen (dimmed) and only
# the text they wrap is restyled. That is a deliberate limit, not a half-measure — see
# markdown_spans for why hiding them would cost data.
#
# Everything here works on the ALREADY highlight-stripped text (what split_highlights returns),
# because that is exactly what the reading buffer holds, so every offset lines up with the buffer,
# with the highlight flags and with sentence_bounds.

# Marker pairs, longest first: ** must be tried before * or "**bold**" reads as an empty italic.
_MD_CODE_RE = re.compile(r"`([^`\n]+)`")
_MD_HEADING_RE = re.compile(r"^(#{1,6})([ \t]+)(.+)$", re.MULTILINE)
_MD_LINK_RE = re.compile(r"\[([^\]\n]*)\]\(([^)\n]*)\)")
_MD_BOLDITALIC_RE = re.compile(r"(\*\*\*)(\S(?:[^\n]*?\S)?)(\*\*\*)")
_MD_BOLD_RE = re.compile(r"(\*\*)(\S(?:[^\n]*?\S)?)(\*\*)")
_MD_ITALIC_RE = re.compile(r"(?<![\w*])(\*)(\S(?:[^\n*]*?\S)?)(\*)(?![\w*])")
_MD_ITALIC_US_RE = re.compile(r"(?<![\w_])(_)(\S(?:[^\n_]*?\S)?)(_)(?![\w_])")
# Same shape as knotes._HASHTAG_RE and filters.TAG_RE — the three must agree on what a tag is.
_MD_TAG_RE = re.compile(r"(?<!\w)#\w[\w.\-]*", re.UNICODE)
# The highlight pair, for the editing buffer only — reading mode strips these before scanning.
_MD_HIGHLIGHT_RE = re.compile(r"(?<!=)(==)([^\n=]+)(==)(?!=)")

# The kinds a span can carry. The UI maps each to a GtkTextTag; anything it doesn't know is ignored,
# so adding a kind here can't break the pane.
MARKUP_KINDS = ("marker", "bold", "italic", "bolditalic", "code", "heading", "link", "url", "tag",
                "highlight")


def markdown_spans(text: str) -> list[tuple[int, int, str]]:
    """Style runs for reading mode: ``(start, end, kind)`` offsets into [text], kind in
    :data:`MARKUP_KINDS`. Never modifies the text and never returns an offset outside it.

    **The markers are reported, not removed** — as their own "marker" spans, for the caller to dim.
    Hiding them would mean the buffer no longer matched the file, and the pane writes a highlight
    back by rebuilding the whole note from what the buffer holds (see apply_highlights and
    KnotesWindow._on_editor_click): the first clause clicked would save the note with every ``**``
    and ``[]()`` silently deleted. Dimming costs one visible pair of asterisks and cannot lose a
    byte.

    Nesting is not attempted beyond ``***both***``, and a marker inside code is left alone. This is
    a reading aid over notes people type by hand, not a CommonMark implementation; the failure mode
    of guessing wrong is text that looks emphasised when it isn't, which is worse than plain.
    """
    spans: list[tuple[int, int, str]] = []
    taken = bytearray(len(text))       # 1 where an earlier, higher-priority rule already claimed

    def free(start: int, end: int) -> bool:
        return not any(taken[start:end])

    def claim(start: int, end: int) -> None:
        taken[start:end] = b"\x01" * (end - start)   # slice, not a loop: some notes are ~1 MB

    def add(start: int, end: int, kind: str) -> None:
        if end > start:
            spans.append((start, end, kind))

    # 0. Highlights. Reading mode has already removed these markers by the time it calls, so this
    #    only ever fires for the editing buffer, which shows the file's text as it is. Marking them
    #    here means one scanner serves both modes instead of two that can disagree.
    for m in _MD_HIGHLIGHT_RE.finditer(text):
        add(m.start(1), m.end(1), "marker")      # opening ==
        add(m.start(2), m.end(2), "highlight")
        add(m.start(3), m.end(3), "marker")      # closing ==
        # Only the markers are claimed. The CONTENT stays available to the rules below, so
        # "==a **bold** clause==" is both highlighted and bold — the tags compose, and a mark
        # placed over a sentence shouldn't flatten the formatting inside it.
        claim(m.start(1), m.end(1))
        claim(m.start(3), m.end(3))

    # 1. Code first, and it swallows its contents: a `**` inside backticks is literal.
    for m in _MD_CODE_RE.finditer(text):
        if not free(m.start(), m.end()):
            continue
        add(m.start(), m.start() + 1, "marker")
        add(m.start(1), m.end(1), "code")
        add(m.end(1), m.end(), "marker")
        claim(m.start(), m.end())

    # 2. Headings. "#tag" is NOT one — a heading needs whitespace after the hashes, which is the
    #    same rule that keeps the tag bank's "#A.quran" out of the heading syntax.
    for m in _MD_HEADING_RE.finditer(text):
        if not free(m.start(), m.end()):
            continue
        add(m.start(1), m.end(2), "marker")
        add(m.start(3), m.end(3), "heading")
        claim(m.start(), m.end())

    # 3. Links, before emphasis, so an underscore in a URL isn't read as italic.
    for m in _MD_LINK_RE.finditer(text):
        if not free(m.start(), m.end()):
            continue
        add(m.start(), m.start(1), "marker")        # [
        add(m.start(1), m.end(1), "link")
        add(m.end(1), m.start(2), "marker")         # ](
        add(m.start(2), m.end(2), "url")
        add(m.end(2), m.end(), "marker")            # )
        claim(m.start(), m.end())

    # 4. Emphasis, strongest first.
    for regex, kind in ((_MD_BOLDITALIC_RE, "bolditalic"), (_MD_BOLD_RE, "bold"),
                        (_MD_ITALIC_RE, "italic"), (_MD_ITALIC_US_RE, "italic")):
        for m in regex.finditer(text):
            if not free(m.start(), m.end()):
                continue
            add(m.start(1), m.end(1), "marker")
            add(m.start(2), m.end(2), kind)
            add(m.start(3), m.end(3), "marker")
            claim(m.start(), m.end())

    # 5. Hashtags last: the whole token, "#" included, is the chip — the "#" is part of the tag
    #    here, not punctuation to be dimmed like a marker.
    for m in _MD_TAG_RE.finditer(text):
        if free(m.start(), m.end()):
            add(m.start(), m.end(), "tag")
            claim(m.start(), m.end())

    spans.sort(key=lambda s: (s[0], s[1]))
    return spans


def companion_size(note_path: str) -> int:
    """Bytes held in the note's companion folder, at any depth; 0 when it has none.

    Symlinks count as themselves, not what they point at (no walking out of the folder)."""
    d = companion_dir(note_path)
    if not os.path.isdir(d):
        return 0
    total = 0
    for root, _dirs, files in os.walk(d):
        for f in files:
            try:
                total += os.lstat(os.path.join(root, f)).st_size
            except OSError:
                pass
    return total


def human_size(n: int) -> str:
    """1536 → "1.5 KB"; for labels."""
    size = float(n)
    for unit in ("B", "KB", "MB", "GB"):
        if size < 1024 or unit == "GB":
            return f"{size:.0f} {unit}" if unit == "B" else f"{size:.1f} {unit}"
        size /= 1024
    return f"{n} B"


def companion_has_content(note_path: str) -> bool:
    """True if the note's companion folder holds any file, at any depth.

    Stricter than :func:`companion_files` (which lists only the top level, for the card): the
    question here is not "what does the card show" but "would deleting this note strand a file".
    An existing but empty folder strands nothing, so it answers False."""
    d = companion_dir(note_path)
    if not os.path.isdir(d):
        return False
    for _root, _dirs, files in os.walk(d):
        if files:
            return True
    return False


# ---------------------------------------------------------------- quick capture
# Two scratch lists living at the root of the note folder: somewhere to put a thought or a to-do
# without deciding a type, a priority, a category or a file name first. They are deliberately NOT
# notes — they carry no metadata, never appear on the board (see IGNORED_FILE_STEMS) and are never
# promoted. Anything that earns a place in the folder gets written as a real note instead.
#
# Plain GitHub-flavoured markdown so they stay useful outside knotes: a bullet list and a task
# list, editable in any editor, renderable anywhere, diffable and syncable like everything else.
QUICK_NOTES_FILE = "quick-notes.md"
QUICK_TASKS_FILE = "quick-tasks.md"

# A bullet, then for a task list a [ ] / [x] box. Both accept "-" or "*" and any indent, because
# these files are meant to be edited by hand elsewhere and come back parseable.
_QUICK_TASK_RE = re.compile(r"^(\s*[-*]\s+)\[([ xX])\]\s?(.*)$")
_QUICK_BULLET_RE = re.compile(r"^(\s*[-*]\s+)(.*)$")


@dataclass(frozen=True)
class QuickEntry:
    """One line of a quick list. [line] is its index in the file, which is what write-back uses —
    the entry is edited in place so that everything else in the file (a heading, a hand-written
    note between items, a blank line) survives untouched."""
    line: int
    text: str
    done: bool | None = None   # None for the notes list, which has nothing to complete


class QuickFile:
    """One quick list, backed by a markdown file that may also be edited by hand.

    Re-read on every access rather than cached: the file is a handful of lines, it is synced
    between machines like everything else here, and a stale in-memory copy would silently
    overwrite what the phone added. Cheap enough that correctness wins.
    """

    def __init__(self, path: str, tasks: bool):
        self.path = path
        self.tasks = tasks

    # ---- reading
    def _lines(self) -> list[str]:
        try:
            with open(self.path, encoding="utf-8") as f:
                return f.read().split("\n")
        except (OSError, UnicodeDecodeError):
            return []

    def entries(self) -> list[QuickEntry]:
        """The list items, in file order. Lines that aren't list items (the heading, blank lines,
        a stray paragraph someone typed in) are skipped here and preserved on write."""
        out = []
        for i, line in enumerate(self._lines()):
            if self.tasks:
                m = _QUICK_TASK_RE.match(line)
                if m and m.group(3).strip():
                    out.append(QuickEntry(i, m.group(3).strip(), m.group(2).lower() == "x"))
            else:
                m = _QUICK_BULLET_RE.match(line)
                # A task-shaped line in the notes file is still just a note; keep its text whole.
                if m and m.group(2).strip():
                    out.append(QuickEntry(i, m.group(2).strip()))
        return out

    def mtime(self) -> float:
        try:
            return os.path.getmtime(self.path)
        except OSError:
            return 0.0

    # ---- writing
    def _write(self, lines: list[str]) -> bool:
        try:
            os.makedirs(os.path.dirname(self.path) or ".", exist_ok=True)
            tmp = self.path + ".tmp"
            with open(tmp, "w", encoding="utf-8") as f:
                f.write("\n".join(lines))
            os.replace(tmp, self.path)   # atomic: a sync mid-write can't leave half a list
            return True
        except OSError:
            return False

    def _heading(self) -> list[str]:
        title = "Quick tasks" if self.tasks else "Quick notes"
        what = ("to-dos captured without leaving knotes" if self.tasks
                else "thoughts captured without leaving knotes")
        return [f"# {title}", "", f"<!-- {what}. Plain markdown: edit anywhere. -->", ""]

    def append(self, text: str) -> bool:
        """Add one item at the end. Creates the file, with a heading, if it isn't there yet."""
        text = " ".join(text.split())          # a pasted multi-line blob must not break the list
        if not text:
            return False
        lines = self._lines() or self._heading()
        item = f"- [ ] {text}" if self.tasks else f"- {text}"
        while lines and not lines[-1].strip():  # append after the last item, not after the padding
            lines.pop()
        lines.append(item)
        lines.append("")
        return self._write(lines)

    def set_done(self, entry: QuickEntry, done: bool) -> bool:
        lines = self._lines()
        if not (0 <= entry.line < len(lines)):
            return False
        m = _QUICK_TASK_RE.match(lines[entry.line])
        if not m:
            return False
        lines[entry.line] = f"{m.group(1)}[{'x' if done else ' '}] {m.group(3)}"
        return self._write(lines)

    def remove(self, entry: QuickEntry) -> bool:
        lines = self._lines()
        if not (0 <= entry.line < len(lines)):
            return False
        del lines[entry.line]
        return self._write(lines)


def is_companion_dir(dir_path: str) -> bool:
    """True if `dir_path` is *already* a real companion folder — i.e. its name ends in
    :data:`COMPANION_SUFFIX` and a matching ``<stem>.md`` note sits next to it. There's no reverse
    index from folder to note (companion_dir() only goes note → folder), so this re-derives it."""
    name = os.path.basename(dir_path.rstrip(os.sep + "/"))
    if not name.endswith(COMPANION_SUFFIX):
        return False
    sibling = os.path.join(os.path.dirname(dir_path), name[: -len(COMPANION_SUFFIX)] + ".md")
    return os.path.isfile(sibling)


def build_name(timestamp: str, type_: str | None, priority: int, category: str | None) -> str:
    # '*' is only a "default" marker in settings — never a real code — so strip it defensively here
    # so it can never leak into a file name regardless of where the code came from.
    t = (type_ or "").replace("*", "").strip()
    c = (category or "").replace("*", "").strip()
    return f"{timestamp}~{t}~p{priority}~{c}.md"


@dataclass
class Parsed:
    timestamp: str
    type: str | None
    priority: int | None
    category: str | None


def parse(file_name: str) -> Parsed:
    """Pull the tags back out of a note's file name (inverse of :func:`build_name`)."""
    base = file_name[:-3] if file_name.lower().endswith(".md") else file_name
    parts = base.split("~")
    timestamp = parts[0] if parts else base

    # Locate the priority token (p<number>) among everything after the timestamp.
    prio_idx = -1
    priority: int | None = None
    for i in range(1, len(parts)):
        m = _PRIORITY.match(parts[i])
        if m:
            prio_idx = i
            priority = int(m.group(1))
            break

    if prio_idx < 0:
        # No recognizable priority (e.g. a foreign .md file dropped in the directory).
        return Parsed(
            timestamp=timestamp,
            type=_blank_to_none(parts[1]) if len(parts) > 1 else None,
            priority=None,
            category=_blank_to_none(parts[2]) if len(parts) > 2 else None,
        )

    type_ = _blank_to_none(parts[1]) if prio_idx > 1 else None
    category = next((p for p in parts[prio_idx + 1:] if p.strip()), None)
    return Parsed(timestamp, type_, priority, category)


def _blank_to_none(s: str) -> str | None:
    return s if s.strip() else None


def _with_trailing_newline(text: str) -> str:
    """A file missing its final newline shows as a spurious change on every future line ('No
    newline at end of file') in git diff and similar tools — always write one."""
    return text if text.endswith("\n") else text + "\n"
@dataclass
class Note:
    path: str
    timestamp: str
    type: str | None
    priority: int | None
    category: str | None
    content: str
    mtime: float
    is_rtl: bool
    file_names: list[str] = field(default_factory=list)  # basenames in the note's companion folder
    # Memoised time-mark total (see time_mark_count). Out of equality and repr: it's a cache of
    # what's on disk, not part of what the note IS — two notes don't differ because one has been
    # counted and the other hasn't.
    _time_marks: int | None = field(default=None, repr=False, compare=False)

    @property
    def n_files(self) -> int:
        return len(self.file_names)

    def preview(self, max_lines: int) -> str:
        lines = self.content.splitlines()[: max(max_lines, 1)]
        text = "\n".join(lines).rstrip()
        return text if text else self.content[:120]

    def title(self, max_chars: int, tail_chars: int = 0) -> str:
        """A one-line, length-capped summary for the compact list (whitespace collapsed). With
        ``tail_chars`` > 0, long notes keep their first ``max_chars`` and last ``tail_chars``
        characters, joined by an ellipsis, so the start *and* the end stay visible."""
        plain, _flags = split_highlights(self.content)
        return _cap(" ".join(plain.split()), max_chars, tail_chars) or "(empty)"

    def card_preview(self, max_chars: int, tail_chars: int = 0) -> tuple[Runs, Runs]:
        """The body of a board card, as ``(first line, the rest)`` — the caller renders the first
        line bold. Each is a list of ``(text, highlighted)`` runs, so a clause marked ``==like
        this==`` is painted on the card as well as in the reading pane, and the markers themselves
        are never shown: the app writes them, so it owes every view a clean rendering of them.

        A knotes note's line 1 *is* its title in practice: that's how they're written, it's what a
        settled file names itself after, and it's the line the phone side shows. Flattening the
        whole note into one run of text (what ``title`` does) buries it — so the breaks stay and the
        card is read like the note.

        Blank lines are dropped outright and each line is stripped. A card shows about four lines,
        and the usual markdown shape "title, blank, body" would spend one of them on nothing — the card
        is a preview, not the document. Stripping also keeps a stray leading space out of the bold
        title, where it reads as a rendering bug. The length cap is the same as ``title``'s and
        applies to the whole text, so the two settings still mean what they say in both.

        Everything below works on a list of ``(character, highlighted)`` pairs rather than on a
        string: tidying and capping then move the flags with the text automatically, instead of the
        two being kept in step by hand through every slice and strip.
        """
        plain, flags = split_highlights(self.content)
        chars: list[tuple[str, bool]] = []
        at = 0
        for line in plain.split("\n"):
            pairs = list(zip(line, flags[at:at + len(line)]))
            at += len(line) + 1     # the "\n" that split() consumed
            while pairs and pairs[0][0].isspace():
                pairs.pop(0)
            while pairs and pairs[-1][0].isspace():
                pairs.pop()
            if not pairs:
                continue
            if chars:
                chars.append(("\n", False))
            chars.extend(pairs)
        if not chars:
            return [("(empty)", False)], []

        def _trim_end(seq: list[tuple[str, bool]]) -> None:
            while seq and seq[-1][0].isspace():
                seq.pop()

        if tail_chars > 0:
            if len(chars) > max_chars + tail_chars + 1:
                head, tail = chars[:max_chars], chars[-tail_chars:]
                _trim_end(head)
                while tail and tail[0][0].isspace():
                    tail.pop(0)
                chars = head + [(c, False) for c in " … "] + tail
        elif len(chars) > max_chars:
            chars = chars[:max_chars]
            _trim_end(chars)
            chars.append(("…", False))

        split = next((i for i, (c, _f) in enumerate(chars) if c == "\n"), len(chars))
        return _group_runs(chars[:split]), _group_runs(chars[split + 1:])

    def word_count(self) -> int:
        """Number of whitespace-separated words in the note body."""
        return len(self.content.split())

    def highlight_count(self) -> int:
        """How many ``==marked==`` clauses the note has — runs, not characters, so one long
        highlighted sentence counts once."""
        _plain, flags = split_highlights(self.content)
        return sum(1 for i, on in enumerate(flags) if on and (i == 0 or not flags[i - 1]))

    def time_mark_count(self) -> int:
        """How many time marks are recorded against this note: one per non-blank line across every
        ``.tmk`` file in its companion folder.

        A ``.tmk`` sits beside the media it belongs to (``talk.mp3`` → ``talk.tmk``) and holds one
        timestamp per line, ``[0:43]`` — a position marked while listening. Counted, never parsed:
        the count is the whole signal on a card, and being incurious about the line format means a
        hand-edited or differently-stamped file still counts correctly.

        Read lazily and memoised on the instance. The files are tiny, but a board of thousands of
        notes would otherwise open a companion folder for every one of them on every reload — so
        the ``.tmk`` check runs against ``file_names``, which is already in memory, and the disk is
        touched only for the notes that actually have one.
        """
        if self._time_marks is None:
            folder = companion_dir(self.path)
            total = 0
            for name in self.file_names:
                if not name.lower().endswith(TIME_MARK_EXT):
                    continue
                try:
                    with open(os.path.join(folder, name), "r", encoding="utf-8",
                              errors="replace") as f:
                        total += sum(1 for line in f if line.strip())
                except OSError:
                    continue   # deleted or unreadable mid-reload — just don't count it
            self._time_marks = total
        return self._time_marks

    def time_text(self) -> str:
        return time.strftime("%Y-%m-%d %H:%M", time.localtime(self.mtime))


def _follow_bookmarks(old: str, new: str) -> None:
    """Keep an app-level bookmark (bookmarks.py) on a note the repository just renamed or moved.
    Best-effort: a bookmark list that can't be written must never fail the rename itself."""
    try:
        import bookmarks
        bookmarks.follow({old: new})
    except Exception:
        pass


class NoteRepository:
    """Reads and writes notes as plain-text files in one directory."""

    # The app's own housekeeping folders (soft-deletes → .deleted, merges → .merged) plus ones that
    # arrive from the phone / import side (.imported). The app always creates them hidden + lowercase
    # (a leading dot), so they never show on the board. AUX_DIR_STEMS also lets is_aux_dir() catch
    # legacy or phone-synced variants in ANY case, dotted or not — so a stray ``Imported``, ``Trash``
    # or ``Deleted`` can't leak in as a "needs metadata" card.
    # ``checklists``: the phone app's week files (2026-W43.md …) live in this subfolder of the notes
    # folder, so it syncs with them — it is the app's data, not an item waiting to be settled.
    AUX_DIR_STEMS = frozenset({"deleted", "merged", "imported", "archived", "trash", "trashed", "checklists"})

    @classmethod
    def is_aux_dir(cls, name: str) -> bool:
        """True for any auxiliary/housekeeping folder — its bare stem (leading dots stripped, case
        folded) is one of AUX_DIR_STEMS. Catches ``.deleted``, ``Deleted``, ``Trash``, ``.imported`` …"""
        return name.lstrip(".").casefold() in cls.AUX_DIR_STEMS

    # Sidecar files that live among the notes but aren't notes: an index/database the sync or import
    # side keeps next to them. Not dotted, so nothing else would hide them — without this each one
    # lands on the board as a "needs metadata" card dated today, asking to be settled, which is
    # exactly what it must never be (promoting it would rename the live database).
    # ``claude.md`` is here for the same reason as the database: it's an instruction file for a
    # tool that reads the folder, not a note, and it isn't dotted, so nothing else would hide it.
    IGNORED_FILE_STEMS = frozenset({"notes.sqlite", "claude.md",
                                    QUICK_NOTES_FILE, QUICK_TASKS_FILE})

    # What SQLite writes alongside an open database. They appear and vanish as the DB is used, so
    # ignoring only the .sqlite itself would still let two mystery cards blink onto the board.
    _DB_SIDECAR_SUFFIXES = ("-wal", "-shm", "-journal")

    @classmethod
    def is_ignored_file(cls, name: str) -> bool:
        """True for a sidecar file to hide as if it were dotted — no card, nothing to promote.
        Case-folded, so ``Notes.sqlite`` from another platform is caught too."""
        lower = name.casefold()
        return any(lower == stem or lower.startswith(stem) and lower[len(stem):] in cls._DB_SIDECAR_SUFFIXES
                   for stem in cls.IGNORED_FILE_STEMS)

    def __init__(self, directory: str):
        self.directory = directory

    def _dir(self) -> str:
        os.makedirs(self.directory, exist_ok=True)
        return self.directory

    def list_notes(self) -> list[Note]:
        """Canonical-format ``.md`` notes directly in the directory (non-recursive), oldest first."""
        d = self._dir()
        notes = []
        for name in os.listdir(d):
            path = os.path.join(d, name)
            if os.path.isfile(path) and is_note_file(name):
                notes.append(self._to_note(path))
        notes.sort(key=lambda n: n.mtime)
        return notes

    def list_unrecognized(self) -> list[Note]:
        """Files and folders sitting in the directory that aren't a canonical note, a real
        companion folder, a dotfile (``.knotes.json``, Syncthing's ``.stfolder``/``.stversions``,
        …), an ignored sidecar (``notes.sqlite`` and friends, see is_ignored_file), or one of the
        app's own special folders (see is_aux_dir) — shown to the user as "needs metadata"
        placeholders (type/priority/category all ``None``) rather than silently ignored."""
        d = self._dir()
        items = []
        for name in os.listdir(d):
            if name.startswith(".") or self.is_aux_dir(name) or self.is_ignored_file(name):
                continue
            path = os.path.join(d, name)
            if os.path.isfile(path):
                if not is_note_file(name):
                    items.append(self._to_placeholder(path))
            elif os.path.isdir(path):
                if not is_companion_dir(path):
                    items.append(self._to_placeholder(path))
        items.sort(key=lambda n: n.mtime)
        return items

    def _to_placeholder(self, path: str) -> Note:
        """A non-conforming file/folder, wrapped as a `Note` with blank tags so it slots into the
        existing card rendering, kanban/list grouping ("—"/Uncategorized bucket), and navigation
        with no further changes there. `os.path.isdir(note.path)` distinguishes the two cases when
        it's later promoted (see `NoteRepository.promote`)."""
        if os.path.isdir(path):
            content = ""
            file_names = sorted(os.listdir(path))
        elif is_plain_text(os.path.basename(path)):
            try:
                with open(path, "r", encoding="utf-8") as f:
                    content = f.read()
            except (OSError, UnicodeDecodeError):
                content = ""
            file_names = []
        else:
            # Not a note body (see is_plain_text), so don't pull it in: the card shows the file's
            # NAME for a placeholder anyway, and reading e.g. a 20 MB .drawio only to scan it for
            # #hashtags and word-count it would be work spent on markup nobody asked to see.
            content = ""
            file_names = []
        return Note(
            path=path,
            timestamp=mtime_token(path, "%Y_%m_%d-%H%M%S"),
            type=None,
            priority=None,
            category=None,
            content=content,
            mtime=os.path.getmtime(path),
            is_rtl=is_rtl(content),
            file_names=file_names,
        )

    def _to_note(self, path: str) -> Note:
        p = parse(os.path.basename(path))
        try:
            with open(path, "r", encoding="utf-8") as f:
                content = f.read()
        except (OSError, UnicodeDecodeError):
            # A body that isn't UTF-8 text (a corrupted/binary file wearing a note's name) must not
            # take the whole folder down with it: show the card with an empty body instead.
            content = ""
        return Note(
            path=path,
            timestamp=p.timestamp,
            type=p.type,
            priority=p.priority,
            category=p.category,
            content=content,
            mtime=os.path.getmtime(path),
            is_rtl=is_rtl(content),
            file_names=[os.path.basename(f) for f in companion_files(path)],
        )

    def save_new(self, text: str, type_: str | None, priority: int, category: str | None,
                 fmt: str, when: datetime | None = None) -> str:
        """Write a new note. Its timestamp is "now" unless ``when`` is given — the week calendar
        passes the slot it was entered into, so a past journal entry lands on its own day."""
        token = when.strftime(fmt) if when is not None else now_token(fmt)
        path = os.path.join(self._dir(), build_name(token, type_, priority, category))
        counter = 2
        while os.path.exists(path):
            path = os.path.join(self._dir(), build_name(f"{token}-{counter}", type_, priority, category))
            counter += 1
        with open(path, "w", encoding="utf-8") as f:
            f.write(_with_trailing_newline(text))
        if USAGE_APP:
            record_usage(USAGE_APP, "note")
        return path

    def update(self, note: Note, text: str, type_: str | None, priority: int,
               category: str | None) -> str:
        """Rewrite a note's body, renaming the file if its tags changed."""
        parent = os.path.dirname(note.path)
        target = os.path.join(parent, build_name(note.timestamp, type_, priority, category))
        if os.path.abspath(target) != os.path.abspath(note.path):
            counter = 2
            while os.path.exists(target):
                target = os.path.join(
                    parent, build_name(f"{note.timestamp}-{counter}", type_, priority, category))
                counter += 1
            os.rename(note.path, target)
            self._relocate_companion(note.path, target)  # keep the files folder next to the note
            _follow_bookmarks(note.path, target)
        with open(target, "w", encoding="utf-8") as f:
            f.write(_with_trailing_newline(text))
        return target

    def _free_path(self, parent: str, timestamp: str, type_: str | None, priority: int,
                   category: str | None) -> str:
        """A canonical note path in [parent] that nothing occupies yet, de-duplicated with a ``-N``
        suffix on the timestamp."""
        target = os.path.join(parent, build_name(timestamp, type_, priority, category))
        counter = 2
        while os.path.exists(target):
            target = os.path.join(parent, build_name(f"{timestamp}-{counter}", type_, priority, category))
            counter += 1
        return target

    def promote(self, note: Note, type_: str | None, priority: int, category: str | None,
                fmt: str) -> str:
        """Turn a `list_unrecognized()` placeholder into a real note, once the user has supplied
        at least one tag. Three cases:

        - **Folder**: a brand-new note is created (via `save_new`, timestamped "now" — there's no
          prior content to anchor it to), with the folder's original name as its first line; the
          folder itself is then renamed to become that new note's companion folder.
        - **Plain-text file** (`.md`/`.txt`, see :func:`is_plain_text`): renamed into the canonical
          format, timestamped from the file's own mtime (its real chronological position, not
          "now"); its original filename becomes the first line of the body so that info isn't lost
          once the name turns opaque.
        - **Any other file**: its bytes are an artifact, not a note body, so nothing is
          reinterpreted — a NEW note is written whose only line is the original file name, and the
          file is moved into that note's companion folder as an **attachment**, keeping its own
          name. A `diagram.drawio` becomes a note reading "diagram.drawio" with the .drawio
          attached, not a note whose body is a screenful of XML.

        Both file cases take their timestamp from the file's mtime, so a promoted item lands at its
        real chronological position rather than jumping to the head of the board.
        """
        if os.path.isdir(note.path):
            original_name = os.path.basename(note.path.rstrip(os.sep + "/"))
            new_path = self.save_new(original_name + "\n", type_, priority, category, fmt)
            target_dir = companion_dir(new_path)
            os.rename(note.path, target_dir)  # target_dir can't already exist: new_path is fresh
            _follow_bookmarks(note.path, new_path)
            return new_path

        original_name = os.path.basename(note.path)
        target = self._free_path(os.path.dirname(note.path), mtime_token(note.path, fmt),
                                 type_, priority, category)

        if not is_plain_text(original_name):
            # The note is written FIRST: its path is what names the companion folder the file moves
            # into. Both the folder and the name inside it are fresh (target is), so neither move
            # can collide with something already there.
            with open(target, "w", encoding="utf-8") as f:
                f.write(_with_trailing_newline(original_name))
            folder = companion_dir(target)
            os.makedirs(folder, exist_ok=True)
            os.rename(note.path, os.path.join(folder, original_name))
            _follow_bookmarks(note.path, target)
            return target

        new_body = original_name + "\n" + note.content
        os.rename(note.path, target)
        _follow_bookmarks(note.path, target)
        with open(target, "w", encoding="utf-8") as f:
            f.write(_with_trailing_newline(new_body))
        return target

    def retime(self, path: str, when: datetime, fmt: str) -> str:
        """Give the note at ``path`` a new creation time — the week calendar's move. The time IS the
        start of the file name, so this is a rename (de-duplicated, companion folder following) and
        the body is never touched. Returns the new path, or ``path`` if the time is unchanged."""
        name = os.path.basename(path)
        p = parse(name)
        token = when.strftime(fmt)
        if p.timestamp == token:
            return path
        priority = p.priority if p.priority is not None else 0
        target = self._free_path(os.path.dirname(path), token, p.type, priority, p.category)
        os.rename(path, target)
        self._relocate_companion(path, target)
        _follow_bookmarks(path, target)
        return target

    def _relocate_companion(self, old_note_path: str, new_note_path: str) -> list[str]:
        """Move a note's companion folder so it keeps following the note to a new name/location.
        If a folder already exists at the destination, merge the entries in (de-duplicating names;
        sub-folders move too — skipping them left the old folder behind, orphaned).

        Returns the moved entries' names as they are now at the destination, folders ending in
        ``/``, sorted — what a merge lists under each absorbed note's text.
        """
        old = companion_dir(old_note_path)
        if not os.path.isdir(old):
            return []
        new = companion_dir(new_note_path)
        if not os.path.exists(new):
            names = companion_entry_names(old)
            try:
                os.rename(old, new)
                return names
            except OSError:
                pass
        os.makedirs(new, exist_ok=True)
        moved = []
        for fname in os.listdir(old):
            src = os.path.join(old, fname)
            is_dir = os.path.isdir(src)
            dst = os.path.join(new, fname)
            stem, ext = (fname, "") if is_dir else os.path.splitext(fname)
            counter = 2
            while os.path.lexists(dst):
                dst = os.path.join(new, f"{stem}-{counter}{ext}")
                counter += 1
            try:
                os.rename(src, dst)
                moved.append(os.path.basename(dst) + ("/" if is_dir else ""))
            except OSError:
                pass
        try:
            os.rmdir(old)  # remove the now-empty source folder (ignored if not empty)
        except OSError:
            pass
        return sorted(moved, key=str.lower)

    def attach(self, note: Note, src_paths: list[str]) -> int:
        """Copy files into the note's companion folder (created on demand), de-duplicating names on
        collision. Returns the number of files added."""
        dest = companion_dir(note.path)
        os.makedirs(dest, exist_ok=True)
        added = 0
        for src in src_paths:
            if not os.path.isfile(src):
                continue
            base = os.path.basename(src)
            target = os.path.join(dest, base)
            stem, ext = os.path.splitext(base)
            counter = 2
            while os.path.exists(target):
                target = os.path.join(dest, f"{stem}-{counter}{ext}")
                counter += 1
            try:
                shutil.copy2(src, target)
                added += 1
            except OSError:
                pass
        return added

    def adopt(self, note_path: str, src_paths: list[str]) -> list[str]:
        """MOVE files and folders into the note's companion folder (created on demand), keeping
        their names, de-duplicated on collision (``name-2.ext``). Unlike :meth:`attach`, which
        copies, this empties the place they came from — it's how the inbox gets settled.

        Returns the paths that could not be moved; the rest are gone from where they were.
        """
        dest = companion_dir(note_path)
        os.makedirs(dest, exist_ok=True)
        failed = []
        for src in src_paths:
            if not os.path.lexists(src):
                failed.append(src)
                continue
            base = os.path.basename(src.rstrip(os.sep))
            stem, ext = (base, "") if os.path.isdir(src) else os.path.splitext(base)
            target = os.path.join(dest, base)
            counter = 2
            while os.path.lexists(target):
                target = os.path.join(dest, f"{stem}-{counter}{ext}")
                counter += 1
            try:
                shutil.move(src, target)
            except OSError:
                failed.append(src)
        return failed

    # Notes are never physically erased — they're moved here, inside the repo folder, so a mistaken
    # delete is always recoverable. list_notes() only reads root-level .md files, so this subfolder's
    # contents never show on the board.
    TRASH_DIRNAME = ".deleted"

    def delete(self, note: Note) -> bool:
        """Soft-delete: move the note into the repo's ``.deleted`` subfolder (created on demand),
        de-duplicating the name on collision. Returns True on success.

        Refused outright when the note has attached files. The companion folder is only reachable
        *through* the note — nothing else names those files — so a note that owns files has to have
        them dealt with first, deliberately, rather than have them swept into ``.deleted`` under a
        timestamped folder name nobody will ever look inside. An empty (or missing) companion
        folder strands nothing and travels with the note as before."""
        if companion_has_content(note.path):
            return False
        try:
            trash = os.path.join(os.path.dirname(note.path), self.TRASH_DIRNAME)
            os.makedirs(trash, exist_ok=True)
            base = os.path.basename(note.path)
            target = os.path.join(trash, base)
            stem, ext = os.path.splitext(base)
            counter = 2
            while os.path.exists(target):
                target = os.path.join(trash, f"{stem}-{counter}{ext}")
                counter += 1
            os.rename(note.path, target)
            self._relocate_companion(note.path, target)  # the files go to Deleted/ with the note
            _follow_bookmarks(note.path, target)
            return True
        except OSError:
            return False

    MERGED_DIRNAME = ".merged"
    # Notes brought in from the phone / an import run land here (hidden + lowercase, like the rest);
    # the desktop app doesn't create it, but names it so the constant is the single source of truth.
    IMPORTED_DIRNAME = ".imported"

    # Absorbed notes are moved here (a sibling of .deleted) rather than erased, so a merge stays
    # recoverable. Like .deleted, list_notes() never reads this subfolder, so they drop off the board.

    def merge(self, survivor: Note, others: list[Note]) -> str | None:
        """Fold every note in ``others`` into ``survivor``: append each one's body under the
        survivor's, separated by a ``---`` line carrying the source filename (which preserves the
        tags/timestamp the absorbed note is about to lose), then move the absorbed files into the
        ``.merged`` subfolder. The survivor keeps its filename/metadata and original mtime (so it
        stays put in the list). Returns the survivor's path, or None on failure.

        Each part that had attached files gets their names listed under its text: once they all
        share one folder, that list is the only record of which file came with which note."""
        try:
            # Files first, so the lists name them as they are after any de-duplicating rename.
            own = companion_entry_names(companion_dir(survivor.path))
            # Fold each absorbed note's files into the survivor's companion folder, so a merged
            # record carries all the attachments (the emptied .md then moves to merged/ on its own).
            moved = [self._relocate_companion(note.path, survivor.path) for note in others]

            parts = [survivor.content.rstrip() + files_list(own)]
            for note, names in zip(others, moved):
                parts.append(f"---\n{os.path.basename(note.path)}\n{note.content.rstrip()}"
                             + files_list(names))
            with open(survivor.path, "w", encoding="utf-8") as f:
                f.write("\n\n".join(parts) + "\n")
            os.utime(survivor.path, (survivor.mtime, survivor.mtime))  # keep its list position

            merged_dir = os.path.join(os.path.dirname(survivor.path), self.MERGED_DIRNAME)
            os.makedirs(merged_dir, exist_ok=True)
            for note in others:
                base = os.path.basename(note.path)
                target = os.path.join(merged_dir, base)
                stem, ext = os.path.splitext(base)
                counter = 2
                while os.path.exists(target):
                    target = os.path.join(merged_dir, f"{stem}-{counter}{ext}")
                    counter += 1
                os.rename(note.path, target)
                _follow_bookmarks(note.path, survivor.path)   # its text now lives in the survivor
            return survivor.path
        except OSError:
            return None
