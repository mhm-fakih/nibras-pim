"""The unreviewed backlog the Window Dashboard counts, as a queue to work through.

``file-watch`` (same repo) scans ``~/new/knotes`` and calls a file *untouched* — unreviewed —
until it has been modified after it arrived. Its snapshot lists every file with its birth time;
this module re-reads that list with each file's CURRENT modification time, so a file reviewed a
minute ago is already gone from the queue even though the next scan has not run yet, and returns
the unreviewed ones oldest first.

Marking a file reviewed sets its modification time to now — exactly the signal ``file_watch``
reads — without changing a byte of it.
"""
from __future__ import annotations

import importlib.util
import json
import os
import time
from dataclasses import dataclass

REPO_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FILE_WATCH_DIR = os.path.join(REPO_DIR, "file-watch")


@dataclass(frozen=True)
class Unreviewed:
    path: str
    birth: int          # when it arrived (file name first, filesystem second)

    @property
    def age_days(self) -> int:
        return max(0, int((time.time() - self.birth) // 86400))


def _file_watch():
    """file_watch.py, loaded from the repo (it is a script, not an installed package)."""
    spec = importlib.util.spec_from_file_location("file_watch", os.path.join(FILE_WATCH_DIR, "file_watch.py"))
    if spec is None or spec.loader is None:
        raise ImportError("file-watch/file_watch.py not found")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def queue(snapshot_path: str | None = None, fw=None) -> list[Unreviewed]:
    """Every file still unreviewed, oldest first. Empty when there is no snapshot yet."""
    fw = fw or _file_watch()
    path = snapshot_path or fw.SNAPSHOT
    try:
        with open(path, encoding="utf-8") as f:
            files = json.load(f).get("files", {})
    except (OSError, ValueError):
        return []
    edited = fw.journal_edited()
    out = []
    for p, meta in files.items():
        try:
            st = os.stat(p)
        except OSError:
            continue                      # gone since the scan
        if st.st_size < fw.MIN_FILE_BYTES:
            continue
        now_meta = dict(meta, mtime=int(st.st_mtime), size=st.st_size)
        birth = fw.effective_birth(p, now_meta)
        if fw.classify(now_meta, p, edited, birth) == "untouched":
            out.append(Unreviewed(p, birth))
    out.sort(key=lambda u: u.birth)
    return out


def mark_reviewed(path: str) -> None:
    """Counts the file as reviewed: its modification time becomes now; its content is untouched."""
    os.utime(path, None)
