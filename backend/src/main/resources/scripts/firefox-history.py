"""Print the Firefox page visits between two times as JSON, oldest first.

Usage: python3 -I firefox-history.py <places.sqlite copy> <from-µs> <to-µs>

Run by BrowserJournalService on a COPY of places.sqlite (and its -wal), never on the live file:
Firefox holds it open and locked. Times are Firefox's own unit, microseconds since the epoch.
Output: [{"t": <µs>, "url": "...", "title": "..."}, ...] — http(s) pages only.
"""
import json
import sqlite3
import sys

db, since, until = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
con = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
rows = con.execute(
    """
    SELECT v.visit_date, p.url, p.title
      FROM moz_historyvisits v JOIN moz_places p ON p.id = v.place_id
     WHERE v.visit_date > ? AND v.visit_date <= ?
       AND (p.url LIKE 'http://%' OR p.url LIKE 'https://%')
     ORDER BY v.visit_date
    """,
    (since, until),
).fetchall()
json.dump([{"t": t, "url": u, "title": ti or ""} for t, u, ti in rows], sys.stdout, ensure_ascii=False)
