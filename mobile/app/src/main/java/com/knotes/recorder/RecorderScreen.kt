package com.knotes.recorder

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.knotes.R
import com.knotes.SettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The voice recorder page. Built to be used without looking closely — in a car holder: one very
 * large button records and stops, one pauses, and the session's end is a separate, smaller choice
 * so it is not hit by accident.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecorderScreen(onPlay: (File) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { RecorderService.restore(context) }
    val st by RecorderService.state.collectAsState()
    val pendingClear by RecorderService.pendingClear.collectAsState()
    var settings by remember { mutableStateOf(RecorderSettings.load(context)) }
    fun update(f: (RecorderSettings) -> RecorderSettings) { settings = f(settings); RecorderSettings.save(context, settings) }

    var hasMic by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var afterGrant by remember { mutableStateOf<(() -> Unit)?>(null) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        hasMic = r[Manifest.permission.RECORD_AUDIO] == true
        if (hasMic) afterGrant?.invoke()
        afterGrant = null
    }
    fun withMic(run: () -> Unit) {
        if (hasMic) run() else {
            afterGrant = run
            askMic.launch(buildList {
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.toTypedArray())
        }
    }
    fun send(action: String, kind: SessionKind? = null, label: String? = null) =
        withMic { RecorderService.send(context, action, kind, label) }

    // Clear: the service has let the session go; its recordings go to the trash from here, where
    // Android can show its own confirmation.
    var clearNote by remember { mutableStateOf<String?>(null) }
    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        clearNote = context.getString(
            if (r.resultCode == android.app.Activity.RESULT_OK) R.string.recorder_cleared_trash else R.string.recorder_cleared_kept,
            RecorderTrash.clearedRoot().absolutePath,
        )
    }
    LaunchedEffect(pendingClear) {
        val s = pendingClear ?: return@LaunchedEffect
        RecorderService.clearHandled()
        // In the page's scope, not this effect's: marking it handled changes this effect's key,
        // which would cancel the work half done.
        scope.launch {
            val sender = RecorderTrash.prepare(context, s)
            if (sender != null) trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
            else clearNote = context.getString(R.string.recorder_cleared_kept, RecorderTrash.clearedRoot().absolutePath)
        }
    }

    // The running clock, ticking only while something records.
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(st.recording, st.paused) {
        while (st.recording && !st.paused) { now = SystemClock.elapsedRealtime(); delay(250) }
    }
    val clipMs = if (st.recording && !st.paused) st.clipMs + (now - st.sinceElapsed) else st.clipMs

    var label by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val session = st.session

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.recorder_title), style = MaterialTheme.typography.titleLarge)
        st.error?.let { Text(stringResource(R.string.recorder_error, it), color = MaterialTheme.colorScheme.error) }
        clearNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        if (session == null) {
            OutlinedTextField(
                value = label, onValueChange = { label = it.take(60) }, singleLine = true,
                label = { Text(stringResource(R.string.recorder_label_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.recorder_label_driving, R.string.recorder_label_meeting, R.string.recorder_label_walk).forEach { res ->
                    val t = stringResource(res)
                    FilterChip(selected = label == t, onClick = { label = if (label == t) "" else t }, label = { Text(t) })
                }
            }
            Button(
                onClick = { send(RecorderService.ACTION_START_SESSION, SessionKind.NORMAL, label); clearNote = null },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(stringResource(R.string.recorder_start_session), fontSize = 16.sp) }
            OutlinedButton(
                onClick = { send(RecorderService.ACTION_START_SESSION, SessionKind.CONSTANT, label); clearNote = null },
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) { Text(stringResource(R.string.recorder_start_constant)) }
            Text(stringResource(R.string.recorder_constant_help), style = MaterialTheme.typography.bodySmall)
            BigRecordButton(recording = false) { send(RecorderService.ACTION_RECORD); clearNote = null }
            Text(stringResource(R.string.recorder_quick_help), style = MaterialTheme.typography.bodySmall)
        } else {
            val kindLabel = stringResource(
                when (session.kind) {
                    SessionKind.CONSTANT -> R.string.recorder_note_constant
                    SessionKind.SINGLE -> R.string.recorder_single
                    SessionKind.NORMAL -> R.string.recorder_note_title
                }
            )
            Text(
                session.label.ifBlank { kindLabel },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(
                    R.string.recorder_session_line,
                    SimpleDateFormat("HH:mm", Locale.US).format(Date(session.startedAt)),
                    pluralStringResource(R.plurals.recorder_n_recordings, session.clips.size, session.clips.size),
                    RecorderFormats.clock(session.totalMs),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                when {
                    st.recording && st.paused -> stringResource(R.string.recorder_paused)
                    st.recording -> stringResource(R.string.recorder_recording)
                    else -> stringResource(R.string.recorder_ready)
                } + if (st.recording) "  " + RecorderFormats.clock(clipMs) else "",
                style = MaterialTheme.typography.headlineMedium,
                color = if (st.recording && !st.paused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            BigRecordButton(recording = st.recording) {
                send(if (st.recording) RecorderService.ACTION_STOP else RecorderService.ACTION_RECORD)
            }
            if (st.recording && Build.VERSION.SDK_INT >= 24) {
                OutlinedButton(
                    onClick = { send(RecorderService.ACTION_PAUSE_TOGGLE) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(if (st.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(if (st.paused) R.string.recorder_resume else R.string.recorder_pause), fontSize = 16.sp)
                }
            }
            if (session.kind != SessionKind.SINGLE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { send(RecorderService.ACTION_END_SESSION) },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(if (session.kind == SessionKind.CONSTANT) R.string.recorder_keep else R.string.recorder_end_session)) }
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Filled.Delete, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.recorder_clear))
                    }
                }
            }
            if (session.clips.isNotEmpty()) {
                HorizontalDivider()
                session.clips.asReversed().forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPlay(File(session.companionDir, c.fileName)) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.PlayArrow, stringResource(R.string.recorder_play), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(c.startedAt)), modifier = Modifier.weight(1f))
                        Text(RecorderFormats.clock(c.durationMs))
                    }
                }
            }
        }

        HorizontalDivider()
        RecorderSettingsSection(settings, ::update)
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.recorder_clear_title)) },
            text = { Text(stringResource(R.string.recorder_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    RecorderService.send(context, RecorderService.ACTION_DISCARD_SESSION)
                }) { Text(stringResource(R.string.recorder_clear)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
private fun BigRecordButton(recording: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (recording) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        ),
        modifier = Modifier.fillMaxWidth().height(76.dp),
    ) {
        Icon(if (recording) Icons.Filled.Stop else Icons.Filled.Mic, null, modifier = Modifier.size(32.dp))
        Spacer(Modifier.size(12.dp))
        Text(stringResource(if (recording) R.string.recorder_stop else R.string.recorder_record), fontSize = 19.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecorderSettingsSection(s: RecorderSettings, update: ((RecorderSettings) -> RecorderSettings) -> Unit) {
    val context = LocalContext.current
    val app = remember { SettingsStore(context).value }
    Text(stringResource(R.string.recorder_settings), style = MaterialTheme.typography.titleMedium)

    Text(stringResource(R.string.recorder_format), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RecFormat.entries.filter { Build.VERSION.SDK_INT >= it.minSdk }.forEach { f ->
            FilterChip(selected = s.effectiveFormat == f, onClick = { update { it.copy(format = f) } }, label = {
                Text(stringResource(when (f) {
                    RecFormat.M4A -> R.string.recorder_format_m4a
                    RecFormat.OPUS -> R.string.recorder_format_opus
                    RecFormat.AMR_WB -> R.string.recorder_format_amr
                }))
            })
        }
    }
    Text(stringResource(R.string.recorder_format_help), style = MaterialTheme.typography.bodySmall)

    Text(stringResource(R.string.recorder_quality), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RecQuality.entries.forEach { q ->
            val spec = RecorderFormats.spec(s.effectiveFormat, q)
            FilterChip(selected = s.quality == q, onClick = { update { it.copy(quality = q) } }, label = {
                Text(stringResource(when (q) {
                    RecQuality.LOW -> R.string.recorder_q_low
                    RecQuality.STANDARD -> R.string.recorder_q_standard
                    RecQuality.HIGH -> R.string.recorder_q_high
                    RecQuality.MAX -> R.string.recorder_q_max
                }) + " · ${spec.bitRate / 1000} kb/s")
            })
        }
    }
    Text(
        stringResource(R.string.recorder_quality_line,
            RecorderFormats.spec(s.effectiveFormat, s.quality).sampleRate / 1000.0,
            RecorderFormats.mbPerHour(s.effectiveFormat, s.quality)),
        style = MaterialTheme.typography.bodySmall,
    )
    Text(stringResource(R.string.recorder_quality_help), style = MaterialTheme.typography.bodySmall)

    Text(stringResource(R.string.recorder_source), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RecSource.entries.filter { Build.VERSION.SDK_INT >= it.minSdk }.forEach { src ->
            FilterChip(selected = s.effectiveSource == src, onClick = { update { it.copy(source = src) } }, label = {
                Text(stringResource(when (src) {
                    RecSource.MIC -> R.string.recorder_src_mic
                    RecSource.VOICE_COMMUNICATION -> R.string.recorder_src_voice_comm
                    RecSource.VOICE_RECOGNITION -> R.string.recorder_src_voice_rec
                    RecSource.UNPROCESSED -> R.string.recorder_src_raw
                }))
            })
        }
    }
    Text(stringResource(R.string.recorder_source_help), style = MaterialTheme.typography.bodySmall)

    Text(stringResource(R.string.recorder_name_format), style = MaterialTheme.typography.labelLarge)
    OutlinedTextField(
        value = s.nameTemplate, onValueChange = { v -> update { it.copy(nameTemplate = v.take(80)) } },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RecorderFormats.TEMPLATES.forEach { t ->
            FilterChip(selected = s.nameTemplate == t, onClick = { update { it.copy(nameTemplate = t) } }, label = { Text(t) })
        }
    }
    Text(
        stringResource(R.string.recorder_name_preview,
            RecorderFormats.fileStem(s.nameTemplate, System.currentTimeMillis(), 1, stringResource(R.string.recorder_label_driving)) + "." + s.effectiveFormat.ext),
        style = MaterialTheme.typography.bodySmall,
    )
    Text(stringResource(R.string.recorder_name_help), style = MaterialTheme.typography.bodySmall)

    if (app.types.isNotEmpty()) {
        Text(stringResource(R.string.recorder_note_type), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = s.noteType.isBlank(), onClick = { update { it.copy(noteType = "") } },
                label = { Text(stringResource(R.string.recorder_note_type_default)) })
            app.types.forEach { t ->
                FilterChip(selected = s.noteType == t.code, onClick = { update { it.copy(noteType = t.code) } }, label = { Text(t.name) })
            }
        }
    }

    Text(stringResource(R.string.recorder_chunk), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 15, 30, 60, 120).forEach { m ->
            FilterChip(selected = s.chunkMinutes == m, onClick = { update { it.copy(chunkMinutes = m) } }, label = {
                Text(if (m == 0) stringResource(R.string.recorder_chunk_none) else stringResource(R.string.recorder_minutes, m))
            })
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.recorder_vibrate), modifier = Modifier.weight(1f))
        Switch(checked = s.vibrate, onCheckedChange = { v -> update { it.copy(vibrate = v) } })
    }
}
