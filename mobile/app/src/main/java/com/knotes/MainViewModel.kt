package com.knotes

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {

    val settingsStore = SettingsStore(app)
    private val repo = NoteRepository(settingsStore)

    /**
     * The AI-answers folder. A second repository rather than a second mode on the first: this one
     * is read-only and may point at a folder that does not exist yet, and giving [repo] an optional
     * directory would put that "might not be there" case on the path the editor uses.
     */
    private val aiRepo = NoteRepository(settingsStore) { settingsStore.value.aiDir() }

    private val _aiNotes = MutableStateFlow<List<Note>>(emptyList())
    val aiNotes: StateFlow<List<Note>> = _aiNotes.asStateFlow()

    /** False until the AI folder has been read once: an empty list before that means "not read
     *  yet", not "the folder is empty", and the page must not say the latter while it loads. */
    private val _aiLoaded = MutableStateFlow(false)
    val aiLoaded: StateFlow<Boolean> = _aiLoaded.asStateFlow()

    /** Where the AI answers are read from, and whether that folder is actually there. */
    fun aiDirPath(): String = aiRepo.dirPath()
    fun aiDirExists(): Boolean = aiRepo.dirExists()

    /**
     * Re-read the AI folder. Called when the page opens and when its refresh is tapped, not on a
     * timer: the folder changes only when Syncthing writes to it, and polling a few hundred files
     * in the background is work nobody asked for.
     */
    fun refreshAiNotes() {
        viewModelScope.launch(Dispatchers.IO) {
            _aiNotes.value = if (aiRepo.dirExists()) aiRepo.listNotes() else emptyList()
            _aiLoaded.value = true
        }
    }

    /**
     * Save an AI answer's body after a highlight is toggled — the only write its reader makes.
     * Written in place: the name is the desktop's, so it is never rebuilt from tags here, and a
     * file already gone (Syncthing moved it) is not recreated.
     */
    fun saveAiAnswer(note: Note, text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!note.file.isFile) return@launch
            runCatching { note.file.writeText(if (text.endsWith("\n")) text else text + "\n") }
            _aiNotes.value = if (aiRepo.dirExists()) aiRepo.listNotes() else emptyList()
        }
    }

    /**
     * The homework folder (~/new/knotes-hw, synced): one note per assignment, answered on the phone
     * by highlighting the chosen option's letter — the highlight IS the answer — so its reader
     * saves, like the notes page's.
     */
    private val hwRepo = NoteRepository(settingsStore) { settingsStore.value.hwDir() }

    private val _hwNotes = MutableStateFlow<List<Note>>(emptyList())
    val hwNotes: StateFlow<List<Note>> = _hwNotes.asStateFlow()

    fun hwDirPath(): String = hwRepo.dirPath()
    fun hwDirExists(): Boolean = hwRepo.dirExists()

    fun refreshHomeworks() {
        viewModelScope.launch(Dispatchers.IO) {
            // The tutor's answer key sits in each assignment's .d folder; listing it as an
            // attachment would put the answers one tap away, so the homework cards leave it out.
            _hwNotes.value = if (hwRepo.dirExists()) {
                hwRepo.listNotes().map { n -> n.copy(fileNames = n.fileNames.filterNot { it.equals(HW_KEY_FILE, true) }) }
            } else emptyList()
        }
    }

    /** Save a homework's body (a highlight toggled), keeping its file name. */
    fun saveHomework(note: Note, text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!note.file.exists()) return@launch
            hwRepo.update(note, text, note.type, note.priority ?: 0, note.category)
            _hwNotes.value = hwRepo.listNotes()
        }
    }
    private val nibras = com.knotes.nibras.NibrasApi()

    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes.asStateFlow()

    /**
     * Files in the notes folder that aren't canonical notes — Syncthing drops in whatever other
     * machines put there. Kept in its own flow rather than folded into [notes] so the counted set
     * stays exactly "real notes": the header, the status notification and the KPI widget all read
     * [notes], and mixing foreign files in would inflate every one of those numbers.
     * See [NoteRepository.listUnrecognized].
     */
    private val _unrecognized = MutableStateFlow<List<Note>>(emptyList())
    val unrecognized: StateFlow<List<Note>> = _unrecognized.asStateFlow()

    init {
        // Reload notes whenever settings change (e.g. the directory was edited).
        viewModelScope.launch {
            settingsStore.state.collect { refresh() }
        }
        syncTaxonomy()
    }

    /** Best-effort: refresh the "type" codes from the backend's modules and the "category" codes from
     *  its bookmarked departments, so captures map to the right record on import. Runs off the UI
     *  thread; on ANY failure (no URL, offline, bad credentials) it silently keeps the current cached/
     *  default codes — note-taking never depends on the network. */
    fun syncTaxonomy() {
        val base = settingsStore.value.nibrasBaseUrl.trim()
        if (base.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val s = settingsStore.value
            com.knotes.nibras.NibrasApi.configure(base, s.nibrasUsername, s.nibrasPassword, s.nibrasSecondUrl)
            val types = runCatching { nibras.fetchModules(base) }.getOrNull()?.takeIf { it.isNotEmpty() }
            val cats = runCatching { nibras.fetchDepartments(base) }.getOrNull()?.takeIf { it.isNotEmpty() }
            val layouts = runCatching { nibras.fetchFolderLayouts(base) }.getOrNull()?.takeIf { it.isNotEmpty() }
            if (types != null || cats != null || layouts != null) {
                val cur = settingsStore.value
                settingsStore.save(
                    cur.copy(
                        types = types ?: cur.types,
                        categories = cats ?: cur.categories,
                        folderLayouts = layouts ?: cur.folderLayouts,
                    ),
                )
            }
        }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            _notes.value = repo.listNotes()
            _unrecognized.value = repo.listUnrecognized()
        }
    }

    fun add(text: String, type: String?, priority: Int, category: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveNew(text, type, priority, category)
            _notes.value = repo.listNotes()
            _unrecognized.value = repo.listUnrecognized()
            com.knotes.status.StatusService.refresh(getApplication())  // update today's count
            com.knotes.reminder.KpiWidget.refresh(getApplication())
            // A task typed in the app belongs on the Today's tasks widget as much as one typed
            // into the widget's own add bar; without this it would not appear there until the
            // next half-hourly redraw.
            com.knotes.reminder.TodayTasksWidget.refresh(getApplication())
            com.knotes.reminder.TasksBoardWidget.refresh(getApplication())
        }
    }

    fun update(note: Note, text: String, type: String?, priority: Int, category: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.update(note, text, type, priority, category)
            _notes.value = repo.listNotes()
            _unrecognized.value = repo.listUnrecognized()
        }
    }

    /**
     * Rewrite a note's body only, keeping its type/priority/category — so the file keeps its name.
     *
     * Used by the reading screen, where every tap saves. The general [update] takes the tag fields
     * because the editor can change them; passing the note's own values back through it is how a
     * body-only save avoids renaming the file (the name encodes the tags) and so avoids dragging
     * the note to a new position in the list on every highlight.
     */
    fun saveBody(note: Note, text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            // The note's file is gone: it was renamed under us, which is what a tag change does
            // (the name encodes the tags). Writing anyway would recreate the pre-rename file and
            // leave two notes. The rename already carried this body with it, so there is nothing
            // to save — and guessing is worse than doing nothing.
            if (!note.file.exists()) {
                return@launch
            }
            repo.update(note, text, note.type, note.priority ?: 0, note.category)
            _notes.value = repo.listNotes()
            _unrecognized.value = repo.listUnrecognized()
        }
    }

    /**
     * Change a note's tags (and body) and hand back the note as it now exists.
     *
     * The callback matters: the file NAME encodes the tags, so changing a priority renames the
     * file. A screen still holding the old [Note] would then write the body to a path that no
     * longer exists — recreating the pre-rename file and leaving two notes where there was one.
     * Callers must adopt the note this returns.
     */
    fun retag(
        note: Note,
        text: String,
        type: String?,
        priority: Int,
        category: String?,
        onDone: (Note?) -> Unit,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            // One retag at a time, and against the note as it is NOW: a second tap that lands
            // before the first has finished still carries the pre-rename note, whose file is gone.
            val updated = retagLock.withLock {
                val current = renamedTo[note.file.absolutePath]?.let(repo::noteAt) ?: note
                val target = repo.update(current, text, type, priority, category)
                if (target != null) {
                    renamedTo[note.file.absolutePath] = target
                    renamedTo[current.file.absolutePath] = target
                }
                target?.let(repo::noteAt)
            }
            // Hand the screen its note first: re-reading every note for the list takes a moment
            // on a big folder, and until the screen has the new note the tap looks ignored.
            withContext(Dispatchers.Main) { onDone(updated) }
            _notes.value = repo.listNotes()
            _unrecognized.value = repo.listUnrecognized()
        }
    }

    private val retagLock = Mutex()

    /** Old path → where a retag moved that note, so a stale [Note] still finds its file. */
    private val renamedTo = java.util.concurrent.ConcurrentHashMap<String, java.io.File>()

    fun delete(note: Note) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.delete(note)
            _notes.value = repo.listNotes()
            _unrecognized.value = repo.listUnrecognized()
            com.knotes.status.StatusService.refresh(getApplication())
            com.knotes.reminder.KpiWidget.refresh(getApplication())
        }
    }
}

/** The answer key's name in a homework's companion folder (knotes-hw CLAUDE.md). */
private const val HW_KEY_FILE = "key.md"
