/**
 * Custom tool pages that can be enabled/disabled in Settings (Settings + Help are always on).
 * `key` matches the route path without its leading slash.
 */
export interface ToolPage {
  key: string;
  label: string;
}

export const TOGGLEABLE_PAGES: ToolPage[] = [
  { key: 'calendar', label: 'Calendar' },
  { key: 'diary', label: 'Diary' },
  { key: 'kanban', label: 'Kanban' },
  { key: 'inbox', label: 'Work inbox' },
  { key: 'dashboards', label: 'Dashboards' },
  { key: 'bookmarks', label: 'All bookmarks' },
  { key: 'indicators', label: 'Indicators' },
  { key: 'insights', label: 'Insights' },
  { key: 'sprints', label: 'Sprints' },
  { key: 'reports', label: 'Reports' },
  { key: 'maintenance', label: 'Maintenance' },
  { key: 'parameters', label: 'Parameters' },
  { key: 'admin', label: 'Admin' },
  { key: 'batch', label: 'Batch entry' },
  { key: 'import-files', label: 'Import files' },
  { key: 'file-processor', label: 'File processor' },
  { key: 'import', label: 'Import notes' },
  { key: 'media-download', label: 'YouTube download' },
  { key: 'images', label: 'Image renamer' },
  { key: 'sites', label: 'Static website' },
  { key: 'audit', label: 'Audit log' },
  { key: 'checklists', label: 'Checklists' },
  { key: 'checklists/view', label: 'Checklists (week)' },
  { key: 'flashcards', label: 'Flash cards' },
  { key: 'highlights', label: 'Highlights' },
  { key: 'local-notes', label: 'Local notes' },
  { key: 'videos', label: 'Videos' },
  { key: 'excerpt-library', label: 'Excerpt library' },
  { key: 'catalog', label: 'Disk catalogue' },
  { key: 'expenses', label: 'Expenses' },
];

export const pageSettingKey = (key: string) => `page.${key}.enabled`;

/** All the keys to fetch in one go. */
export const PAGE_SETTING_KEYS = TOGGLEABLE_PAGES.map((p) => pageSettingKey(p.key));

/** A page is enabled unless its setting is explicitly "false". */
export function pageEnabled(settings: Record<string, string> | undefined, key: string): boolean {
  return settings?.[pageSettingKey(key)] !== 'false';
}

/**
 * Toggleable *features* — pieces of UI that aren't whole routes, so [TOGGLEABLE_PAGES] can't
 * express them. Same storage shape and same default-on rule, a separate namespace so a feature key
 * can never collide with a route name.
 */
export interface ToolFeature {
  key: string;
  label: string;
  description: string;
}

export const TOGGLEABLE_FEATURES: ToolFeature[] = [
  {
    key: 'rss',
    label: 'RSS feeds',
    description: 'The per-module “RSS (bookmarked)” feed link in the sidebar.',
  },
  {
    key: 'moduleReports',
    label: 'Standard reports per module',
    description:
      'The built-in report shortcuts in the sidebar (Top priority, Without department, …). Your own saved searches are unaffected.',
  },
  {
    key: 'codename',
    label: 'Release codename',
    description:
      'The release’s nickname — “Serenity” — beside the version number in the sidebar header and the status bar. The version itself is always shown; this hides only the name.',
  },
  {
    key: 'resourceExtras',
    label: 'Resource detail fields',
    description:
      'Full text, Highlights, Comments, URL and Read-on on the Resources form and record. Turning them off only hides them — nothing already written is changed or lost.',
  },
  {
    key: 'repo2',
    label: 'Repository 2',
    description:
      'The “Repo 2” button on a record. Turn it off if you keep everything in repository 1 — the folder still exists and the keyboard shortcut still works, this only hides the button.',
  },
  {
    key: 'repo3',
    label: 'Repository 3',
    description:
      'The “Repo 3” (dismissed) button on a record. Same as above: hiding the button changes nothing on disk.',
  },
  {
    key: 'resourceFromUrl',
    label: 'New resource from a URL',
    description:
      'The link button beside “New” on Resources: paste an article’s address and the server reads the page to fill in the form, cover image included.',
  },
];

export const featureSettingKey = (key: string) => `feature.${key}.enabled`;

export const FEATURE_SETTING_KEYS = TOGGLEABLE_FEATURES.map((f) => featureSettingKey(f.key));

/** A feature is enabled unless its setting is explicitly "false". */
export function featureEnabled(settings: Record<string, string> | undefined, key: string): boolean {
  return settings?.[featureSettingKey(key)] !== 'false';
}
