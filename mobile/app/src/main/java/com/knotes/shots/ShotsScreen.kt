package com.knotes.shots

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.knotes.R
import com.knotes.SettingsStore
import com.knotes.ui.InAppViewer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp")

/**
 * Screenshot sessions: open one (WhatsApp, the web, some reading), take screenshots with the
 * floating button, the Quick Settings tile, the accessibility button or the notification, close it;
 * they are all in one note, the pictures in its companion folder.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShotsScreen() {
    val context = LocalContext.current
    remember { Shots.init(context); 0 }
    val st by Shots.state.collectAsState()
    var enabled by remember { mutableStateOf(ShotService.isEnabled(context)) }
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { enabled = ShotService.isEnabled(context); tick++ }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    var label by remember { mutableStateOf("") }
    val s = st.settings
    fun update(f: (ShotSettings) -> ShotSettings) = ShotSettings.save(context, f(s))

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.shots_title), style = MaterialTheme.typography.headlineMedium)

        if (Build.VERSION.SDK_INT < 30) {
            Text(stringResource(R.string.shots_needs_android11), color = MaterialTheme.colorScheme.error)
            return@Column
        }
        if (!enabled) {
            Text(stringResource(R.string.shots_access_off), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text(stringResource(R.string.shots_access_grant)) }
            Text(stringResource(R.string.shots_access_help), style = MaterialTheme.typography.bodySmall)
        }

        val session = st.session?.takeIf { !it.single }
        if (session == null) {
            OutlinedTextField(
                value = label, onValueChange = { label = it.take(60) }, singleLine = true,
                label = { Text(stringResource(R.string.shots_session_name)) }, modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.shots_label_whatsapp, R.string.shots_label_web, R.string.shots_label_reading).forEach { r ->
                    val t = stringResource(r)
                    FilterChip(selected = label == t, onClick = { label = t }, label = { Text(t) })
                }
            }
            Button(
                onClick = { Shots.start(context, label); label = "" },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(stringResource(R.string.shots_start_session), fontSize = 16.sp) }
            Text(stringResource(R.string.shots_no_session_help), style = MaterialTheme.typography.bodySmall)
        } else {
            val since = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(session.startedAt))
            Text(
                stringResource(R.string.shots_session_line, session.label.ifBlank { stringResource(R.string.shots_note_title) }, since),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(pluralStringResource(R.plurals.shots_n, session.count, session.count), style = MaterialTheme.typography.bodyMedium)
            if (st.buttonHidden) {
                Text(stringResource(R.string.shots_button_hidden), style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = { Shots.end(context) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(stringResource(R.string.shots_end_session), fontSize = 16.sp) }

            val files = remember(session.count, tick, InAppViewer.changed) {
                (session.companionDir.listFiles() ?: emptyArray())
                    .filter { it.isFile && it.extension.lowercase() in IMAGE_EXTS }
                    .sortedByDescending { it.lastModified() }
            }
            files.forEach { f -> ShotRow(f) }
        }

        st.last?.takeIf { session == null && it.isFile }?.let { f ->
            Text(stringResource(R.string.shots_last), style = MaterialTheme.typography.labelLarge)
            ShotRow(f)
        }

        HorizontalDivider()
        ShotSettingsSection(s, ::update)
    }
}

@Composable
private fun ShotRow(f: File) {
    Row(
        Modifier.fillMaxWidth().clickable { InAppViewer.file = f }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AsyncImage(model = f, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp))
        Text(f.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShotSettingsSection(s: ShotSettings, update: ((ShotSettings) -> ShotSettings) -> Unit) {
    val context = LocalContext.current
    val app = remember { SettingsStore(context).value }
    Text(stringResource(R.string.shots_settings), style = MaterialTheme.typography.titleMedium)

    // ---- the button ----
    Text(stringResource(R.string.shots_button), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = s.buttonShape == ButtonShape.SQUARE, onClick = { update { it.copy(buttonShape = ButtonShape.SQUARE) } },
            label = { Text(stringResource(R.string.shots_shape_square)) })
        FilterChip(selected = s.buttonShape == ButtonShape.ROUND, onClick = { update { it.copy(buttonShape = ButtonShape.ROUND) } },
            label = { Text(stringResource(R.string.shots_shape_round)) })
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShotSettings.SIZES.forEach { d ->
            FilterChip(selected = s.buttonSizeDp == d, onClick = { update { it.copy(buttonSizeDp = d) } },
                label = { Text(stringResource(R.string.shots_size_dp, d)) })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.shots_button_always), modifier = Modifier.weight(1f))
        Switch(checked = s.buttonAlways, onCheckedChange = { v -> update { it.copy(buttonAlways = v) } })
    }
    Text(stringResource(R.string.shots_button_help), style = MaterialTheme.typography.bodySmall)

    Text(stringResource(R.string.shots_a11y_button), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = s.a11yButton == A11yButtonAction.TOGGLE_BUTTON, onClick = { update { it.copy(a11yButton = A11yButtonAction.TOGGLE_BUTTON) } },
            label = { Text(stringResource(R.string.shots_a11y_toggle)) })
        FilterChip(selected = s.a11yButton == A11yButtonAction.SHOOT, onClick = { update { it.copy(a11yButton = A11yButtonAction.SHOOT) } },
            label = { Text(stringResource(R.string.shots_a11y_shoot)) })
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.shots_open_annotator), modifier = Modifier.weight(1f))
        Switch(checked = s.openAnnotator, onCheckedChange = { v -> update { it.copy(openAnnotator = v) } })
    }
    Text(stringResource(R.string.shots_open_annotator_help), style = MaterialTheme.typography.bodySmall)

    // ---- the file ----
    Text(stringResource(R.string.shots_format), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShotFormat.entries.forEach { f ->
            FilterChip(selected = s.format == f, onClick = { update { it.copy(format = f) } }, label = { Text(f.name) })
        }
    }
    if (s.format.lossy) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShotSettings.QUALITIES.forEach { q ->
                FilterChip(selected = s.quality == q, onClick = { update { it.copy(quality = q) } }, label = { Text("$q %") })
            }
        }
    }
    Text(stringResource(R.string.shots_format_help), style = MaterialTheme.typography.bodySmall)

    Text(stringResource(R.string.shots_name_format), style = MaterialTheme.typography.labelLarge)
    OutlinedTextField(
        value = s.nameTemplate, onValueChange = { v -> update { it.copy(nameTemplate = v.take(80)) } },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShotSettings.TEMPLATES.forEach { t ->
            FilterChip(selected = s.nameTemplate == t, onClick = { update { it.copy(nameTemplate = t) } }, label = { Text(t) })
        }
    }
    Text(
        stringResource(R.string.shots_name_preview,
            ShotNames.fileStem(s.nameTemplate, System.currentTimeMillis(), 1, stringResource(R.string.shots_label_whatsapp)) + "." + s.format.ext),
        style = MaterialTheme.typography.bodySmall,
    )
    Text(stringResource(R.string.shots_name_help), style = MaterialTheme.typography.bodySmall)

    if (app.types.isNotEmpty()) {
        Text(stringResource(R.string.shots_note_type), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = s.noteType.isBlank(), onClick = { update { it.copy(noteType = "") } },
                label = { Text(stringResource(R.string.recorder_note_type_default)) })
            app.types.forEach { t ->
                FilterChip(selected = s.noteType == t.code, onClick = { update { it.copy(noteType = t.code) } }, label = { Text(t.name) })
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.shots_vibrate), modifier = Modifier.weight(1f))
        Switch(checked = s.vibrate, onCheckedChange = { v -> update { it.copy(vibrate = v) } })
    }

    // ---- the activity log ----
    HorizontalDivider()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.shots_log), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Switch(checked = s.logEnabled, onCheckedChange = { v -> update { it.copy(logEnabled = v) } })
    }
    Text(stringResource(R.string.shots_log_help), style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.shots_log_every), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShotSettings.LOG_MINUTES.forEach { m ->
            FilterChip(selected = s.logMinutes == m, onClick = { update { it.copy(logMinutes = m) } },
                label = { Text(stringResource(R.string.shots_log_minutes, m)) })
        }
    }
    var dir by remember(s.logDir) { mutableStateOf(s.logDir) }
    OutlinedTextField(
        value = dir, onValueChange = { dir = it.take(120) }, singleLine = true,
        label = { Text(stringResource(R.string.shots_log_folder)) },
        supportingText = { Text(ActivityLog.folder(dir).absolutePath) },
        modifier = Modifier.fillMaxWidth().onFocusChanged { f ->
            if (!f.isFocused && dir.trim() != s.logDir) update { it.copy(logDir = dir.trim().ifBlank { ShotSettings.DEFAULT_LOG_DIR }) }
        },
    )
    if (s.logEnabled && Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
        Text(stringResource(R.string.shots_log_no_storage), color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
    }
}
