package com.knotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.IconToggleButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.knotes.Note
import com.knotes.R
import com.knotes.util.Bidi
import com.knotes.util.Clauses
import com.knotes.util.Highlights
import com.knotes.util.Markdown
import kotlin.math.abs

/**
 * Read one note, tapping sentences to highlight them — the local-file counterpart of the Resources
 * full-text reader.
 *
 * <h3>Highlights live in the note file</h3>
 * A tapped sentence is wrapped in `==…==` **in the note itself**, not recorded in a phone-local set.
 * That is the difference between this and the Nibras resource reader, and it follows from where
 * the thing being read lives: a resource is a server record the phone only mirrors, so its
 * highlight has to be queued and pushed. A note *is* a file in a synced folder — so writing the
 * marker into the file means the highlight travels to the desktop and the backend by the same route
 * the note itself does, with nothing to sync, queue, or reconcile. It is also the same `==…==`
 * markdown the web client writes, so a note highlighted here reads correctly there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteReadScreen(
    note: Note,
    settings: com.knotes.AppSettings,
    /** Persists the note's new body — after a highlight is toggled, or while typing. */
    onSave: (String) -> Unit,
    /**
     * Tags changed: the CURRENT body plus the new type/priority/category. The body rides along
     * because saving tags rewrites the file, and anything typed but not yet written would be lost.
     */
    onTags: (body: String, type: String?, priority: Int, category: String?) -> Unit,
    onBack: () -> Unit,
    /** Open straight into edit mode — what the card's Edit button wants. */
    startInEdit: Boolean = false,
    /** Reports a Read⇄Edit switch, so the caller can reopen in the same mode after a rename. */
    onModeChange: (Boolean) -> Unit = {},
    /**
     * Hide the edit and tag controls. Tap-to-highlight still calls [onSave]. Used by the
     * AI-answers page, whose folder is Syncthing's:
     * an edit made here would be overwritten on the next sync, or worse, would win and diverge from
     * the desktop. Passing no-op save/tag callbacks alone is not enough — that leaves buttons that
     * appear to work and silently do nothing.
     */
    readOnly: Boolean = false,
    /**
     * Show the type/priority/category bar. Off for homeworks: the file name is the assignment's
     * identity in the homework folder, and the bar took a third of the screen.
     */
    showTags: Boolean = true,
) {
    // Read and edit are two views of one screen, as on the desktop's side pane: the same note, the
    // same full height, one tap apart. Editing in a six-line bar at the bottom of the list was the
    // thing that made a long note unworkable.
    var editing by remember(note.file.absolutePath) { mutableStateOf(startInEdit && !readOnly) }
    // The body as edited so far, so successive taps compose instead of each starting from the
    // note as it was when the screen opened.
    var source by remember(note.file.absolutePath) { mutableStateOf(note.content) }

    // Plain text plus a per-character flag: highlights are painted from the flags, so one made at
    // clause level (before taps became sentence-sized) still shows exactly as it was saved.
    val parsed = remember(source) { Highlights.split(source) }
    val plain = parsed.first
    val runs = remember(parsed) { Highlights.runs(parsed.first, parsed.second) }
    val spans = remember(plain) { Clauses.sentenceSpans(plain) }

    val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
    val annotated = remember(plain, runs, highlightColor, note.isRtl) {
        buildAnnotatedString {
            append(plain)
            // Direction per LINE, from its first strong letter — a note that mixes an English
            // heading with an Arabic quotation gets both right. Justified in the same pass.
            Bidi.lines(plain, fallbackRtl = note.isRtl).forEach {
                addStyle(Bidi.paragraphStyle(it.rtl), it.start, it.end)
            }
            // Markdown FIRST, highlights after: a highlighted clause that also happens to be bold
            // should read as both, and the later style wins where they set the same property.
            //
            // The markers are styled in place rather than stripped — every character keeps its
            // offset, so the clause spans and the tap hit-testing still line up with the text they
            // were computed from. Removing "**" would shift everything after it and highlight the
            // wrong words.
            Markdown.spans(plain).forEach { addStyle(it.style, it.start, it.end) }
            runs.forEach { r ->
                addStyle(SpanStyle(background = highlightColor, fontWeight = FontWeight.Bold), r.start, r.end)
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }

    // Highlighting is a mode, switched on with the highlighter button, as on the web: while it is
    // off the text is selectable (long-press, drag, Copy) and a tap does nothing to the note. With
    // taps always highlighting, selecting a passage to copy was impossible — the gesture that starts
    // a selection is the same press a tap is made of — and a stray touch while scrolling marked a
    // sentence in a file that syncs everywhere.
    var highlighting by remember(note.file.absolutePath) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current

    // No direction/alignment on the base style: each line carries its own (see Bidi), and a style
    // set here would be the one that wins for lines the paragraph styles don't cover.
    // Settings' reading size, times the zoom slider below the hints.
    val base = MaterialTheme.typography.bodyLarge
    val scale = settings.readingScale * ReadingZoom.factor
    val style = base.copy(fontSize = base.fontSize * scale, lineHeight = base.fontSize * scale * 1.7f)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.notes_back))
                    }
                },
                title = {
                    Text(
                        stringResource(if (readOnly) R.string.notes_read_ai_answer else if (editing) R.string.notes_edit else R.string.notes_read),
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                actions = {
                    if (!editing) {
                        // The reading text without the ==markers==: what was read, not its markup.
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(plain))
                            // Android 13+ confirms a copy itself; older versions say nothing.
                            if (android.os.Build.VERSION.SDK_INT < 33) {
                                android.widget.Toast.makeText(context, context.getString(R.string.notes_read_copied), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.notes_read_copy_all))
                        }
                        IconToggleButton(checked = highlighting, onCheckedChange = { highlighting = it }) {
                            Icon(
                                Icons.Filled.BorderColor,
                                contentDescription = stringResource(
                                    if (highlighting) R.string.notes_read_highlight_off else R.string.notes_read_highlight_on,
                                ),
                                tint = if (highlighting) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (!readOnly) {
                        FilterChip(
                            selected = !editing,
                            onClick = { editing = false; onModeChange(false) },
                            label = { Text(stringResource(R.string.notes_read)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                        Spacer(Modifier.width(6.dp))
                        FilterChip(
                            selected = editing,
                            onClick = { editing = true; onModeChange(true) },
                            label = { Text(stringResource(R.string.notes_edit)) },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                },
            )
        },
        bottomBar = {
            // The tag bar renames the file. Nothing on a synced folder may do that from here.
            if (!readOnly && showTags) {
                NoteTagBar(
                    settings = settings,
                    type = note.type,
                    priority = note.priority ?: settings.priorityMin,
                    category = note.category,
                    onType = { onTags(source, it, note.priority ?: settings.priorityMin, note.category) },
                    onPriority = { onTags(source, note.type, it, note.category) },
                    onCategory = { onTags(source, note.type, note.priority ?: settings.priorityMin, it) },
                )
            }
        },
    ) { padding ->
        if (editing) {
            // The whole screen, minus the bar. A note long enough to be worth reading is long
            // enough that a fixed-height box is the wrong shape to edit it in.
            NoteEditor(
                source = source,
                onChange = { source = it },
                onCommit = { onSave(source) },
                scale = scale,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The hints give way (and wrap) before the count does: squeezed, the count used to
                // break one letter per line.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(if (highlighting) R.string.notes_read_tap_clause_hint else R.string.notes_read_select_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (highlighting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Read-only (an AI answer) has neither the edit button nor the tags.
                    if (showTags && !readOnly) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.notes_read_edit_tags_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val n = runs.size
                if (n > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        pluralStringResource(R.plurals.notes_read_highlighted_count, n, n),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            ReadingZoom.Slider()
            HorizontalDivider()
            Spacer(Modifier.size(10.dp))

            if (!highlighting) {
                SelectionContainer {
                    Text(
                        text = annotated,
                        style = style,
                        onTextLayout = { layout = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else Text(
                text = annotated,
                style = style,
                onTextLayout = { layout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(spans) {
                        detectTapGestures { pos ->
                            val lr = layout ?: return@detectTapGestures
                            val offset = lr.getOffsetForPosition(pos)
                            // Nearest sentence when the tap lands in the gap between two (a space, or
                            // past the end of a short last line) — a tap that does nothing reads as
                            // the feature being broken.
                            val hit = spans.firstOrNull { offset in it.start until it.end }
                                ?: spans.minByOrNull { minOf(abs(offset - it.start), abs(offset - (it.end - 1))) }
                                ?: return@detectTapGestures
                            // Flags in, markers out (see Highlights): a sentence holding an older
                            // clause highlight becomes one highlight, never nested markers.
                            val updated = Highlights.toggle(source, hit.start, hit.end)
                            if (updated != source) {
                                source = updated
                                onSave(updated)
                            }
                        }
                    },
            )

            if (plain.isBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.notes_read_empty), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.size(32.dp))
        }
    }
}

/**
 * The note's text, filling whatever room the screen has.
 *
 * <h4>Saving</h4>
 * Typing updates the in-memory copy; the write happens when you pause (see the debounce) and again
 * when the editor leaves the composition — going Back, switching to Read, or opening another note.
 * Per-keystroke writes would rewrite the file on a synced folder dozens of times a sentence, which
 * Syncthing would faithfully propagate; waiting only for Back would lose the text if the process
 * were killed. Both together cost one write per pause.
 *
 * Direction follows the text: [Bidi] decides per line, so an English paragraph under an Arabic one
 * behaves while it is being typed, not only once it is saved.
 */
@Composable
private fun NoteEditor(
    source: String,
    onChange: (String) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
    /** The reader's text size (reading size × zoom), so switching to Edit keeps the same size. */
    scale: Float = 1f,
) {
    // Always the LATEST commit lambda, never the one captured when these effects started.
    //
    // This is not a formality. `onCommit` closes over the note being edited, and a tag change
    // renames the file — so the lambda captured at first composition points at a path that no
    // longer exists. `DisposableEffect(Unit)` never restarts, so without this it would fire that
    // stale lambda on the way out and write the body back to the OLD name, leaving two notes where
    // there was one. The debounce has the same trap by a narrower door: retagging without typing
    // leaves `source` byte-identical, so `LaunchedEffect(source)` doesn't restart either.
    val commit by rememberUpdatedState(onCommit)

    // Debounced write: restarts on every keystroke, so it fires once you stop.
    LaunchedEffect(source) {
        kotlinx.coroutines.delay(900)
        commit()
    }
    // And a final write when this leaves the screen, for text typed inside the debounce window.
    DisposableEffect(Unit) {
        onDispose { commit() }
    }

    OutlinedTextField(
        value = source,
        onValueChange = onChange,
        modifier = modifier,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            fontSize = MaterialTheme.typography.bodyLarge.fontSize * scale,
            lineHeight = MaterialTheme.typography.bodyLarge.fontSize * scale * 1.5f,
            // Each line (paragraph) takes its own direction from its first strong letter.
            textDirection = androidx.compose.ui.text.style.TextDirection.Content,
            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
        ),
        placeholder = { Text(stringResource(R.string.notes_read_empty_start_typing)) },
    )
}
