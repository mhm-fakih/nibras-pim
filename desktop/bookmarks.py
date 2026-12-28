"""App-level bookmarks: notes set aside "for later" without touching their files.

Retagging a note while the board is filtered (say, to Tasks) drops it out of view; a bookmark keeps
it findable in one list — the Bookmarked report — for later processing or reading. Nothing about the
note changes: no rename, no tag, no edit. The list lives in one JSON file outside every notes folder,
shared by the app and by anything else that adds to it from the command line::

    knotes.py --bookmark FILE...      # add (other apps call this), prints what it did, no window
    knotes.py --unbookmark FILE...    # remove
    knotes.py --bookmarks             # open the app (or the running one) on the Bookmarked report

A running app watches the file, so an add from outside shows up at once — without raising the window.

Notes get renamed (a retag rewrites the type/priority/category part of the name, the calendar moves
the timestamp, an import moves the file to ``.imported/``), so an entry also remembers the note's
timestamp and is found again by it when the stored path has gone: see :func:`resolve`. The app tells
this module about its own renames (:func:`follow`) so the stored path stays the real one.
"""
from __future__ import annotations

import json
import os
import tempfile
import time

STORE = os.path.expanduser(os.environ.get("KNOTES_BOOKMARKS", "~/.local/share/knotes/bookmarks.json"))
# Where a moved note may have gone, relative to its old folder, in the order to try.
_MOVED_TO = ("", ".imported", ".merged", ".deleted")


def _timestamp(path: str) -> str:
    """The creation-time part of a note's file name (before the first ``~``); "" for other names."""
    name = os.path.basename(path)
    return name.split("~", 1)[0] if "~" in name else ""


def load(store: str | None = None) -> list[dict]:
    """All entries, oldest first. Each: ``path``, ``added`` (epoch), ``ts`` (name timestamp),
    ``title`` (first line, as it was when added) and optionally ``by`` (who added it)."""
    try:
        with open(store or STORE, encoding="utf-8") as f:
            data = json.load(f)
        items = data.get("items", []) if isinstance(data, dict) else []
        return [i for i in items if isinstance(i, dict) and i.get("path")]
    except (OSError, ValueError):
        return []


def save(items: list[dict], store: str | None = None) -> None:
    """Atomic write (temp file + rename), so the app's file watch never reads half a list."""
    path = store or STORE
    os.makedirs(os.path.dirname(path), exist_ok=True)
    fd, tmp = tempfile.mkstemp(dir=os.path.dirname(path), prefix=".bookmarks-", suffix=".json")
    with os.fdopen(fd, "w", encoding="utf-8") as f:
        json.dump({"version": 1, "items": items}, f, ensure_ascii=False, indent=1)
    os.replace(tmp, path)


def _first_line(path: str) -> str:
    try:
        with open(path, encoding="utf-8") as f:
            for line in f:
                line = line.strip().lstrip("#").strip()
                if line:
                    return line[:200]
    except (OSError, UnicodeDecodeError):
        pass
    return os.path.basename(path)


def _norm(path: str) -> str:
    return os.path.abspath(os.path.expanduser(path))


def resolve(item: dict) -> str | None:
    """The note's current path: the stored one if it still exists, else a file with the same name
    timestamp in its old folder (a retag renamed it) or in that folder's ``.imported``/``.merged``/
    ``.deleted``. None when it can't be found."""
    path = item["path"]
    if os.path.exists(path):
        return path
    ts = item.get("ts") or _timestamp(path)
    if not ts:
        return None
    folder = os.path.dirname(path)
    for sub in _MOVED_TO:
        d = os.path.join(folder, sub) if sub else folder
        try:
            names = sorted(os.listdir(d))
        except OSError:
            continue
        for name in names:
            if name.endswith(".md") and (name.startswith(ts + "~") or name.startswith(ts + "-")):
                return os.path.join(d, name)
    return None


def where(path: str) -> str:
    """"" for a note in place, else the housekeeping folder it now sits in (imported/merged/deleted)."""
    parent = os.path.basename(os.path.dirname(path))
    return parent.lstrip(".") if parent in _MOVED_TO[1:] else ""


def paths(store: str | None = None) -> set[str]:
    """The current path of every entry that can still be found — what the board marks."""
    out = set()
    for item in load(store):
        p = resolve(item)
        if p:
            out.add(p)
    return out


def add(files: list[str], by: str = "", store: str | None = None) -> tuple[list[str], list[str]]:
    """Bookmark ``files``. Returns (added, already-there); a missing file raises FileNotFoundError
    before anything is written."""
    files = [_norm(f) for f in files]
    for f in files:
        if not os.path.isfile(f):
            raise FileNotFoundError(f)
    items = load(store)
    have = {resolve(i) or i["path"] for i in items}
    added, already = [], []
    for f in files:
        if f in have:
            already.append(f)
            continue
        entry = {"path": f, "added": int(time.time()), "ts": _timestamp(f), "title": _first_line(f)}
        if by:
            entry["by"] = by
        items.append(entry)
        have.add(f)
        added.append(f)
    if added:
        save(items, store)
    return added, already


def remove(files: list[str], store: str | None = None) -> int:
    """Drop the entries for ``files`` (matched on stored or current path). Returns how many went."""
    gone = {_norm(f) for f in files}
    items = load(store)
    keep = [i for i in items if i["path"] not in gone and (resolve(i) or "") not in gone]
    if len(keep) != len(items):
        save(keep, store)
    return len(items) - len(keep)


def toggle(path: str, store: str | None = None) -> bool:
    """Bookmark ``path`` if it isn't, un-bookmark it if it is. Returns True when it is now bookmarked."""
    if _norm(path) in paths(store):
        remove([path], store)
        return False
    add([path], store=store)
    return True


def _dedupe(items: list[dict]) -> list[dict]:
    """One entry per path, the earliest kept (a merge can fold two bookmarked notes into one)."""
    seen, out = set(), []
    for i in items:
        if i["path"] not in seen:
            seen.add(i["path"])
            out.append(i)
    return out


def follow(renamed: dict[str, str], store: str | None = None) -> None:
    """The app renamed or moved notes (old path → new path): point their entries at the new paths."""
    if not renamed:
        return
    renamed = {_norm(a): _norm(b) for a, b in renamed.items()}
    items = load(store)
    changed = False
    for i in items:
        new = renamed.get(i["path"])
        if new:
            i["path"], i["ts"] = new, _timestamp(new)
            changed = True
    if changed:
        save(_dedupe(items), store)


def heal(store: str | None = None) -> None:
    """Rewrite stored paths that only resolve by timestamp, so the list catches up with renames made
    outside the app (or by an older build)."""
    items = load(store)
    changed = False
    for i in items:
        p = resolve(i)
        if p and p != i["path"]:
            i["path"], i["ts"] = p, _timestamp(p)
            changed = True
    if changed:
        save(_dedupe(items), store)


def main(argv: list[str]) -> int:
    """``--bookmark``/``--unbookmark`` from the command line; prints one line per file."""
    import sys
    op, files = argv[0], argv[1:]
    if not files:
        print(f"usage: knotes.py {op} FILE...", file=sys.stderr)
        return 2
    if op == "--unbookmark":
        print(f"un-bookmarked {remove(files)} of {len(files)}")
        return 0
    try:
        added, already = add(files, by=os.environ.get("KNOTES_BOOKMARK_BY", "cli"))
    except FileNotFoundError as exc:
        print(f"no such file: {exc}", file=sys.stderr)
        return 1
    for f in added:
        print(f"bookmarked  {f}")
    for f in already:
        print(f"already     {f}")
    return 0
