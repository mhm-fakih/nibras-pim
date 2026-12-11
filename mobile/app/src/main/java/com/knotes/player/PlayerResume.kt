package com.knotes.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import com.knotes.MainActivity
import com.knotes.R
import com.knotes.SettingsStore
import com.knotes.ui.PLAYER_DEST
import com.knotes.util.RtlNotification.rtlIfArabic
import java.io.File

/**
 * Brings the player back after the phone restarts: a silent notification naming the last-played
 * file, with Play. Nothing is loaded until it is tapped, and no service runs — Android 15 refuses
 * a media service started from a boot broadcast, while one started by a tap is allowed.
 *
 * It uses the id of the player's own media notification, so the real controls replace it as soon
 * as there are any, and the two never show side by side.
 */
@OptIn(UnstableApi::class)
object PlayerResume {
    const val ACTION_RESUME = "com.knotes.player.RESUME_LAST"
    const val PREF_SHOW_AFTER_RESTART = "player_show_after_restart"
    const val DEFAULT_SHOW_AFTER_RESTART = true
    const val NOTIFICATION_ID = DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID
    private const val CHANNEL = "player_resume"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PlaybackService.PLAYER_PREFS, Context.MODE_PRIVATE)

    fun positionKey(path: String) = "pos:$path"

    /** The last-played file, if it is still there. */
    fun lastFile(context: Context): File? =
        prefs(context).getString(PlayerController.K_LAST_FILE, null)?.let(::File)?.takeIf { it.isFile }

    fun mediaItem(file: File): MediaItem =
        MediaItem.Builder().setUri(Uri.fromFile(file)).setMediaId(file.absolutePath).build()

    /** Called at boot; does nothing when switched off, or with nothing to resume. */
    fun showAfterRestart(context: Context) {
        if (!prefs(context).getBoolean(PREF_SHOW_AFTER_RESTART, DEFAULT_SHOW_AFTER_RESTART)) return
        if (!SettingsStore(context).value.mediaEnabled) return
        val file = lastFile(context) ?: return
        // Throws without the notification permission, which is then simply no notification.
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification(context, file)) }
    }

    /** [file] null: the file has gone since; only shown for the instant before the service stops. */
    fun notification(context: Context, file: File?): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL, context.getString(R.string.player_resume_channel), NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(
            context, PLAYER_DEST.hashCode(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_DEST, PLAYER_DEST),
            flags,
        )
        val resume = Intent(context, PlaybackService::class.java).setAction(ACTION_RESUME)
        val play = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(context, 0, resume, flags)
        } else {
            PendingIntent.getService(context, 0, resume, flags)
        }
        val title = file?.nameWithoutExtension ?: context.getString(R.string.player_resume_channel)
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_vol_music)
            .setContentTitle(com.knotes.util.Bidi.notif(context, title))
            .setContentText(com.knotes.util.Bidi.notif(context, context.getString(R.string.player_resume_text)))
            .setContentIntent(open)
            .addAction(R.drawable.ic_vol_music, context.getString(R.string.player_play), play)
            .setSilent(true)
            .setShowWhen(false)
            .rtlIfArabic(context).build()
    }
}
