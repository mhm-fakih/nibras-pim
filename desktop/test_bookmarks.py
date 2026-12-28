"""App-level bookmarks — run with ``python3 -m unittest test_bookmarks``."""
from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import unittest

import bookmarks
from notes import NoteRepository

HERE = os.path.dirname(os.path.abspath(__file__))


class BookmarksTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = os.path.join(self.tmp.name, "notes")
        os.makedirs(self.dir)
        self.store = os.path.join(self.tmp.name, "state", "bookmarks.json")
        # The repository's rename hooks write to the module's default store.
        self._old_store = bookmarks.STORE
        bookmarks.STORE = self.store

    def tearDown(self):
        bookmarks.STORE = self._old_store
        self.tmp.cleanup()

    def note(self, name: str, text: str = "first line\nbody\n") -> str:
        path = os.path.join(self.dir, name)
        with open(path, "w", encoding="utf-8") as f:
            f.write(text)
        return path

    def test_add_is_idempotent_and_keeps_the_file(self):
        p = self.note("2026_12_01-100000~T~p2~D.md", "# سؤال عن الطاقة\nbody\n")
        before = os.stat(p).st_mtime_ns
        added, already = bookmarks.add([p])
        self.assertEqual(added, [p])
        added, already = bookmarks.add([p])
        self.assertEqual((added, already), ([], [p]))
        self.assertEqual(os.stat(p).st_mtime_ns, before)       # the note is untouched
        items = bookmarks.load()
        self.assertEqual(len(items), 1)
        self.assertEqual(items[0]["title"], "سؤال عن الطاقة")
        self.assertEqual(items[0]["ts"], "2026_12_01-100000")

    def test_missing_file_writes_nothing(self):
        with self.assertRaises(FileNotFoundError):
            bookmarks.add([os.path.join(self.dir, "nope.md")])
        self.assertFalse(os.path.exists(self.store))

    def test_retag_in_the_app_follows_the_note(self):
        p = self.note("2026_12_01-100000~T~p2~D.md")
        bookmarks.add([p])
        repo = NoteRepository(self.dir)
        note = repo._to_note(p)
        new = repo.update(note, note.content, "N", 2, "D")      # T → N: leaves a Tasks filter
        self.assertTrue(new.endswith("~N~p2~D.md"))
        self.assertEqual(bookmarks.load()[0]["path"], new)
        self.assertEqual(bookmarks.paths(), {new})

    def test_rename_outside_the_app_is_found_by_timestamp(self):
        p = self.note("2026_12_01-100000~T~p2~D.md")
        bookmarks.add([p])
        os.makedirs(os.path.join(self.dir, ".imported"))
        moved = os.path.join(self.dir, ".imported", "2026_12_01-100000~N~p3~A.md")
        os.rename(p, moved)
        self.assertEqual(bookmarks.paths(), {moved})
        self.assertEqual(bookmarks.where(moved), "imported")
        bookmarks.heal()
        self.assertEqual(bookmarks.load()[0]["path"], moved)

    def test_merge_and_delete(self):
        a = self.note("2026_12_01-100000~T~p2~D.md")
        b = self.note("2026_12_01-110000~T~p2~D.md")
        c = self.note("2026_12_01-120000~T~p2~D.md")
        bookmarks.add([a, b, c])
        repo = NoteRepository(self.dir)
        repo.merge(repo._to_note(a), [repo._to_note(b)])        # b folds into a: one entry left for a
        self.assertEqual([i["path"] for i in bookmarks.load()], [a, c])
        repo.delete(repo._to_note(c))
        self.assertEqual(bookmarks.where(bookmarks.load()[1]["path"]), "deleted")

    def test_toggle_and_remove(self):
        p = self.note("2026_12_01-100000~T~p2~D.md")
        self.assertTrue(bookmarks.toggle(p))
        self.assertFalse(bookmarks.toggle(p))
        self.assertEqual(bookmarks.load(), [])

    def test_command_line(self):
        p = self.note("2026_12_01-100000~N~p2~X.md")
        env = dict(os.environ, KNOTES_BOOKMARKS=self.store, KNOTES_BOOKMARK_BY="knotes-ai")
        out = subprocess.run([sys.executable, os.path.join(HERE, "knotes.py"), "--bookmark", p],
                             env=env, capture_output=True, text=True, timeout=60)
        self.assertEqual(out.returncode, 0, out.stderr)
        self.assertIn("bookmarked", out.stdout)
        with open(self.store, encoding="utf-8") as f:
            self.assertEqual(json.load(f)["items"][0]["by"], "knotes-ai")
        out = subprocess.run([sys.executable, os.path.join(HERE, "knotes.py"), "--unbookmark", p],
                             env=env, capture_output=True, text=True, timeout=60)
        self.assertEqual(out.returncode, 0, out.stderr)
        self.assertEqual(bookmarks.load(), [])


if __name__ == "__main__":
    unittest.main()
