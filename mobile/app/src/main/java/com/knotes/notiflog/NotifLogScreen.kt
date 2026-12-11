package com.knotes.notiflog

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.knotes.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The periods the page can look back over, in days (1 = since midnight). */
private val PERIODS = listOf(1, 7, 30)

/** How long the log may be kept, in days. */
private val KEEP_DAYS = listOf(7, 30, 90)

/**
 * Which notifications arrive, from which apps and channels, and what happens to them — to decide
 * what to silence. The log itself is written by [NotificationLogService] once access is granted.
 */
@Composable
fun NotifLogScreen() {
    val context = LocalContext.current
    val store = remember { NotifLogStore(context) }
    val scope = rememberCoroutineScope()
    var access by remember { mutableStateOf(store.hasAccess()) }
    var enabled by remember { mutableStateOf(store.enabled) }
    var keep by remember { mutableIntStateOf(store.retentionDays) }
    var period by rememberSaveable { mutableIntStateOf(7) }
    var apps by remember { mutableStateOf<List<AppStats>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf("") }

    // Access is granted on a system page; coming back to this one should see it.
    val owner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { access = store.hasAccess(); reload++ }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(period, reload) {
        val since = sinceFor(period)
        val (a, s) = withContext(Dispatchers.IO) {
            store.prune()
            val a = NotifStats.aggregate(store.read(since))
            a to NotifStats.suggestions(a)
        }
        apps = a; suggestions = s
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.notiflog_clear)) },
            text = { Text(stringResource(R.string.notiflog_clear_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { withContext(Dispatchers.IO) { store.clear() }; reload++ }
                }) { Text(stringResource(R.string.notiflog_clear)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.player_cancel)) } },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.notiflog_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                IconButton(onClick = { reload++ }) { Icon(Icons.Filled.Refresh, stringResource(R.string.notiflog_refresh)) }
                IconButton(onClick = { confirmClear = true }) { Icon(Icons.Filled.DeleteSweep, stringResource(R.string.notiflog_clear)) }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.notiflog_enabled), modifier = Modifier.weight(1f))
                        Switch(checked = enabled, onCheckedChange = { enabled = it; store.enabled = it })
                    }
                    Text(
                        stringResource(if (access) R.string.notiflog_access_on else R.string.notiflog_access_off),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (access) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                    // Once granted the button goes; access is withdrawn from Android's own settings.
                    if (!access) Button(onClick = { openAccessSettings(context, store) }) {
                        Text(stringResource(R.string.notiflog_access_grant))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.notiflog_keep), style = MaterialTheme.typography.bodyMedium)
                        KEEP_DAYS.forEach { d ->
                            FilterChip(
                                selected = keep == d,
                                onClick = { keep = d; store.retentionDays = d; reload++ },
                                label = { Text(pluralStringResource(R.plurals.notiflog_days, d, d)) },
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.notiflog_privacy, pluralStringResource(R.plurals.notiflog_days, keep, keep)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PERIODS.forEach { d ->
                    FilterChip(
                        selected = period == d,
                        onClick = { period = d },
                        label = { Text(if (d == 1) stringResource(R.string.notiflog_today) else pluralStringResource(R.plurals.notiflog_days, d, d)) },
                    )
                }
            }
        }
        if (suggestions.isNotEmpty()) {
            item { Text(stringResource(R.string.notiflog_suggestions), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
            items(suggestions.take(8)) { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(suggestionText(s), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { openNotifSettings(context, s.pkg, s.channelId) }) {
                        Icon(Icons.Filled.Tune, stringResource(R.string.notiflog_open_settings), modifier = Modifier.size(20.dp))
                    }
                }
            }
            item { HorizontalDivider() }
        }
        val total = apps.sumOf { it.posted }
        item {
            Text(
                stringResource(R.string.notiflog_total, total, apps.size),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            )
        }
        if (apps.isEmpty()) {
            item { Text(stringResource(R.string.notiflog_empty), style = MaterialTheme.typography.bodySmall) }
        }
        items(apps, key = { it.pkg }) { a ->
            val open = expanded == a.pkg
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { expanded = if (open) "" else a.pkg },
                ) {
                    Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            a.appLabel + if (a.own) " ★" else "",
                            fontWeight = FontWeight.SemiBold, maxLines = 1,
                        )
                        Text(statsLine(a.posted, a.updates, a.dismissRate, a.ongoing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { openNotifSettings(context, a.pkg, null) }) {
                        Icon(Icons.Filled.Tune, stringResource(R.string.notiflog_open_settings), modifier = Modifier.size(20.dp))
                    }
                }
                if (open) a.channels.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 24.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(c.channelName.ifBlank { stringResource(R.string.notiflog_no_channel) }, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                            Text(statsLine(c.posted, c.updates, c.dismissRate, c.ongoing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (c.channelId.isNotBlank()) IconButton(onClick = { openNotifSettings(context, a.pkg, c.channelId) }) {
                            Icon(Icons.Filled.Tune, stringResource(R.string.notiflog_open_settings), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.padding(24.dp)) }
    }
}

@Composable
private fun statsLine(posted: Int, updates: Int, dismissRate: Double?, ongoing: Boolean): String {
    val parts = mutableListOf(stringResource(R.string.notiflog_count, posted))
    if (updates > 0) parts += stringResource(R.string.notiflog_updates, updates)
    if (dismissRate != null) parts += stringResource(R.string.notiflog_dismissed, (dismissRate * 100).toInt())
    if (ongoing) parts += stringResource(R.string.notiflog_ongoing)
    return parts.joinToString(" · ")
}

@Composable
private fun suggestionText(s: Suggestion): String {
    val where = if (s.channelName != null) "${s.appLabel} › ${s.channelName}" else s.appLabel
    return when (s.kind) {
        SuggestionKind.SILENCE_CHANNEL -> stringResource(R.string.notiflog_sugg_silence, where, s.count, s.percent)
        SuggestionKind.MINIMIZE_ONGOING -> stringResource(R.string.notiflog_sugg_ongoing, where)
        SuggestionKind.BURSTY -> stringResource(R.string.notiflog_sugg_burst, where, s.count)
        SuggestionKind.TOP_APP -> stringResource(R.string.notiflog_sugg_top, where, s.percent)
    }
}

private fun sinceFor(days: Int): Long {
    val c = java.util.Calendar.getInstance()
    c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0)
    c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
    c.add(java.util.Calendar.DAY_OF_YEAR, -(days - 1))
    return c.timeInMillis
}

private fun openAccessSettings(context: Context, store: NotifLogStore) {
    val detail = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, store.component().flattenToString()) else null
    val all = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    for (i in listOfNotNull(detail, all)) {
        if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}

/** The system's notification settings for [pkg]'s [channelId], or for the whole app. */
private fun openNotifSettings(context: Context, pkg: String, channelId: String?) {
    val tries = buildList {
        if (channelId != null && Build.VERSION.SDK_INT >= 26) add(
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg).putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        )
        if (Build.VERSION.SDK_INT >= 26) add(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg")))
    }
    for (i in tries) {
        if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}
