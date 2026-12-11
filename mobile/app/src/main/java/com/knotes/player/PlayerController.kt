package com.knotes.player

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.knotes.R
import com.knotes.SettingsStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Activity-scoped client of [PlaybackService]. The actual ExoPlayer lives in the (foreground) service
 * so playback survives navigation, backgrounding, and the screen turning off; this holds a
 * [MediaController] bound to it and mirrors the bits the UI observes. Durable playback knobs
 * (speed/gain/skip) and the sleep timer / auto-bookmark options are pushed down to the service.
 */
@OptIn(UnstableApi::class)
class PlayerController(app: Application) : AndroidViewModel(app) {

    private val prefs =
        app.getSharedPreferences(PlaybackService.PLAYER_PREFS, Application.MODE_PRIVATE)

    private var controller by mutableStateOf<MediaController?>(null)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var pendingOpen: File? = null

    /** The [MediaController] (which is a [Player]) once connected — drives the PlayerView/scrubber. */
    val player: Player? get() = controller

    /**
     * The file currently loaded, or null when nothing has been played yet. Starts as the last-played
     * one, so the mini player is there at once instead of seconds later, when the service connects.
     */
    var currentFile by mutableStateOf(PlayerResume.lastFile(app))
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var duration by mutableStateOf(0L)
        private set

    /** The player's colours: dark, light, or as the phone — see [PlayerTheme]. */
    var themeMode by mutableStateOf(PlayerThemeMode.from(prefs.getString(K_THEME, null)))
        private set

    fun changeThemeMode(mode: PlayerThemeMode) {
        themeMode = mode
        prefs.edit().putString(K_THEME, mode.name).apply()
    }

    /** After the phone restarts, a notification offers the last file — see [PlayerResume]. */
    var showAfterRestart by mutableStateOf(
        prefs.getBoolean(PlayerResume.PREF_SHOW_AFTER_RESTART, PlayerResume.DEFAULT_SHOW_AFTER_RESTART)
    )
        private set

    fun changeShowAfterRestart(enabled: Boolean) {
        showAfterRestart = enabled
        prefs.edit().putBoolean(PlayerResume.PREF_SHOW_AFTER_RESTART, enabled).apply()
    }

    // Durable playback knobs — the three sliders in the player's options panel.
    //
    // All three persist. They read as per-file state and are not: someone who listens at 1.15x
    // with a 30-second skip wants that on the next file and on the next launch, and having to
    // re-set them every time the app is killed is the kind of small tax that makes an option feel
    // broken. They used to be plain in-memory defaults while every other knob around them was
    // stored, so they silently reverted (skip to 10s, speed to 1x, volume to 0 dB) on restart.
    //
    // The restored values reach the service through [syncFromController], which re-asserts them
    // when the MediaController connects — so nothing extra is needed here for them to take effect.
    var speed by mutableStateOf(prefs.getFloat(K_SPEED, 1f))
        private set
    var gainDb by mutableStateOf(prefs.getFloat(K_GAIN_DB, 0f))
        private set

    /** Seconds the ⏪/⏩ buttons move by. */
    var skipPrimary by mutableStateOf(prefs.getInt(K_SKIP_SECS, 10))
        private set

    /** Seconds to rewind from the playhead when adding a bookmark (you want the line just read). */
    var bookmarkRewind by mutableStateOf(prefs.getInt(K_BOOKMARK_REWIND, 7))
        private set

    /** Window (seconds) within which a second bookmark tap bumps the last bookmark's priority. */
    var bookmarkDoubleSecs by mutableStateOf(prefs.getInt(K_BOOKMARK_DOUBLE, 3))
        private set

    // Player options. [autoBookmarkOnPause] persists; the sleep timer is intentionally transient.
    var autoBookmarkOnPause by mutableStateOf(prefs.getBoolean(K_AUTO_BOOKMARK, false))
        private set

    /**
     * Bookmark-on-pause switches with the Bluetooth connection: on with headphones (pausing from
     * them, away from the phone, is when a mark is wanted), off on the phone's speaker. While set,
     * [autoBookmarkOnPause] is kept but not used. The service applies it; this only mirrors it.
     */
    var bookmarkFollowsBluetooth by mutableStateOf(
        prefs.getBoolean(PlaybackService.PREF_BOOKMARK_FOLLOWS_BT, PlaybackService.DEFAULT_BOOKMARK_FOLLOWS_BT)
    )
        private set

    /** A Bluetooth audio output is connected right now — see [BluetoothAudio]. */
    var bluetoothConnected by mutableStateOf(false)
        private set
    private val bluetoothWatch = BluetoothAudio.watch(app) { bluetoothConnected = it }

    /** Whether a pause would drop a bookmark at this moment, whichever way it is decided. */
    val bookmarkOnPauseActive: Boolean
        get() = if (bookmarkFollowsBluetooth) bluetoothConnected else autoBookmarkOnPause

    fun changeBookmarkFollowsBluetooth(enabled: Boolean) {
        bookmarkFollowsBluetooth = enabled
        prefs.edit().putBoolean(PlaybackService.PREF_BOOKMARK_FOLLOWS_BT, enabled).apply()
    }

    // The night sleep timer: playback started between [nightStart] and [nightEnd] (whole hours)
    // pauses after [nightMinutes]. The service starts it; these are its settings.
    var nightTimerEnabled by mutableStateOf(
        prefs.getBoolean(PlaybackService.PREF_NIGHT_ENABLED, PlaybackService.DEFAULT_NIGHT_ENABLED)
    )
        private set
    var nightStart by mutableStateOf(prefs.getInt(PlaybackService.PREF_NIGHT_START, PlaybackService.DEFAULT_NIGHT_START))
        private set
    var nightEnd by mutableStateOf(prefs.getInt(PlaybackService.PREF_NIGHT_END, PlaybackService.DEFAULT_NIGHT_END))
        private set
    var nightMinutes by mutableStateOf(prefs.getInt(PlaybackService.PREF_NIGHT_MINUTES, PlaybackService.DEFAULT_NIGHT_MINUTES))
        private set

    fun changeNightTimer(enabled: Boolean) {
        nightTimerEnabled = enabled
        prefs.edit().putBoolean(PlaybackService.PREF_NIGHT_ENABLED, enabled).apply()
    }

    fun changeNightStart(hour: Int) {
        nightStart = Math.floorMod(hour, 24)
        prefs.edit().putInt(PlaybackService.PREF_NIGHT_START, nightStart).apply()
    }

    fun changeNightEnd(hour: Int) {
        nightEnd = Math.floorMod(hour, 24)
        prefs.edit().putInt(PlaybackService.PREF_NIGHT_END, nightEnd).apply()
    }

    fun changeNightMinutes(minutes: Int) {
        nightMinutes = minutes.coerceIn(MIN_NIGHT_MINUTES, MAX_NIGHT_MINUTES)
        prefs.edit().putInt(PlaybackService.PREF_NIGHT_MINUTES, nightMinutes).apply()
    }

    /** What follows the file that just finished — see [PlayNextMode]. */
    var playNextMode by mutableStateOf(PlayNextMode.from(prefs.getString(K_PLAY_NEXT, null)))
        private set

    /**
     * Whether a VIDEO that plays to its end is followed by anything. Off by default, overriding
     * [playNextMode]: the modes are tuned for working through audio, and a film or a lecture
     * recording rolling straight into another one is rarely what was wanted.
     */
    var videoAutoNext by mutableStateOf(prefs.getBoolean(K_VIDEO_AUTO_NEXT, false))
        private set

    fun changeVideoAutoNext(enabled: Boolean) {
        videoAutoNext = enabled
        prefs.edit().putBoolean(K_VIDEO_AUTO_NEXT, enabled).apply()
    }

    /**
     * Seconds left before the next file starts by itself, or null when nothing is pending.
     *
     * Playing on straight away gave no chance to say no: the end of a lecture rolled into another
     * one before you could reach the phone. Now there is a short countdown — on the player page and
     * the mini bar — with a Stop. Opening a file or pressing play/next yourself cancels it.
     */
    var nextCountdown by mutableStateOf<Int?>(null)
        private set
    private var nextJob: kotlinx.coroutines.Job? = null

    /** Stop the pending play-next; the finished file stays where it is. */
    fun cancelAutoNext() {
        nextJob?.cancel()
        nextJob = null
        nextCountdown = null
    }

    private fun startAutoNext(action: () -> Unit) {
        cancelAutoNext()
        nextJob = viewModelScope.launch {
            for (s in NEXT_COUNTDOWN_SECS downTo 1) {
                nextCountdown = s
                delay(1000)
            }
            nextCountdown = null
            nextJob = null
            action()
        }
    }

    /** True while the library is being walked for a RANDOM_OLD pick, so the UI can say so. */
    var pickingNext by mutableStateOf(false)
        private set

    /**
     * A one-off message for the UI to flash, or null.
     *
     * Exists because "next" can legitimately find nothing — the last file in a folder, a scope
     * with nothing unbookmarked left, a media folder that was never configured — and doing
     * nothing silently is indistinguishable from a tap that missed the button. The screen shows
     * it and calls [consumeNotice]; it is deliberately not persisted, being about one tap.
     */
    var notice by mutableStateOf<String?>(null)
        private set

    fun consumeNotice() {
        notice = null
    }

    /** Audio-only mode: disable the video track so nothing plays on screen (e.g. while driving). */
    var videoDisabled by mutableStateOf(prefs.getBoolean(K_VIDEO_DISABLED, false))
        private set
    /** Wall-clock ([SystemClock.elapsedRealtime]) deadline of the active sleep timer, or null. */
    var sleepDeadline by mutableStateOf<Long?>(null)
        private set

    /** The running timer is the night one, started by the service rather than picked here. */
    var sleepIsNight by mutableStateOf(false)
        private set

    /** How many files the "recently played" tab keeps — a setting on the player's settings tab. */
    var recentsMax by mutableStateOf(
        prefs.getInt(K_RECENTS_MAX, DEFAULT_RECENTS_MAX).coerceIn(MIN_RECENTS_MAX, MAX_RECENTS_MAX)
    )
        private set

    /** Most-recently-opened media files, newest first (capped at [recentsMax]), persisted across launches. */
    var recents by mutableStateOf(loadRecents())
        private set

    /** Folders those recent files came from, newest first (capped), persisted across launches. */
    var recentFolders by mutableStateOf(loadRecentFolders())
        private set

    /**
     * Files starred from the player, most recently starred first, persisted. A star marks a whole
     * file to come back to — distinct from a bookmark, which marks a moment inside one.
     */
    var starred by mutableStateOf(loadStarred())
        private set

    fun isStarred(file: File): Boolean = starred.any { it.absolutePath == file.absolutePath }

    /** Star or unstar [file]; a new star goes to the top of the list. */
    fun toggleStar(file: File) {
        starred = if (isStarred(file)) starred.filter { it.absolutePath != file.absolutePath }
        else listOf(file) + starred
        prefs.edit().putString(K_STARRED, starred.joinToString("\n") { it.absolutePath }).apply()
    }

    private fun loadStarred(): List<File> =
        prefs.getString(K_STARRED, "").orEmpty().split("\n").filter { it.isNotBlank() }.map(::File)

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (!playing) saveCurrentPosition()  // remember where a pause left off
        }
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) controller?.duration?.takeIf { it > 0 }?.let { duration = it }
            if (state == Player.STATE_ENDED) advanceToNextPaused()
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            currentFile = mediaItem?.mediaId?.takeIf { it.isNotEmpty() }?.let(::File)
        }
    }

    init {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token)
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) = readSleep(extras)
            })
            .buildAsync()
        controllerFuture = future
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            syncFromController(c)
        }, ContextCompat.getMainExecutor(app))

        // Periodically persist the playhead so a resume point survives even an abrupt kill.
        viewModelScope.launch {
            while (true) {
                delay(5000)
                saveCurrentPosition()
            }
        }
    }

    /** Adopt whatever the service already had (e.g. after the UI was recreated mid-playback). */
    private fun syncFromController(c: MediaController) {
        isPlaying = c.isPlaying
        readSleep(c.sessionExtras)
        c.duration.takeIf { it > 0 }?.let { duration = it }
        currentFile = c.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }?.let(::File)
        // Re-assert our knobs/options onto the (possibly freshly created) service.
        c.setPlaybackSpeed(speed)
        sendGain()
        sendAutoBookmark()
        pendingOpen?.let { open(it); pendingOpen = null }
        // Fresh launch (service had nothing loaded): restore the last-played file, paused at its saved
        // position, so the player is "open" on the last track ready to resume.
        if (currentFile == null && pendingOpen == null) {
            PlayerResume.lastFile(getApplication())?.let { last ->
                openPaused(last, savedPosition(last))
            }
        }
    }

    /**
     * Open a file from the Videos page: same as [open], but with the picture on. Audio-only mode is
     * a standing choice for the audio pages (listening while driving); picking a video off a page of
     * thumbnails is an explicit request to watch it.
     */
    fun openVideo(file: File) {
        if (videoDisabled) changeVideoDisabled(false)
        open(file)
    }

    /** Load [file] and start playback (resuming from its saved position, if any). */
    fun open(file: File) {
        cancelAutoNext()       // an explicit choice overrides a pending automatic one
        saveCurrentPosition()  // persist the outgoing file's position before switching
        currentFile = file
        duration = 0L
        pushRecent(file)
        prefs.edit().putString(K_LAST_FILE, file.absolutePath).apply()
        val c = controller
        if (c == null) { pendingOpen = file; return }
        prepare(c, file, savedPosition(file))
        c.play()
    }

    /**
     * Load [file] paused at [positionMs] (used to restore the last session, and to cue the next
     * file when "play next" is set to none).
     *
     * `playWhenReady` is cleared FIRST, and that line is the whole point of this function.
     * `prepare()` does not start anything by itself, but a controller carries `playWhenReady` from
     * whatever it was last told: after a file plays to its end the flag is still true, so preparing
     * the next item on it began playing that item immediately. "Play next: none" then auto-played
     * the next file — the exact behaviour the setting exists to prevent — while the restore-on-
     * launch path looked fine, because there `playWhenReady` happens to be false already.
     */
    fun openPaused(file: File, positionMs: Long) {
        currentFile = file
        duration = 0L
        val c = controller ?: return
        c.playWhenReady = false
        prepare(c, file, positionMs)
    }

    private fun prepare(c: MediaController, file: File, positionMs: Long) {
        // The position goes in with the file: a seek sent after prepare() could be lost.
        c.setMediaItem(PlayerResume.mediaItem(file), positionMs.coerceAtLeast(0L))
        c.prepare()
        c.setPlaybackSpeed(speed)
        applyVideoTrackSelection(c)   // honour audio-only mode for the new item
        sendGain()
    }

    /** Enable/disable the video track (audio-only mode); persists and applies live. */
    fun changeVideoDisabled(disabled: Boolean) {
        videoDisabled = disabled
        prefs.edit().putBoolean(K_VIDEO_DISABLED, disabled).apply()
        controller?.let { applyVideoTrackSelection(it) }
    }

    private fun applyVideoTrackSelection(c: MediaController) {
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, videoDisabled)
            .build()
    }

    private fun posKey(file: File) = PlayerResume.positionKey(file.absolutePath)
    private fun savedPosition(file: File): Long = prefs.getLong(posKey(file), 0L)

    /** Where [file] was left off, in ms (0 = never played, or finished) — the Videos page's progress bar. */
    fun resumePositionOf(file: File): Long = savedPosition(file)

    private fun saveCurrentPosition() {
        val c = controller ?: return
        val f = currentFile ?: return
        // Don't persist the end position when a track has finished — advanceToNextPaused() resets it
        // so the file restarts from the beginning next time.
        if (c.playbackState == Player.STATE_ENDED) return
        val pos = c.currentPosition
        if (pos > 0) prefs.edit().putLong(posKey(f), pos).putString(K_LAST_FILE, f.absolutePath).apply()
    }

    fun togglePlay() {
        cancelAutoNext()
        // Not connected yet: play as soon as it is.
        val c = controller ?: run { pendingOpen = currentFile; return }
        if (c.isPlaying) c.pause() else c.play()
    }

    fun seekTo(ms: Long) {
        val c = controller ?: return
        c.seekTo(ms.coerceIn(0L, if (duration > 0) duration else ms))
    }

    fun seekBy(deltaMs: Long) {
        val c = controller ?: return
        seekTo(c.currentPosition + deltaMs)
    }

    fun changeSpeed(value: Float) {
        speed = value
        prefs.edit().putFloat(K_SPEED, value).apply()
        controller?.setPlaybackSpeed(value)
    }

    fun setGain(db: Float) {
        gainDb = db
        prefs.edit().putFloat(K_GAIN_DB, db).apply()
        sendGain()
    }

    /** Seconds the skip buttons move by. Clamped to the range the options slider offers. */
    fun changeSkip(seconds: Int) {
        skipPrimary = seconds.coerceIn(MIN_SKIP_SECS, MAX_SKIP_SECS)
        prefs.edit().putInt(K_SKIP_SECS, skipPrimary).apply()
    }

    /** The service's word on the sleep timer — the only source for one it started by itself. */
    private fun readSleep(extras: Bundle) {
        sleepDeadline = extras.getLong(PlaybackService.EXTRA_SLEEP_DEADLINE, 0L).takeIf { it > 0L }
        sleepIsNight = sleepDeadline != null && extras.getBoolean(PlaybackService.EXTRA_SLEEP_NIGHT)
    }

    /** Pause after [minutes] (0 = cancel). Kept running by the service even with the UI gone. */
    fun setSleepTimer(minutes: Int) {
        sleepDeadline = if (minutes > 0) SystemClock.elapsedRealtime() + minutes * 60_000L else null
        sleepIsNight = false
        sendCommand(PlaybackService.CMD_SET_SLEEP, Bundle().apply {
            putLong(PlaybackService.KEY_SLEEP_MS, minutes * 60_000L)
        })
    }

    fun changeBookmarkRewind(seconds: Int) {
        bookmarkRewind = seconds.coerceIn(0, 30)
        prefs.edit().putInt(K_BOOKMARK_REWIND, bookmarkRewind).apply()
    }

    fun changeBookmarkDouble(seconds: Int) {
        bookmarkDoubleSecs = seconds.coerceIn(1, 10)
        prefs.edit().putInt(K_BOOKMARK_DOUBLE, bookmarkDoubleSecs).apply()
    }

    fun changePlayNextMode(mode: PlayNextMode) {
        playNextMode = mode
        prefs.edit().putString(K_PLAY_NEXT, mode.name).apply()
        if (mode == PlayNextMode.AI_QUEUE) refreshAiNarrations()
    }

    // ---- PLAYLIST: named playlists of your own ("Night", "Lectures", …) ------------------------

    /** Every playlist, in the order they were made. */
    var playlists by mutableStateOf(Playlists.decode(prefs.getString(K_PLAYLISTS, "")))
        private set

    /** The playlist [PlayNextMode.PLAYLIST] walks; null until one is chosen. */
    var activePlaylist by mutableStateOf(prefs.getString(K_ACTIVE_PLAYLIST, null))
        private set

    fun playlist(name: String?): Playlist? = playlists.firstOrNull { it.name == name }

    private fun savePlaylists(lists: List<Playlist>) {
        playlists = lists
        if (playlist(activePlaylist) == null) activePlaylist = null
        prefs.edit()
            .putString(K_PLAYLISTS, Playlists.encode(lists))
            .putString(K_ACTIVE_PLAYLIST, activePlaylist)
            .apply()
    }

    /** Makes a playlist (with [first] on it, when given); the cleaned name, or null if taken/blank. */
    fun createPlaylist(rawName: String, first: File? = null): String? {
        val name = Playlists.cleanName(rawName)
        if (name.isEmpty() || playlists.any { it.name.equals(name, ignoreCase = true) }) return null
        savePlaylists(playlists + Playlist(name, listOfNotNull(first?.absolutePath)))
        return name
    }

    /** False when the new name is blank or another playlist already has it. */
    fun renamePlaylist(old: String, rawName: String): Boolean {
        val name = Playlists.cleanName(rawName)
        if (name.isEmpty()) return false
        if (playlists.any { it.name != old && it.name.equals(name, ignoreCase = true) }) return false
        val wasActive = activePlaylist == old
        if (wasActive) activePlaylist = name
        savePlaylists(playlists.map { if (it.name == old) it.copy(name = name) else it })
        return true
    }

    /** Removes the list only — the files on it are not touched. */
    fun deletePlaylist(name: String) = savePlaylists(playlists.filter { it.name != name })

    fun inPlaylist(name: String, file: File): Boolean =
        playlist(name)?.paths?.contains(file.absolutePath) == true

    /** Adds [file] to the end of the playlist, or takes it off when it's already there. */
    fun togglePlaylistFile(name: String, file: File) {
        val path = file.absolutePath
        savePlaylists(playlists.map { p ->
            if (p.name != name) p
            else p.copy(paths = if (path in p.paths) p.paths - path else p.paths + path)
        })
    }

    fun movePlaylistFile(name: String, file: File, delta: Int) =
        savePlaylists(playlists.map { p ->
            if (p.name == name) p.copy(paths = Playlists.move(p.paths, file.absolutePath, delta)) else p
        })

    /** Play next from this playlist: it becomes the active one and Play next is set to it. */
    fun usePlaylist(name: String) {
        if (playlist(name) == null) return
        activePlaylist = name
        prefs.edit().putString(K_ACTIVE_PLAYLIST, name).apply()
        changePlayNextMode(PlayNextMode.PLAYLIST)
    }

    /** The active playlist's entry after what is playing; null at its end or with none chosen. */
    private fun peekPlaylist(): File? {
        val paths = playlist(activePlaylist)?.paths ?: return null
        return Playlists.next(paths, currentFile?.absolutePath) { File(it).isFile }?.let(::File)
    }

    // ---- AI_QUEUE: the recent AI narrations, ticked to play next -------------------------------

    /** The narrations offered (newest first); loaded when the mode is chosen or refreshed. */
    var aiNarrations by mutableStateOf<List<AiNarration>>(emptyList())
        private set
    var aiNarrationsLoading by mutableStateOf(false)
        private set

    /**
     * The ticked narrations, as paths, in the order they will play — the list's order (newest
     * first), so what is ticked plays top to bottom as it reads. Kept across restarts.
     */
    var aiQueue by mutableStateOf(
        prefs.getString(K_AI_QUEUE, "").orEmpty().split("\n").filter { it.isNotBlank() }
    )
        private set

    fun refreshAiNarrations() {
        if (aiNarrationsLoading) return
        aiNarrationsLoading = true
        viewModelScope.launch {
            val dir = File(SettingsStore(getApplication()).state.value.aiDir())
            val list = withContext(Dispatchers.IO) { runCatching { AiNarrations.list(dir) }.getOrDefault(emptyList()) }
            aiNarrations = list
            aiNarrationsLoading = false
        }
    }

    /**
     * Every unbookmarked narration — not just the newest [AiNarrations.LIMIT] the list shows — as
     * the playlist [name], newest first. An existing playlist of that name is refilled, so the
     * button can be pressed again later to bring it up to date. Reports the count in [notice].
     */
    fun playlistFromNarrations(name: String) {
        viewModelScope.launch {
            val dir = File(SettingsStore(getApplication()).state.value.aiDir())
            val paths = withContext(Dispatchers.IO) {
                runCatching { AiNarrations.list(dir, limit = Int.MAX_VALUE) }.getOrDefault(emptyList())
            }.map { it.file.absolutePath }
            val app = getApplication<Application>()
            if (paths.isEmpty()) {
                notice = app.getString(R.string.player_ai_queue_empty)
                return@launch
            }
            val clean = Playlists.cleanName(name)
            val existing = playlists.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            savePlaylists(
                if (existing != null) playlists.map { if (it === existing) it.copy(paths = paths) else it }
                else playlists + Playlist(clean, paths)
            )
            notice = app.getString(R.string.player_ai_playlist_made, existing?.name ?: clean, paths.size)
        }
    }

    fun toggleQueued(file: File) {
        val path = file.absolutePath
        val ticked = if (path in aiQueue) aiQueue - path else aiQueue + path
        // Re-ordered to the list's order; anything ticked that the list no longer shows keeps its
        // place at the end rather than being silently dropped.
        val listed = aiNarrations.map { it.file.absolutePath }
        saveQueue(listed.filter { it in ticked } + ticked.filter { it !in listed })
    }

    private fun saveQueue(queue: List<String>) {
        aiQueue = queue
        prefs.edit().putString(K_AI_QUEUE, queue.joinToString("\n")).apply()
    }

    /** The first ticked narration that still exists and isn't what's playing; null if none. */
    private fun peekQueued(): File? {
        val current = currentFile?.absolutePath
        return aiQueue.map(::File).firstOrNull { it.isFile && it.absolutePath != current }
    }

    /**
     * Take [file] off the queue as it starts — not when it is merely picked, so a countdown that
     * is cancelled leaves it ticked. Entries for files that have gone missing are dropped too.
     */
    private fun dequeue(file: File) {
        saveQueue(aiQueue.filter { it != file.absolutePath && File(it).isFile })
    }

    /** Resize the recents list; a smaller cap drops the oldest entries straight away. */
    fun changeRecentsMax(count: Int) {
        recentsMax = count.coerceIn(MIN_RECENTS_MAX, MAX_RECENTS_MAX)
        recents = recents.take(recentsMax)
        prefs.edit()
            .putInt(K_RECENTS_MAX, recentsMax)
            .putString(K_RECENTS, recents.joinToString("\n") { it.absolutePath })
            .apply()
    }

    fun changeAutoBookmark(enabled: Boolean) {
        autoBookmarkOnPause = enabled
        prefs.edit().putBoolean(K_AUTO_BOOKMARK, enabled).apply()
        sendAutoBookmark()
    }

    /**
     * Delete the file being played, and everything the app keeps *about* it.
     *
     * <p>Playback is stopped first: the media session holds the file open, and deleting underneath
     * a running player leaves it either erroring or playing a file that no longer exists. Then the
     * bookmark sidecar, the saved position and the recents entry go too — leaving those behind
     * means the next file to take that exact path silently inherits another file's bookmarks.
     *
     * <p>The `.ai.txt` transcripts beside it go too — they describe this recording and nothing
     * else. Advances to the next sibling when there is one, so working through a folder doesn't
     * stop dead on every delete. Returns false if the file could not be removed, in which case
     * nothing else was touched either.
     */
    fun deleteCurrent(): Boolean {
        val file = currentFile ?: return false
        val next = nextSibling()

        controller?.stop()
        if (!runCatching { file.delete() }.getOrDefault(false)) return false

        runCatching { Bookmarks.sidecar(file).delete() }
        // The transcripts go with the recording. A `.ar.ai.txt` left behind is not just clutter:
        // the next file to take this exact name inherits it and shows another recording's words.
        Transcripts.list(file).forEach { runCatching { Transcripts.delete(it.file) } }
        prefs.edit()
            .remove(posKey(file))
            .apply()
        recents = recents.filter { it.absolutePath != file.absolutePath }
        if (isStarred(file)) toggleStar(file)   // a deleted file keeps no star
        prefs.edit().putString(K_RECENTS, recents.joinToString("\n") { it.absolutePath }).apply()

        if (next != null) {
            open(next)
        } else {
            currentFile = null
            duration = 0L
            prefs.edit().remove(K_LAST_FILE).apply()
        }
        return true
    }

    /** Files in the same folder, sorted alphabetically (case-insensitive), used for "play next". */
    fun siblings(): List<File> = currentFile?.let(NextTrack::siblings) ?: emptyList()

    private fun nextSibling(): File? = currentFile?.let(NextTrack::nextSibling)

    /**
     * The ⏭ button. Follows [playNextMode] so "next" means one thing everywhere — except under
     * [PlayNextMode.NONE], where asking for the next file is still an explicit request and gets the
     * next one in the folder. NONE governs what happens *by itself*, not what happens when asked.
     */
    fun playNext() {
        cancelAutoNext()
        when (playNextMode) {
            PlayNextMode.RANDOM_OLD -> pickRandom(libraryRoots(), NextTrack.Pick.OLDEST) { open(it) }
            PlayNextMode.RANDOM_OLD_PARENT -> pickRandom(parentRoots(), NextTrack.Pick.OLDEST) { open(it) }
            PlayNextMode.RANDOM_NEW_PARENT -> pickRandom(parentRoots(), NextTrack.Pick.NEWEST) { open(it) }
            PlayNextMode.AI_QUEUE -> peekQueued()?.let { dequeue(it); open(it) }
                ?: run { notice = getApplication<Application>().getString(R.string.player_notice_queue_empty) }
            PlayNextMode.PLAYLIST -> peekPlaylist()?.let { open(it) }
                ?: run {
                    notice = getApplication<Application>().getString(
                        if (playlist(activePlaylist) == null) R.string.player_notice_no_playlist
                        else R.string.player_notice_playlist_end
                    )
                }
            // The ordered modes run out at the end of a folder, which is just as silent as an empty
            // random pick and needs saying just as much.
            else -> nextSibling()?.let { open(it) }
                ?: run {
                    notice = getApplication<Application>().getString(
                        if (currentFile == null) R.string.player_notice_nothing_playing
                        else R.string.player_notice_last_in_folder
                    )
                }
        }
    }

    /**
     * Called when a file plays to the end.
     *
     * Under [PlayNextMode.NONE] the player **stays on the file that just finished**, rewound to its
     * start and paused. It used to cue the next sibling instead, which is a different promise from
     * the one the setting makes: "none" should mean the player is where you left it, not one file
     * further on. The other modes actually start something.
     */
    private fun advanceToNextPaused() {
        val finished = currentFile
        // The finished file should restart from the beginning next time, not resume at its end.
        if (finished != null) prefs.edit().remove(posKey(finished)).apply()
        // A finished video stays put unless asked otherwise — see [videoAutoNext].
        val mode = if (finished != null && isVideoFile(finished.name) && !videoAutoNext) PlayNextMode.NONE
        else playNextMode
        when (mode) {
            PlayNextMode.NONE -> finished?.let { openPaused(it, 0L) }
            // Each starts only after the countdown, so it can still be stopped.
            PlayNextMode.SAME_FOLDER -> nextSibling()?.let { next -> startAutoNext { open(next) } }
            PlayNextMode.RANDOM_OLD -> startAutoNext { pickRandom(libraryRoots(), NextTrack.Pick.OLDEST) { open(it) } }
            PlayNextMode.RANDOM_OLD_PARENT -> startAutoNext { pickRandom(parentRoots(), NextTrack.Pick.OLDEST) { open(it) } }
            PlayNextMode.RANDOM_NEW_PARENT -> startAutoNext { pickRandom(parentRoots(), NextTrack.Pick.NEWEST) { open(it) } }
            // Nothing ticked: stay on the finished file, as NONE does — nothing was asked for.
            PlayNextMode.AI_QUEUE -> peekQueued()?.let { next -> startAutoNext { dequeue(next); open(next) } }
                ?: finished?.let { openPaused(it, 0L) }
            // The end of the list: stay on the last file, as NONE does.
            PlayNextMode.PLAYLIST -> peekPlaylist()?.let { next -> startAutoNext { open(next) } }
                ?: finished?.let { openPaused(it, 0L) }
        }
    }

    /** Load [next] paused at its start and remember it as the file the player is sitting on. */
    private fun cuePaused(next: File) {
        pushRecent(next)
        prefs.edit().putString(K_LAST_FILE, next.absolutePath).apply()
        openPaused(next, 0L)
    }

    /**
     * Walk the library off the main thread and hand the pick back on it.
     *
     * The current file and the recents are excluded so "random" can't serve up what was just
     * heard — with a small library, uniform random would do that often enough to feel broken.
     */
    private fun pickRandom(roots: List<File>, end: NextTrack.Pick, then: (File) -> Unit) {
        if (pickingNext) return
        if (roots.isEmpty()) {
            // No scope at all: no media folder configured, or nothing playing to be "here".
            notice = getApplication<Application>().getString(noPickMessageRes(playNextMode, scopeConfigured = false))
            return
        }
        pickingNext = true
        viewModelScope.launch {
            val skip = (recents.map { it.absolutePath } + listOfNotNull(currentFile?.absolutePath)).toSet()
            val pick = withContext(Dispatchers.IO) {
                when (end) {
                    NextTrack.Pick.OLDEST -> NextTrack.randomOldUnbookmarked(roots, skip)
                    NextTrack.Pick.NEWEST -> NextTrack.randomNewUnbookmarked(roots, skip)
                }
            }
            pickingNext = false
            if (pick == null) {
                notice = getApplication<Application>().getString(noPickMessageRes(playNextMode, scopeConfigured = true))
            } else then(pick)
        }
    }

    /** The configured media library — the search scope for [PlayNextMode.RANDOM_OLD]. */
    private fun libraryRoots(): List<File> =
        SettingsStore(getApplication()).state.value.audioLibraryRoots.map(::File)

    /**
     * The scope for the parent-scoped modes — the folder around what is playing.
     *
     * Empty when nothing is playing, which is the honest answer: without a current file the mode
     * has no anchor, and falling back to the whole library would quietly do the other mode's job.
     */
    private fun parentRoots(): List<File> =
        listOfNotNull(currentFile?.let(NextTrack::parentScope))

    private fun loadRecents(): List<File> =
        prefs.getString(K_RECENTS, "").orEmpty()
            .split("\n").filter { it.isNotBlank() }.map(::File)

    private fun pushRecent(file: File) {
        val updated = (listOf(file) + recents.filter { it.absolutePath != file.absolutePath }).take(recentsMax)
        recents = updated
        prefs.edit().putString(K_RECENTS, updated.joinToString("\n") { it.absolutePath }).apply()
        pushRecentFolder(file.parentFile)
    }

    private fun loadRecentFolders(): List<File> =
        prefs.getString(K_RECENT_FOLDERS, "").orEmpty()
            .split("\n").filter { it.isNotBlank() }.map(::File)

    private fun pushRecentFolder(folder: File?) {
        if (folder == null) return
        val updated = (listOf(folder) + recentFolders.filter { it.absolutePath != folder.absolutePath }).take(20)
        recentFolders = updated
        prefs.edit().putString(K_RECENT_FOLDERS, updated.joinToString("\n") { it.absolutePath }).apply()
    }

    private fun sendGain() =
        sendCommand(PlaybackService.CMD_SET_GAIN, Bundle().apply {
            putFloat(PlaybackService.KEY_GAIN_DB, gainDb)
        })

    private fun sendAutoBookmark() =
        sendCommand(PlaybackService.CMD_SET_AUTO_BOOKMARK, Bundle().apply {
            putBoolean(PlaybackService.KEY_ENABLED, autoBookmarkOnPause)
        })

    private fun sendCommand(action: String, args: Bundle) {
        controller?.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)
    }

    override fun onCleared() {
        saveCurrentPosition()
        bluetoothWatch.close()
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
    }

    companion object {
        const val K_AUTO_BOOKMARK = "auto_bookmark_on_pause"
        const val MIN_NIGHT_MINUTES = 5
        const val MAX_NIGHT_MINUTES = 90
        const val K_SKIP_SECS = "skip_primary_secs"
        const val K_SPEED = "playback_speed"
        const val K_GAIN_DB = "gain_db"

        /** The range the options slider offers; [changeSkip] clamps a stored value into it. */
        const val MIN_SKIP_SECS = 5
        const val MAX_SKIP_SECS = 60
        const val K_PLAY_NEXT = "play_next_mode"
        const val K_AI_QUEUE = "ai_queue"
        const val K_PLAYLISTS = "playlists"
        const val K_ACTIVE_PLAYLIST = "active_playlist"
        const val K_VIDEO_DISABLED = "video_disabled"
        const val K_VIDEO_AUTO_NEXT = "video_auto_next"
        const val NEXT_COUNTDOWN_SECS = 5
        // PlaybackService reads this one too (auto-bookmark on pause rewinds by it).
        const val K_BOOKMARK_REWIND = PlaybackService.PREF_BOOKMARK_REWIND
        const val K_BOOKMARK_DOUBLE = "bookmark_double_secs"
        const val K_RECENTS = "recent_media"
        const val K_RECENTS_MAX = "recent_media_max"
        const val DEFAULT_RECENTS_MAX = 50
        const val MIN_RECENTS_MAX = 10
        const val MAX_RECENTS_MAX = 200
        const val K_RECENT_FOLDERS = "recent_media_folders"
        const val K_STARRED = "starred_media"
        const val K_LAST_FILE = "last_media"
        const val K_THEME = "player_theme"
    }
}
