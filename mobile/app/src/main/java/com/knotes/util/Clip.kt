package com.knotes.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import com.knotes.R

/**
 * Put text on the clipboard, and say so only where the system does not.
 *
 * Android 13 shows its own copy confirmation for every clipboard write. A Toast of our own on top of
 * it is two notices for one action — so the Toast is for older versions only, where nothing else
 * tells you the copy happened.
 *
 * [label] is what the system's clipboard UI calls the entry, not something the user types.
 */
object Clip {

    /** The image itself (a content URI the pasting app may read), for pasting into a chat or a doc. */
    fun copyImage(context: Context, file: java.io.File) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            manager.setPrimaryClip(ClipData.newUri(context.contentResolver, file.name, uri))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(context, context.getString(R.string.notes_copied), Toast.LENGTH_SHORT).show()
            }
        }.onFailure { Toast.makeText(context, context.getString(R.string.viewer_copy_failed), Toast.LENGTH_SHORT).show() }
    }

    fun copy(context: Context, label: String, text: String) {
        if (text.isBlank()) return
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        runCatching {
            manager.setPrimaryClip(ClipData.newPlainText(label, text))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(context, context.getString(R.string.notes_copied), Toast.LENGTH_SHORT).show()
            }
        }
    }
}
