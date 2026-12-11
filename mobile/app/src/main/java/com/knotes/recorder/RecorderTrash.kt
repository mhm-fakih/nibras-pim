package com.knotes.recorder

import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * Clearing a session: its recordings go to Android's trash (kept 30 days, restorable from the
 * Files/Gallery app's trash), and its note goes too unless something was written in it.
 *
 * The recordings are first moved OUT of the notes folder, into `Recordings/Nibras cleared/<note>/`:
 * Android's trash leaves a trashed file where it was under a `.trashed-…` name, and inside the notes
 * folder Syncthing would carry those to every other machine.
 */
object RecorderTrash {

    private const val TAG = "RecorderTrash"

    /** Where cleared recordings wait in the trash. */
    fun clearedRoot(): File = File(Environment.getExternalStorageDirectory(), "Recordings/Nibras cleared")

    /**
     * Moves the session's audio out and asks Android for a trash request. Returns the request to
     * launch (the system's own confirmation) — or null when there was nothing to trash or this
     * Android has no trash (before 11), in which case the files simply stay in the cleared folder.
     */
    suspend fun prepare(context: Context, s: RecSession): IntentSender? = withContext(Dispatchers.IO) {
        val src = s.companionDir
        val files = src.listFiles()?.filter { it.isFile } ?: emptyList()
        val dest = File(clearedRoot(), src.name.removeSuffix(com.knotes.COMPANION_SUFFIX)).apply { mkdirs() }
        val moved = files.mapNotNull { f ->
            val to = File(dest, f.name)
            when {
                f.renameTo(to) -> to
                runCatching { f.copyTo(to, overwrite = true); f.delete() }.getOrDefault(false) -> to
                else -> null
            }
        }
        // The old index entries point at files that are gone; a scan of each old path drops them.
        files.forEach { runCatching { MediaScannerConnection.scanFile(context, arrayOf(it.absolutePath), null, null) } }
        finishNote(s, context.getString(com.knotes.R.string.recorder_note_cleared))
        if (moved.isEmpty() || Build.VERSION.SDK_INT < 30) return@withContext null
        val uris = moved.mapNotNull { scan(context, it) }
        if (uris.isEmpty()) return@withContext null
        runCatching { MediaStore.createTrashRequest(context.contentResolver, uris, true).intentSender }
            .onFailure { Log.w(TAG, "trash request refused", it) }.getOrNull()
    }

    /** The note goes when it still holds only what the recorder wrote; otherwise it says what happened. */
    private fun finishNote(s: RecSession, clearedLine: String) {
        val note = File(s.notePath)
        val text = runCatching { note.readText() }.getOrNull() ?: return
        val companionEmpty = s.companionDir.listFiles().isNullOrEmpty()
        if (text == s.lastWritten && companionEmpty) {
            note.delete()
            s.companionDir.delete()
        } else {
            if (companionEmpty) s.companionDir.delete()
            runCatching { note.appendText("\n$clearedLine\n") }
        }
    }

    private suspend fun scan(context: Context, f: File): Uri? = suspendCancellableCoroutine { cont ->
        MediaScannerConnection.scanFile(context, arrayOf(f.absolutePath), null) { _, uri ->
            if (cont.isActive) cont.resume(uri)
        }
    }
}
