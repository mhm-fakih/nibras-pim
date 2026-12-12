"""The backlog review queue — run with ``python3 -m unittest test_review_queue``.

The queue must agree with file-watch (and so with the Window Dashboard's count): a file is
unreviewed until modified after it arrived, oldest first, and marking it reviewed takes it out
without changing its content.
"""
from __future__ import annotations

import json
import os
import tempfile
import time
import unittest

import review_queue


class ReviewQueueTest(unittest.TestCase):

    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        d = self.dir.name
        now = int(time.time())
        self.files = {}
        # Two notes that arrived 30 and 10 days ago and were never touched since, one that was
        # edited after arriving, and a near-empty one (debris, not backlog).
        for name, age, edited, body in (("old.md", 30, False, "old note"),
                                        ("newer.md", 10, False, "newer note"),
                                        ("edited.md", 20, True, "edited note"),
                                        ("empty.md", 40, False, "x")):
            p = os.path.join(d, name)
            with open(p, "w", encoding="utf-8") as f:
                f.write(body)
            birth = now - age * 86400
            mtime = birth + 3600 if edited else birth
            os.utime(p, (mtime, mtime))
            self.files[p] = {"birth": birth, "mtime": mtime, "size": len(body)}
        self.snapshot = os.path.join(d, "snapshot.json")
        with open(self.snapshot, "w", encoding="utf-8") as f:
            json.dump({"files": self.files, "summary": {}}, f)

    def tearDown(self):
        self.dir.cleanup()

    def names(self):
        return [os.path.basename(u.path) for u in review_queue.queue(self.snapshot)]

    def test_unreviewed_oldest_first(self):
        self.assertEqual(self.names(), ["old.md", "newer.md"])

    def test_marking_reviewed_takes_it_out_and_keeps_the_content(self):
        p = os.path.join(self.dir.name, "old.md")
        review_queue.mark_reviewed(p)
        self.assertEqual(self.names(), ["newer.md"])
        with open(p, encoding="utf-8") as f:
            self.assertEqual(f.read(), "old note")

    def test_age_in_days(self):
        self.assertEqual(review_queue.queue(self.snapshot)[0].age_days, 30)

    def test_no_snapshot_no_queue(self):
        self.assertEqual(review_queue.queue(os.path.join(self.dir.name, "missing.json")), [])


if __name__ == "__main__":
    unittest.main()
