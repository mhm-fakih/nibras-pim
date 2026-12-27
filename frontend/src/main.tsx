import { installLatinKeys } from './util/latinKeys';
// First of all: shortcuts work whatever the keyboard layout (Arabic ح is p).
installLatinKeys();
import React from 'react';
import ReactDOM from 'react-dom/client';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ThemeProvider } from '@mui/material/styles';
import CssBaseline from '@mui/material/CssBaseline';
import { LocalizationProvider } from '@mui/x-date-pickers/LocalizationProvider';
import { AdapterDateFns } from '@mui/x-date-pickers/AdapterDateFnsV3';
// en-GB starts the week on Monday and uses ISO week numbering (for the mini-calendar + all pickers).
import { enGB } from 'date-fns/locale';
import { theme } from './theme';
import { AppShell } from './components/AppShell';
import { GlobalQuickNote } from './components/GlobalQuickNote';
import { AuthProvider } from './hooks/useAuth';
import { RequireAuth } from './components/RequireAuth';
import { ChangePasswordDialog } from './components/ChangePasswordDialog';
import { SetupWizard } from './components/SetupWizard';
import { LoginPage } from './pages/LoginPage';
import { UsersPage } from './pages/UsersPage';
import { PermissionsPage } from './pages/PermissionsPage';
import { ShortcutsProvider } from './components/ShortcutsProvider';
import { NotificationWatcher } from './components/NotificationWatcher';
import { UsageTracker } from './components/UsageTracker';
import { UsagePage } from './pages/UsagePage';
import { BookPage } from './pages/BookPage';
import { TitleMarks } from './components/TitleMarks';
import { CalendarPage } from './pages/CalendarPage';
import { RecordReadPage } from './pages/RecordReadPage';
import { ChecklistDashboardPage } from './pages/ChecklistDashboardPage';
import { ChecklistsPage } from './pages/ChecklistsPage';
import { SettingsPage } from './pages/SettingsPage';
import { AuditPage } from './pages/AuditPage';
import { ImportNotesPage } from './pages/ImportNotesPage';
import { BatchEntryPage } from './pages/BatchEntryPage';
import { ImportFilesPage } from './pages/ImportFilesPage';
import { FileProcessorPage } from './pages/FileProcessorPage';
import { MediaDownloadPage } from './pages/MediaDownloadPage';
import { QuranPage } from './pages/QuranPage';
import { ExcerptLibraryPage } from './pages/ExcerptLibraryPage';
import { VideosPage } from './pages/VideosPage';
import { SlidesPage } from './pages/SlidesPage';
import { ImagesPage } from './pages/ImagesPage';
import { CatalogPage } from './pages/CatalogPage';
import { KanbanPage } from './pages/KanbanPage';
import { DashboardsPage } from './pages/DashboardsPage';
import { DashboardViewPage } from './pages/DashboardViewPage';
import { AdminPage } from './pages/AdminPage';
import { SearchPage } from './pages/SearchPage';
import { BookmarksPage } from './pages/BookmarksPage';
import { IndicatorsPage } from './pages/IndicatorsPage';
import { InsightsPage } from './pages/InsightsPage';
import { FlashCardsPage } from './pages/FlashCardsPage';
import { HighlightsPage } from './pages/HighlightsPage';
import { AllHighlightsPage } from './pages/AllHighlightsPage';
import { LocalNotesPage } from './pages/LocalNotesPage';
import { RouteTitle } from './components/RouteTitle';
import { ReportPrintPage } from './pages/ReportPrintPage';
import { ShelfMapPage } from './pages/ShelfMapPage';
import { ExpensesPage } from './pages/ExpensesPage';
import { ReportsPage } from './pages/ReportsPage';
import { MaintenancePage } from './pages/MaintenancePage';
import { SprintsPage } from './pages/SprintsPage';
import { ParametersPage } from './pages/ParametersPage';
import { HelpPage } from './pages/HelpPage';
import { TrashPage } from './pages/TrashPage';
import { SitesPage } from './pages/SitesPage';
import { useModules } from './hooks/useModules';
import { TodayPage } from './pages/TodayPage';
import { DiaryPage } from './pages/DiaryPage';
import { InboxPage } from './pages/InboxPage';

const queryClient = new QueryClient({
  defaultOptions: { queries: { refetchOnWindowFocus: false, staleTime: 30_000 } },
});

/**
 * Any UNKNOWN route lands on the first enabled module (by sortOrder) rather than a hardcoded
 * /tasks — which may be disabled. Falls back to /tasks only until modules have loaded.
 *
 * The homepage `/` goes to /kanban; the Today page is at /today.
 */
function HomeRedirect() {
  const { enabled, isLoading } = useModules();
  if (isLoading) return null;
  // The first record module — the Quran page is listed first but is not where the app opens.
  const first = enabled.find((m) => m.moduleKey !== 'quran');
  return <Navigate to={`/${first?.moduleKey ?? 'tasks'}`} replace />;
}

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <QueryClientProvider client={queryClient}>
      <ThemeProvider theme={theme}>
        <LocalizationProvider dateAdapter={AdapterDateFns} adapterLocale={enGB}>
          <CssBaseline />
          <BrowserRouter basename={new URL(document.baseURI).pathname}>
            <RouteTitle />
            <AuthProvider>
            <Routes>
              {/* Public: login, and the chrome-free dashboard view (meant for a TV/kiosk with no
                  session at all — see PublicDashboardService on the backend). */}
              <Route path="/login" element={<LoginPage />} />
              <Route path="/dashboards/:id/view" element={<DashboardViewPage />} />
              {/* Everything else requires a signed-in user. */}
              <Route
                path="/*"
                element={
                  <RequireAuth>
                    <ChangePasswordDialog />
                    <SetupWizard />
                    <ShortcutsProvider>
                      <NotificationWatcher />
                      <UsageTracker />
                      <TitleMarks />
                      <Routes>
                        <Route path="/calendar" element={<CalendarPage />} />
                        {/* Chrome-free, narrow reading view for a single record — opened in a new
                            tab (e.g. from a calendar event) so the page it was opened from stays put. */}
                        <Route path="/read/:entity/:id" element={<RecordReadPage />} />
                        {/* The phone's checklists for a week, read-only, fitted to one screen with no
                            navigation around it — opened in its own tab from the side rail. */}
                        <Route path="/checklists/view" element={<ChecklistDashboardPage />} />
                        {/* A record's document as slides, on a page of its own (opened from the viewer). */}
                        <Route path="/slides" element={<SlidesPage />} />
                        <Route path="/videos" element={<VideosPage />} />
                        {/* The same checklists to tick, annotate and edit, inside the app. */}
                        <Route path="/checklists" element={<ChecklistsPage />} />
                        <Route path="/kanban" element={<KanbanPage />} />
                        <Route path="/dashboards" element={<DashboardsPage />} />
                        <Route path="/bookmarks" element={<BookmarksPage />} />
                        <Route path="/indicators" element={<IndicatorsPage />} />
                        <Route path="/insights" element={<InsightsPage />} />
                        <Route path="/usage" element={<UsagePage />} />
                        <Route path="/book" element={<BookPage />} />
                        <Route path="/flashcards" element={<FlashCardsPage />} />
                        <Route path="/highlights" element={<HighlightsPage />} />
                        <Route path="/local-notes" element={<LocalNotesPage />} />
                        <Route path="/sprints" element={<SprintsPage />} />
                        <Route path="/reports" element={<ReportsPage />} />
                        <Route
                          path="/maintenance"
                          element={
                            <RequireAuth permission="content.write">
                              <MaintenancePage />
                            </RequireAuth>
                          }
                        />
                        {/* Chrome-free, print-ready. Authed like any report read, but
                            deliberately outside the shell: see ReportPrintPage. */}
                        <Route path="/reports/:id/print" element={<ReportPrintPage />} />
                        {/* Built-in report: where resources physically are. Print-ready like the above. */}
                        <Route path="/reports/shelf-map" element={<ShelfMapPage />} />
                        {/* Built-in report: every ==marked== passage on one long page, with the count. */}
                        <Route path="/reports/all-highlights" element={<AllHighlightsPage />} />
                        <Route
                          path="/admin"
                          element={
                            <RequireAuth permission="tools.admin">
                              <AdminPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/users"
                          element={
                            <RequireAuth permission="users.manage">
                              <UsersPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/permissions"
                          element={
                            <RequireAuth permission="users.manage">
                              <PermissionsPage />
                            </RequireAuth>
                          }
                        />
                        <Route path="/search" element={<SearchPage />} />
                        <Route
                          path="/import"
                          element={
                            <RequireAuth permission="content.write">
                              <ImportNotesPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/batch"
                          element={
                            <RequireAuth permission="content.write">
                              <BatchEntryPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/file-processor"
                          element={
                            <RequireAuth permission="content.write">
                              <FileProcessorPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/media-download"
                          element={
                            <RequireAuth permission="tools.admin">
                              <MediaDownloadPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/import-files"
                          element={
                            <RequireAuth permission="content.write">
                              <ImportFilesPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/expenses"
                          element={
                            <RequireAuth>
                              <ExpensesPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/catalog"
                          element={
                            <RequireAuth>
                              <CatalogPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/images"
                          element={
                            <RequireAuth permission="content.write">
                              <ImagesPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/sites"
                          element={
                            <RequireAuth permission="content.write">
                              <SitesPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/settings"
                          element={
                            <RequireAuth permission="tools.settings">
                              <SettingsPage />
                            </RequireAuth>
                          }
                        />
                        {/* Parameter (lookup) data entry — its own capability, so the
                            PARAMETERS_DATA_ENTRY role reaches it without tools.settings. */}
                        <Route
                          path="/parameters"
                          element={
                            <RequireAuth permission="params.write">
                              <ParametersPage />
                            </RequireAuth>
                          }
                        />
                        <Route path="/help" element={<HelpPage />} />
                        <Route
                          path="/audit"
                          element={
                            <RequireAuth permission="tools.audit">
                              <AuditPage />
                            </RequireAuth>
                          }
                        />
                        <Route
                          path="/trash"
                          element={
                            <RequireAuth permission="content.write">
                              <TrashPage />
                            </RequireAuth>
                          }
                        />
                        {/* The landing page is the Kanban board. Today (what was just created /
                            just touched, per module) keeps its own address. */}
                        <Route path="/" element={<Navigate to="/kanban" replace />} />
                        <Route path="/today" element={<TodayPage />} />
                        <Route path="/diary" element={<DiaryPage />} />
                        <Route path="/inbox" element={<InboxPage />} />
                        <Route path="/quran" element={<QuranPage />} />
                        <Route path="/excerpt-library" element={<ExcerptLibraryPage />} />
                        <Route path="/:entity" element={<AppShell />} />
                        <Route path="*" element={<HomeRedirect />} />
                      </Routes>
                      {/* Quick add (note / board) on every page that has no bar of its own. */}
                      <GlobalQuickNote />
                    </ShortcutsProvider>
                  </RequireAuth>
                }
              />
            </Routes>
            </AuthProvider>
          </BrowserRouter>
        </LocalizationProvider>
      </ThemeProvider>
    </QueryClientProvider>
  </React.StrictMode>,
);
