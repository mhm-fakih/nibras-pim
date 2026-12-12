# Tasks, Kanban & Sprints

Tasks are where work gets done. This page covers the task-specific features, the **Kanban** board
that shows tasks under their goals, **time tracking**, and **Sprints** for committing to a block of
work.

## Tasks in brief

Besides the common fields, a task has:

| Field | Use |
|---|---|
| **Status** | Where it stands (your own list of statuses — see [Parameters](administration.md#parameters)). |
| **Goal** | The bookmarked goal it serves. |
| **% complete** | Progress. |
| **Planned duration (min)** | Your estimate in minutes; sprints add these up. |
| **Start**, **End** | Dates. A task is **overdue** — bookmarked, with an active status (none, or one marked active such as Needs Action, In progress, Pending) and past its end date. That one definition is used by the **Overdue** report and list checkbox, the dashboard count, the desktop notification, the work board's red date and the phone's notification. |
| **Urgent** | A flag separate from priority. |
| **Order #** | Position among a goal's tasks. |
| **Repeats** | See [Repeating tasks](records.md#repeating-tasks-and-plans). |
| **People** | The contacts the task is with (when Contacts is enabled). |

The Tasks list opens with **Active only** ticked, so finished tasks stay out of the way, and it has
a **Context** filter besides **Status** and **Priority** — see
[Filtering a module's list](search.md#filtering-a-modules-list).

### Completing a task

Click the **✓** circle in the detail pane (**Click to mark complete**). This stamps the completion
date and removes the task's bookmark. If your administrator has set a **Status on completion** in
[Settings](settings.md#tasks-and-other-preferences), the task also moves to that status. Click again
to reopen.

### Linking tasks to goals

Choose a goal in the task form's **Goal** picker (only bookmarked goals are offered). You can also
add tasks straight from a goal: open the goal and type in **+ Add a task to this goal…**, then press
**Enter**.

A task that has a goal gets a **+ Subtask** button. It asks for a **Summary** and creates a new task
on the same goal, ordered right after its parent.

## Time tracking

On a task's detail pane:

1. Click **Track** to start a session. A running clock appears.
2. Optionally type a **Summary (optional)** of what you did.
3. Click **Stop** (or press **Enter** in the summary box).

Stopping creates a **Journal** entry linked to the task, covering the session — it appears under the
task's **Related** records and on the calendar. Starting a timer on another task stops and saves the
current one first.

!!! note "Forgotten timers"
    A session stops on its own after a maximum length (60 minutes unless changed in
    [Settings](settings.md#tasks-and-other-preferences)), and is saved as ending at that cut-off.
    With [desktop notifications](settings.md#notifications) on, the app also reminds you
    when no timer is running and the hour has neither a plan nor a journal entry.

## Work inbox

New work rarely arrives as a finished task. The **work inbox** takes it as it comes: a line, a
paragraph, a pasted message. You decide later what it belongs to.

- **Capture**: press **w** anywhere (or the ✓+ button at the bottom of the side rail), type, and
  press **Ctrl+Enter**. The text is kept exactly as written. Tick **One capture per line** to add
  several at once. Optional hints: **>CODE** points at a goal by its code, **>g12** at goal 12,
  **>t12** at task 12; the usual **?status p2 !** and dates apply when it becomes a task.
- **Triage** on **Work inbox** (sidebar → **Views**, or **g x**). Each capture shows up to six
  suggestions — open tasks and goals with similar words, your hints first. Click one (or press its
  number) to link the capture to it:
    - linked to a **task**, the text is added to the task's notes under a dated heading;
    - linked to a **goal**, it waits under that goal (tab **Under a goal**, and in the goal's row on
      the board) until you make it a task.
- The other actions, each with a key: **l** link (search any open task or goal), **n** new task
  (pick its goal and column), **g** new goal, **s** split into several captures, **e** edit,
  **a** archive, **d** drop. Archived and dropped captures are kept (tabs **Archived** and **Dropped**) and can be brought back
  (**u**, also from under a goal). The selected capture's buttons show their keys, and each tab
  shows how many captures it holds.
- A capture that became a task stays, linked to it (tab **Linked / made**), as the record of where
  the task came from.
- **From your notes**: notes of type **T** or **G** at priority **4** (the phone's Top priority
  widget) go to the inbox by themselves, checked every five minutes, each note once. Editing the
  note updates its capture until you triage it; a dropped one never comes back. Turn it on or off,
  or change the types and priority, in **Settings → Files & storage → Notes to the Work inbox**.
- **On the phone**: the app's **Work inbox** page (server band of the rail) shows the same inbox,
  and works offline — see the mobile guide.

## Kanban

**Kanban** (sidebar → **Views**, or **g k**) shows **bookmarked goals and their tasks**, one column
per **department**. It is also the app's home page: opening the app's address lands here.

**Kanban** has two modes, switched at the top and remembered:

- **My work** (the default) answers "what is expected of me now". Columns by status: **Inbox**,
  **Next**, **Doing** (a limit of 3, flagged when over), **Waiting**, **Done this week**; a row per
  goal that is starred or has a card, then **No goal**.
    - A task shows when it is open and starred, urgent, due within 14 days or past due by at most 14,
      recently in progress or waiting, the next task of a starred goal, or new (14 days, or just
      made from a capture). Everything else stays off the board.
    - **Today**, across the top: what is due or overdue, urgent, or in progress.
    - The chips above warn about Doing over its limit, starred goals with no next task, stale cards
      (unchanged for 14 days) and tasks without a goal. **To review** opens the tasks that claim to
      be in progress or waiting but haven't been touched for months, and those past due by more than
      14 days. A card's date is red only when the task is overdue (bookmarked, active status, past due). Send each to Next, Doing or Done, or **Defer** it.
    - **Drag** a task to another column to change its status, to another row to change its goal.
      Drag a capture onto a goal's Inbox cell to file it under that goal, or into a column to make
      it a task there.
- **Starred, by department** is the board described below.

- Each column lists its **Goals**, with each goal's open tasks nested under the goal card.
- **Tasks — no goal** lists tasks in that department that aren't attached to a shown goal.
- Tasks appear if they are bookmarked *or* belong to a bookmarked goal.
- Finished tasks stay for 7 days, struck through, then drop off.
- Within a list, open tasks come first, then by priority and newest.

Click a card to go to its module. If the board is empty, bookmark some goals or tasks.

!!! tip "Keep tasks attached to goals"
    The board is designed to make goal-less tasks stand out. Linking a task to a goal moves it under
    that goal's card.

## Sprints

A **sprint** is a dated block of committed work — say *Tuesday morning* — drawn from your bookmarked
tasks. Open **Sprints** from the sidebar.

### Creating a sprint

1. Click **New sprint**.
2. Give it a **Name** (optional), a **Start** and an **End**.
3. Click **Create**.

The sprint also appears on the [Calendar](calendar.md) as a block.

### Committing tasks

The right-hand panel, **Bookmarked tasks**, lists unfinished bookmarked tasks not yet in the sprint,
most-slipped first. Tick the ones you want and click **Commit n (time)**.

The sprint board then shows:

- **Planned** — the total planned duration of the committed tasks.
- **Window** — the length of the sprint. If the plan is longer than the window, a warning says so.
- **n/m done** and a progress bar.
- A note listing any tasks **counted at the default** because they have no planned duration.
- **slipped n×** on tasks that were committed to earlier sprints and not finished.

Each committed task has a **Track** button for time tracking and an × to **Remove from this
sprint**.

### Reviewing

Tick a task's checkbox when it is done — ticking *is* the review, and it completes the task. When the
sprint is over, click **Close review** to lock it (**Reviewed**). **Re-open** unlocks it.

!!! warning
    The bin icon (**Delete this sprint**) deletes the sprint immediately, without asking.
