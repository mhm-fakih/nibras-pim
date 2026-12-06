// Keyboard-shortcut catalog. Drives the Shift+? help overlay and the `g`-chord navigation so the app
// can be driven mouselessly.

export interface ShortcutItem {
  keys: string;
  desc: string;
}
export interface ShortcutGroup {
  title: string;
  items: ShortcutItem[];
}

/** `g` then <key> -> route. Shown in the help under "Go to". */
export const GO_TO: { key: string; path: string; label: string }[] = [
  { key: 't', path: '/tasks', label: 'Tasks' },
  { key: 'g', path: '/goals', label: 'Goals' },
  { key: 'n', path: '/notes', label: 'Notes' },
  { key: 'j', path: '/journals', label: 'Journal' },
  { key: 'p', path: '/planners', label: 'Planner' },
  { key: 'r', path: '/resources', label: 'Resources' },
  { key: 'w', path: '/writings', label: 'Writings' },
  { key: 'c', path: '/calendar', label: 'Calendar' },
  { key: 'k', path: '/kanban', label: 'Kanban' },
  { key: 'x', path: '/inbox', label: 'Work inbox' },
  { key: 'b', path: '/bookmarks', label: 'Bookmarks' },
  { key: 'i', path: '/indicators', label: 'Indicators' },
  { key: 'a', path: '/admin', label: 'Admin' },
  { key: 'm', path: '/import', label: 'Import notes' },
  { key: 's', path: '/settings', label: 'Settings' },
];

export const SHORTCUTS: ShortcutGroup[] = [
  {
    title: 'Global',
    items: [
      { keys: '?', desc: 'Show / hide this shortcuts help' },
      { keys: '/', desc: 'Focus the global search' },
      { keys: 'w', desc: 'Capture work to the Inbox (free text, linked later)' },
      { keys: 'g then …', desc: 'Go to a module/tool (see "Go to" below)' },
      { keys: 'Esc', desc: 'Close dialog / form, or go back to the list' },
    ],
  },
  {
    title: 'List (middle pane)',
    items: [
      { keys: 'j', desc: 'Select next record' },
      { keys: 'k', desc: 'Select previous record' },
      { keys: 'o', desc: 'Open the selected record' },
      { keys: 'n', desc: 'New record' },
    ],
  },
  {
    title: 'Record (detail pane)',
    items: [
      { keys: 'e', desc: 'Edit the selected record' },
      { keys: 'f then 1 / 2 / 3', desc: 'Open the record folder in repository 1 / 2 / 3' },
    ],
  },
  {
    title: 'Quick-edit (with a record selected)',
    items: [
      { keys: 'p', desc: 'Set priority (type a number, Enter)' },
      { keys: '#', desc: 'Set type (pick a code)' },
      { keys: '?', desc: 'Set status (pick a code)' },
      { keys: '@', desc: 'Set context (pick a code)' },
      { keys: 'd', desc: 'Set department (pick a code)' },
      { keys: 'c', desc: 'Set course (pick a code)' },
      { keys: '*', desc: 'Toggle bookmark' },
      { keys: 'l', desc: 'Link: a note to a record, or notes to this record' },
    ],
  },
  {
    title: 'Work inbox',
    items: [
      { keys: '↑ / ↓', desc: 'Previous / next capture' },
      { keys: '1 … 6', desc: 'Accept that suggestion (link to the task or goal)' },
      { keys: 'l', desc: 'Link to a task or goal (search)' },
      { keys: 'n / g', desc: 'Make it a new task / a new goal' },
      { keys: 's', desc: 'Split into several captures' },
      { keys: 'e', desc: 'Edit the text' },
      { keys: 'a / d', desc: 'Archive / drop it (kept, out of the inbox)' },
    ],
  },
  {
    title: 'Calendar',
    items: [{ keys: 'click a day', desc: "Get/create that day's summary journal (smm) and open it" }],
  },
];
