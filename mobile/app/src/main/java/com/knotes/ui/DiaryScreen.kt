package com.knotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.knotes.R
import com.knotes.nibras.Diary
import com.knotes.nibras.DiaryPage
import com.knotes.nibras.PushCenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

private val STAMP_LINE = Regex("""^\[(\d{2}:\d{2})]""")
private val STAMP_ANY = Regex("""\[\d{2}:\d{2}]""")

/**
 * The web Diary on the phone, after the Standard Notes layout: the days on one side, the day's
 * page on the other (one at a time on a narrow screen). Pages are read-only here — the web is
 * where a page is edited — but the box under a page adds an entry, stamped `[HH:mm]`, to its end.
 *
 * Opens on today with the box focused, so writing needs no tap first. Fully offline: every page is
 * kept on the phone, and entries written without a server show at once and are sent later
 * ([Diary], drained by [PushCenter]).
 */
@Composable
fun DiaryScreen(baseUrl: String) {
    val context = LocalContext.current
    var pages by remember { mutableStateOf<List<DiaryPage>?>(null) }
    var offlineSince by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    // Narrow screens: the page (true) or the list of days (false). Starts on the page — today.
    var showPage by rememberSaveable { mutableStateOf(true) }
    var reload by remember { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val queued by Diary.pending.collectAsState()
    val sentEntries by Diary.sent.collectAsState()
    // What a page shows: the saved copy, then entries sent since it was fetched, then queued ones.
    val pending = sentEntries + queued
    val tick by com.knotes.nibras.ServerRefresh.tick.collectAsState()

    // Entries sent in the background (the connection came back): fetch the pages afresh.
    LaunchedEffect(sentEntries.size) { if (sentEntries.isNotEmpty()) reload++ }

    LaunchedEffect(baseUrl, tick, reload) {
        Diary.seed(context)
        val cached = withContext(Dispatchers.IO) { Diary.cached(context) }
        if (cached != null && pages == null) pages = cached
        if (baseUrl.isBlank()) {
            if (pages == null) pages = emptyList()
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) { PushCenter.drainNow(context) }
        val fresh = Diary.refresh(context, baseUrl)
        if (fresh != null) {
            pages = fresh; offlineSince = null; error = null
        } else if (cached != null) {
            offlineSince = Diary.savedAt(context)
        } else {
            pages = emptyList()
            error = context.getString(R.string.server_unreachable_nothing_saved)
        }
    }

    val today = LocalDate.now()
    val day = runCatching { LocalDate.parse(selected) }.getOrDefault(today)
    val byDate = pages.orEmpty().associateBy { it.date }
    fun textOf(d: LocalDate) = Diary.withPending(byDate[d]?.text.orEmpty(), pending.filter { it.date == d })
    // Today always heads the list, written in or not; then every day with something on its page,
    // newest first (a summary journal with an empty description is not a diary day).
    val days = (listOf(today) + pending.map { it.date } + byDate.keys).distinct()
        .filter { it == today || textOf(it).isNotBlank() }.sortedDescending()
    val q = query.trim()
    val shownDays = if (q.isEmpty()) days else days.filter { textOf(it).contains(q, ignoreCase = true) }

    val list: @Composable (Modifier) -> Unit = { mod ->
        DayList(
            modifier = mod,
            days = shownDays,
            selected = day,
            query = query,
            onQuery = { query = it },
            preview = { d -> DiaryPage(d, null, textOf(d), null).preview },
            words = { d -> textOf(d).split(Regex("\\s+")).count { it.isNotBlank() } },
            waiting = { d -> queued.count { it.date == d } },
            onPick = { d -> selected = d.toString(); showPage = true },
        )
    }
    val page: @Composable (Modifier, Boolean) -> Unit = { mod, narrow ->
        DayPage(
            modifier = mod,
            date = day,
            text = textOf(day),
            waiting = queued.count { it.date == day },
            offlineSince = offlineSince,
            error = error,
            loading = pages == null,
            narrow = narrow,
            onDays = { showPage = false },
            onRefresh = { reload++ },
            onAppend = { text ->
                Diary.append(context, day, text, LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)))
                reload++
            },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        if (maxWidth >= 600.dp) {
            Row(Modifier.fillMaxSize()) {
                list(Modifier.width(260.dp).fillMaxHeight())
                VerticalDivider()
                page(Modifier.weight(1f).fillMaxHeight(), false)
            }
        } else {
            BackHandler(enabled = !showPage) { showPage = true; selected = today.toString() }
            if (showPage) page(Modifier.fillMaxSize(), true) else list(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun DayList(
    modifier: Modifier,
    days: List<LocalDate>,
    selected: LocalDate,
    query: String,
    onQuery: (String) -> Unit,
    preview: (LocalDate) -> String,
    words: (LocalDate) -> Int,
    waiting: (LocalDate) -> Int,
    onPick: (LocalDate) -> Unit,
) {
    val fmt = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }
    Column(modifier) {
        Text(
            stringResource(R.string.diary_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 4.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.diary_search)) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(days, key = { it.toString() }) { d ->
                val isSel = d == selected
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(d) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        d.format(fmt),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    val p = preview(d)
                    if (p.isNotEmpty()) {
                        Text(
                            p,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val w = words(d)
                    val n = waiting(d)
                    if (w > 0 || n > 0) {
                        Text(
                            buildString {
                                append(stringResource(R.string.diary_words, w))
                                if (n > 0) append(" · ").append(stringResource(R.string.diary_waiting, n))
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (n > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
                        )
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun DayPage(
    modifier: Modifier,
    date: LocalDate,
    text: String,
    waiting: Int,
    offlineSince: Long?,
    error: String?,
    loading: Boolean,
    narrow: Boolean,
    onDays: () -> Unit,
    onRefresh: () -> Unit,
    onAppend: (String) -> Unit,
) {
    var draft by rememberSaveable(date.toString()) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val scroll = rememberLazyListState()
    val pageRtl = remember(text) {
        com.knotes.util.Bidi.isRtlLine(text.replace(STAMP_ANY, "")) == true
    }
    val paragraphs = remember(text) { text.split(Regex("\n\\s*\n")).map { it.trim('\n') }.filter { it.isNotBlank() } }
    val isToday = date == LocalDate.now()
    // Today: straight to writing — the box takes the keyboard and the end of the page stays in sight.
    // An earlier day is opened to be read: from its start, with the keyboard down until asked for.
    LaunchedEffect(date) { if (isToday) runCatching { focus.requestFocus() } }
    var wrote by remember(date) { mutableStateOf(false) }
    LaunchedEffect(date, paragraphs.size) {
        if (paragraphs.isEmpty()) return@LaunchedEffect
        if (isToday || wrote) scroll.scrollToItem(paragraphs.size - 1) else scroll.scrollToItem(0)
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(end = 4.dp)) {
            if (narrow) {
                IconButton(onClick = onDays) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = stringResource(R.string.diary_days))
                }
            }
            Column(Modifier.weight(1f).padding(start = if (narrow) 0.dp else 12.dp)) {
                Text(
                    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                    style = MaterialTheme.typography.titleMedium,
                )
                val status = buildList {
                    if (waiting > 0) add(stringResource(R.string.diary_waiting, waiting))
                    offlineSince?.let {
                        add(stringResource(R.string.work_inbox_offline,
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))))
                    }
                }
                if (status.isNotEmpty()) {
                    Text(status.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary)
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.work_inbox_refresh))
            }
        }
        HorizontalDivider()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                error != null && paragraphs.isEmpty() ->
                    Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                paragraphs.isEmpty() && !loading ->
                    Text(stringResource(R.string.diary_empty_day), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp))
                else -> SelectionContainer {
                    LazyColumn(
                        state = scroll,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(paragraphs.size) { i -> Paragraph(paragraphs[i], pageRtl) }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text(stringResource(R.string.diary_add_hint)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                maxLines = 6,
            )
            IconButton(
                enabled = draft.isNotBlank(),
                onClick = {
                    onAppend(draft)
                    draft = ""
                    wrote = true
                },
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.diary_add))
            }
        }
    }
}

/** One paragraph, its own direction (an Arabic one right to left), a leading [HH:mm] stamp dimmed. */
@Composable
private fun Paragraph(p: String, pageRtl: Boolean) {
    val stamp = STAMP_LINE.find(p)
    val color = MaterialTheme.colorScheme.outline
    val annotated = buildAnnotatedString {
        if (stamp != null) {
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium)) { append(stamp.value) }
            append(p.substring(stamp.value.length))
        } else {
            append(p)
        }
    }
    Text(
        annotated,
        style = MaterialTheme.typography.bodyLarge.copy(
            // A stamped entry takes its direction from the words after the stamp, not the digits.
            // A line with no letters at all (a divider, a time) follows the page's direction.
            textDirection = when (com.knotes.util.Bidi.isRtlLine(if (stamp != null) p.substring(stamp.value.length) else p)) {
                true -> if (stamp != null) TextDirection.Rtl else TextDirection.Content
                false -> if (stamp != null) TextDirection.Ltr else TextDirection.Content
                null -> if (pageRtl) TextDirection.Rtl else TextDirection.Ltr
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
