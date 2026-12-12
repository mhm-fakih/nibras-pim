# Server pages

The **From the server** band of the [rail](navigation.md) holds the pages that show records from your Nibras server. Connect first, as described in [Nibras sync](sync.md).

The band is there only while **Use a Nibras server** is on in [Settings](settings.md) → **Server** (it is by default). Switched off, the app connects nowhere and every page below leaves the rail.

Every page here shows the copy saved on your phone first and refreshes from the server when it can, so they all work offline. To bring everything up to date at once, tap **Refresh server pages** (the circular arrow at the bottom of the band). It runs a full sync: the records of every type, flash cards, highlights and contacts, and the server's types, departments and folder layouts.

## Record pages: T, P, J, G, N, W, R

One page per record type: **Tasks**, **Plans**, **Journal**, **Goals**, **Notes**, **Writings** and **Resources**. The number next to each letter in the rail is how many records of that type are on the phone.

### The list

- The top shows the connection state (**Online**, **Offline** or **Connecting**), **Syncing…** while it works, and a **Refresh** button.
- **Search…** narrows the list as you type.
- Records you've starred come first, under **★ Bookmarked**. The rest follow.
- On some pages the rest are split into collapsible groups: Resources by resource type, Tasks by context, Plans and Journal by sub-type. **Expand all** / **Collapse all** opens or closes them together.
- On Resources, Notes and Writings, a thin bar under each row shows roughly how long it is to read. A full line is about ten pages. It turns orange past 15 pages and red past 20.
- Small icons show when a record **Has note** or **Has files**.
- The up and down arrows (**Move to top** / **Move to bottom**) jump through a long list or a long article.

If you're offline and nothing has been saved for a type yet, the page says **Offline — no cached records for this type yet**.

### Open a record

Tap a row to expand it. Only one record is open at a time. An open record shows:

- its full description,
- **Files (N)**: its attachments. Tap one to open it; audio and video play in the app's [player](player.md),
- **Notes (N)**: notes added to it,
- **Add a note to this record…** with a **Send note** button. The note is added to the record on the server (**Note saved**, or saved for later when offline),
- **Mark unread**, which puts the record back to unread. Records you open are marked as read on this phone only.
- **Open folder** (also in the ⋮ menu), which opens the record's folder on this phone in your file manager. It's the same folder the file list reads (see the note below). If it isn't on the phone you'll see **No folder: …**.

!!! note "Files come from the phone's own folder"
    The files listed are the ones actually in the record's folder on this phone, under the **Files folder** set in Settings → **Server** (kept in step with the server by a folder-sync tool such as Syncthing). The folder is found the way the server lays it out: the module's code, then, if that module is set up that way on the server, the record's type and a hundreds bucket (id ÷ 100), then the record's id. For example `T/1234` for a task, or `R/<type>/12/1234` for a resource. The app reads each module's layout from the server along with the types and departments. A file the folder-sync tool hasn't brought to the phone yet isn't listed, and a record whose folder isn't there shows no files.

### Mark a record complete

Tick the checkbox at the start of a row. You'll see **Marked complete**, or **Saved — will mark complete when online**.

### Highlight a resource

On a **Resources** record that has its full text, the text is shown under **Full text — tap a clause to highlight**. Tap a clause to highlight it (it turns bold), and the highlight is sent to the server. Tap it again to remove it. The text size is the **Font size** setting in [Settings](settings.md) → **Server**.

### Bookmark: the star

The star on each row works in one of two ways, chosen in [Settings](settings.md) → **Server** → **Star button**:

| Mode | What the star does |
|---|---|
| **Bookmark on this device** (default) | Adds the record to a private shortlist on the phone. Nothing is sent to the server. Starred records go to the top of the list and appear on the [Bookmarked records widget](widgets.md#bookmarked-records). |
| **Un-bookmark in Nibras** | Every record on the phone is bookmarked on the server, which is why it's here, so the star is always filled. Tapping it takes the record off your server bookmarks, straight away when online and on the next sync when not. The row stays, marked **Un-bookmarked — leaves this list on the next sync. Tap the star to undo.**, until then. |

## Search server

**Search server** (the globe with a magnifier) searches the **server itself**, including records that have never been synced to the phone.

1. Type in **Search the Nibras server** and tap **Search**.
2. Narrow the results by type with the chips (**All**, or a type code).
3. Tap the flag on a result (**Flag to sync to this phone**) to bookmark it on the server. It then arrives on the phone with the next sync (**Flagged — will sync to this phone**).

Search needs a connection. If it fails, the message says why: wrong sign-in (401), an account without permission (403), a server too old to have search (404), or a server that can't be reached.

## Flash cards

Passages taken from your longer records, shown **one at a time**, full screen. Swipe through them like pictures. A passage too long for the screen is shrunk to fit, so you never need to scroll.

Three tabs, each with a count:

| Tab | Holds |
|---|---|
| **Review** | Passages waiting for a decision. Forty are shown at a time, and the page refills as you go. |
| **Repeat** | Passages you want to see again. |
| **Kept** | Passages you've kept. |

Under each passage, choose **Keep**, **Repeat** or **Reviewed**. **Unset** undoes a decision. The counter shows where you are and how many are left. Use − and + for **Smaller text** / **Larger text**, and the copy button (**Copy this passage**) to copy it.

Decisions work offline too. The card moves at once, and the counter shows how old your copy is and how many decisions are waiting (**saved copy, 2h ago · 3 decisions to sync**).

## Diary

The web app's **Diary** on the phone: each day's summary journal, laid out like Standard Notes — the days on one side (date, first line, word count; a search box filters them), the day's page on the other. On a phone held upright you see one at a time: the page opens first, and the list button at its top shows the days.

It opens on **today, with the box under the page ready to type** — no tap needed. What you write there is added to the end of that day's page as a new paragraph stamped with the time, like `[07:05] …`. The page itself is read-only on the phone; edit it on the web.

It works **fully offline**: every page is kept on the phone, and entries written without a server show at once (**N to send**) and are sent, in order, when it is back. Sending an entry twice never adds it twice.

## Work inbox

The web app's **Work inbox** on the phone: new work captured as free text, waiting to be sorted into tasks and goals. Tabs: **Inbox** (not sorted yet), **Under goals** (filed under a goal, not yet a task) and **Archived**. Each capture shows its date and where it came from (**note** for one that came from a p4 note), and the tasks and goals with similar words: tap one to link the capture to it (to a task, the text is added to the task's notes; to a goal, it waits under that goal). **Task** makes it a task in the board's **Next** column, **Archive** sets it aside, **Drop** discards it (kept on the server, never deleted). The box at the top captures new work.

It works **offline**: the last list is kept on the phone, and every action shows at once and is sent when the server can be reached (**N to send** in the header until then). An action on a capture that was meanwhile sorted on the web is let go.

## Highlights

The key points recorded on your records (the server's highlights field on notes, tasks, journal, plans, goals, writings and resources), **one record at a time**. Swipe to move between them. Each card is named after the record it came from. This page is read-only: it just shows what the records currently say. **Copy these highlights** copies the card; − and + change the text size.

## Contacts

The people you've bookmarked on the server, each followed by the tasks still open with them, with due dates (**due …**). The header shows **N bookmarked · M open**. A contact with nothing open still appears, so you can see that nothing is outstanding. If no one is bookmarked, the page says **No contact is bookmarked. Bookmark the people you are working with.**

## Quran

**A** heads the server band when the server's Quran module is on (see the web's
[Quran](../web/reading-review.md#quran)); the number is its surahs.

- The surahs in **Mushaf** or **Revelation** order; type a name or number to find one, and
  **Bookmarked** to show only the surahs bookmarked or holding bookmarked ayat (★) — ✎ counts
  the ayat with notes.
- The **Ayat with notes** tab lists every aya that has notes, notes linked to it, or a note
  waiting to be sent, in mushaf order under its surah: the aya, the start of its notes and the
  titles linked to it. Tap one to open its surah at that aya. It is built from the surahs saved on
  the phone, so it works offline too.
- The bookmark at the end of a row, or beside an open surah's name, bookmarks the **surah**.
- An open surah shows each aya vocalized, its **exegesis**, its **notes** (a long one folded) and
  the **notes linked** to it on the server, nested.
- On an aya, the bookmark marks **the aya**, and the note button **adds a note**. The note is
  appended to the aya's notes on the server, after a line with the date — existing notes are never
  replaced.
- Everything works offline. Each surah opened is saved on the phone (the cloud button saves all
  114 at once); bookmarks and notes made offline show at once (a note as *Waiting to be sent*)
  and go to the server as soon as it can be reached. A note is sent with its own reference, so
  one sent twice after a lost reply is still added only once.

## Excerpt library

The book icon after Highlights opens the web's [Excerpt library](../web/reading-review.md#excerpt-library):
2–3 pages taken at random from your ebooks, to read and sum up. The page needs the server; nothing
is kept on the phone.

- **The list**: filter by *To summarize*, *Summarized*, *Promoted*, *Set aside* or *All*, and search
  the title, author, summary and text. Each row shows the book, its summary (or the start of the
  text) and where the pages are in the book.
- **Make more**: pick 10, 20 or 50 and the server makes that many new samples in the background,
  from books chosen at random. The progress shows under the button. No AI is involved: the pages
  are simply cut from the book files.
- **A sample**: write a **One-line summary** (the keyboard's Done key saves it) and optional
  **Details**, then **Save** or **Save & next**. Read it under **Text** (when the book has real
  text; Arabic paragraphs are right-aligned) or **Pages** (the pages as images). **Open the book**
  opens the whole file; **Another place** takes 2–3 other pages from the same book; **Set aside**
  removes it from the list (**Bring back** returns it); **Promote to an Excerpt** makes it an
  Excerpt of its book once a summary is saved.
- **Read the pages**: **Read full screen** opens the sample's PDF in the app's own PDF viewer
  (zoom, pen, highlighter, saved into the file); **Open with…** hands it to another app
  (PocketBook, a browser…); tapping a page under **Pages** also opens it full screen. The PDF is
  downloaded once to `Nibras/excerpt-library/<book id>/` (the Nibras files folder), so your marks
  stay with it; they are not sent back to the server.
- **Covers**: each sample shows its book's cover — the book's own, else one made from its first
  page (or the cover inside an EPUB/MOBI).
