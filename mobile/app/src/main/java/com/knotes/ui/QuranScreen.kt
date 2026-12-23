package com.knotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import com.knotes.R
import com.knotes.quran.QuranAya
import com.knotes.quran.QuranLinkedNote
import com.knotes.quran.QuranStore
import com.knotes.quran.QuranSurah
import com.knotes.util.FriendlyTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val GREEN = Color(0xFF2E7D32)
/** Notes longer than this start folded. */
private const val FOLD = 600

/**
 * The Quran module on the phone: the surahs (mushaf or revelation order, a filter, bookmarked
 * only), and a surah's ayat — vocalized, with the exegesis, the notes and the notes linked to each
 * aya. A surah and an aya can be bookmarked, and a note added to an aya, here and offline; the
 * server gets them as soon as it can be reached, a note appended after the aya's existing notes.
 */
@Composable
fun QuranScreen(baseUrl: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val overview by QuranStore.overview.collectAsState()
    val pending by QuranStore.pending.collectAsState()
    val tick by com.knotes.nibras.ServerRefresh.tick.collectAsState()
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    /** The aya to scroll to when a surah is opened from the list of ayat with notes. */
    var openAya by rememberSaveable { mutableStateOf<Int?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var reached by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(baseUrl, tick) {
        withContext(Dispatchers.IO) {
            QuranStore.seed(context)
            reached = QuranStore.refreshOverview(context, baseUrl)
            if (reached == true) QuranStore.drain(context, baseUrl)
        }
    }

    val current = open
    if (current != null) {
        BackHandler { open = null; openAya = null }
        SurahReader(baseUrl, current, openAya, onBack = { open = null; openAya = null })
        return
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        val ov = overview
        when {
            ov == null && reached == false -> Message(stringResource(R.string.quran_unreachable))
            ov == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> {
                if (!ov.enabled) Banner(stringResource(R.string.quran_off))
                if (ov.surahs.isNotEmpty()) {
                    TabRow(selectedTabIndex = tab) {
                        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.quran_tab_surahs)) })
                        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.quran_tab_noted)) })
                    }
                }
                if (ov.surahs.isEmpty()) {
                    Message(stringResource(R.string.quran_empty))
                } else if (tab == 1) {
                    AyatWithNotes(baseUrl, ov.surahs, onOpen = { s, a -> openAya = a; open = s })
                } else {
                    SurahList(ov.surahs, pending.size, pending.count { it.error != null },
                        onOpen = { open = it },
                        onOpenAya = { s, a -> openAya = a; open = s },
                        onBookmark = { n, on -> QuranStore.bookmarkSurah(context, n, on); com.knotes.nibras.PushCenter.drainAll(context) },
                        onDiscardRefused = { pending.filter { it.error != null }.forEach { QuranStore.discard(context, it.ref) } },
                        onSaveAll = { progress ->
                            scope.launch(Dispatchers.IO) {
                                val all = ov.surahs.map { it.number }
                                all.forEachIndexed { i, n ->
                                    progress(i + 1, all.size)
                                    if (QuranStore.fetchSurah(context, baseUrl, n) == null) return@launch
                                }
                                progress(0, 0)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Banner(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun SurahList(
    surahs: List<com.knotes.quran.QuranSurahRow>,
    pendingCount: Int,
    refusedCount: Int,
    onOpen: (Int) -> Unit,
    onOpenAya: (Int, Int) -> Unit,
    onBookmark: (Int, Boolean) -> Unit,
    onDiscardRefused: () -> Unit,
    onSaveAll: ((Int, Int) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf("") }
    var revelation by rememberSaveable { mutableStateOf(false) }
    var onlyMarked by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var savedCount by remember { mutableStateOf(QuranStore.savedSurahs(context).size) }

    val shown = remember(surahs, filter, revelation, onlyMarked) {
        val f = filter.trim()
        surahs
            .let { if (revelation) it.sortedBy { s -> s.revelationOrder ?: 999 } else it }
            .filter { !onlyMarked || it.bookmarked || it.bookmarkedAyat > 0 }
            .filter { f.isEmpty() || it.name.contains(f) || it.number.toString() == f }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.quran_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = {
            onSaveAll { done, total ->
                saving = if (total == 0) null else done to total
                if (total == 0 || done == total) savedCount = QuranStore.savedSurahs(context).size
            }
        }) { Icon(Icons.Filled.CloudDownload, contentDescription = stringResource(R.string.quran_save_all)) }
    }
    Text(
        saving?.let { stringResource(R.string.quran_saving, it.first, it.second) }
            ?: stringResource(R.string.quran_saved_count, savedCount, surahs.size),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 14.dp),
    )
    if (pendingCount > 0) Banner(stringResource(R.string.quran_pending, pendingCount))
    if (refusedCount > 0) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.quran_refused, refusedCount), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
            TextButton(onClick = onDiscardRefused) { Text(stringResource(R.string.quran_discard)) }
        }
    }
    OutlinedTextField(
        value = filter,
        onValueChange = { filter = it },
        singleLine = true,
        placeholder = { Text(stringResource(R.string.quran_filter)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    )
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !revelation, onClick = { revelation = false }, label = { Text(stringResource(R.string.quran_order_mushaf)) })
        FilterChip(selected = revelation, onClick = { revelation = true }, label = { Text(stringResource(R.string.quran_order_revelation)) })
        FilterChip(selected = onlyMarked, onClick = { onlyMarked = !onlyMarked }, label = { Text(stringResource(R.string.quran_only_bookmarked)) })
    }
    // Ayat holding the words, searched in the surahs saved on the phone — no network needed. Not
    // for a number (that picks a surah) or a single letter.
    val query = filter.trim()
    val searchAyat = query.length >= 2 && query.any { !it.isDigit() }
    var hits by remember { mutableStateOf<List<QuranStore.AyaHit>?>(null) }
    LaunchedEffect(query, savedCount) {
        if (!searchAyat) { hits = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(300)
        hits = withContext(Dispatchers.IO) { QuranStore.searchAyat(context, query) }
    }

    HorizontalDivider(Modifier.padding(top = 4.dp))
    LazyColumn(Modifier.fillMaxSize()) {
        if (searchAyat && shown.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.quran_surah_hits, shown.size)) }
        }
        items(shown, key = { it.number }) { s ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(s.number) }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (if (revelation) s.revelationOrder ?: s.number else s.number).toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(34.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        s.name,
                        fontSize = 20.sp,
                        fontFamily = FontFamily.Serif,
                        textAlign = TextAlign.Right,
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.quran_ayat, s.ayaCount) +
                            (if (s.bookmarkedAyat > 0) " · ★${s.bookmarkedAyat}" else "") +
                            (if (s.withNotes + s.linked > 0) " · ✎${s.withNotes + s.linked}" else ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Right,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                IconButton(onClick = { onBookmark(s.number, !s.bookmarked) }) {
                    Icon(
                        if (s.bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = stringResource(if (s.bookmarked) R.string.quran_unbookmark_surah else R.string.quran_bookmark_surah),
                        tint = if (s.bookmarked) GREEN else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
        }
        val found = hits
        if (searchAyat) {
            item {
                SectionLabel(
                    if (found == null) stringResource(R.string.quran_searching)
                    else stringResource(R.string.quran_aya_hits, found.size, savedCount, surahs.size),
                )
                if (savedCount < surahs.size) {
                    Text(
                        stringResource(R.string.quran_search_save_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                    )
                }
            }
            items(found.orEmpty(), key = { "a${it.surah}:${it.aya}" }) { h ->
                Column(
                    Modifier.fillMaxWidth().clickable { onOpenAya(h.surah, h.aya) }.padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        "${h.surahName} · ${h.aya}" + when (h.field) {
                            "exegesis" -> " · " + stringResource(R.string.quran_hit_exegesis)
                            "notes" -> " · " + stringResource(R.string.quran_hit_notes)
                            else -> ""
                        },
                        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Rtl),
                        color = GREEN,
                        textAlign = TextAlign.Right,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        h.text,
                        fontSize = 18.sp,
                        fontFamily = FontFamily.Serif,
                        maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        textAlign = TextAlign.Right,
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                HorizontalDivider()
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 2.dp),
    )
}

@Composable
private fun SurahReader(baseUrl: String, number: Int, startAya: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val version by QuranStore.version.collectAsState()
    val pending by QuranStore.pending.collectAsState()
    var surah by remember(number) { mutableStateOf<QuranSurah?>(null) }
    var offlineSince by remember(number) { mutableStateOf<Long?>(null) }
    var missing by remember(number) { mutableStateOf(false) }
    var noteFor by remember { mutableStateOf<QuranAya?>(null) }
    val list = rememberLazyListState()
    var scrolled by remember(number) { mutableStateOf(false) }

    // On opening: the saved copy at once, then the server's.
    LaunchedEffect(number) {
        withContext(Dispatchers.IO) {
            val cached = QuranStore.cachedSurah(context, number)
            if (cached != null) surah = cached
            val fresh = QuranStore.fetchSurah(context, baseUrl, number)
            when {
                fresh != null -> { surah = fresh; offlineSince = null }
                cached != null -> offlineSince = QuranStore.savedAt(context, number)
                else -> missing = true
            }
        }
    }
    // A change made here (queued) or one the server took (a sync): the saved copy again.
    LaunchedEffect(version, pending) {
        withContext(Dispatchers.IO) { QuranStore.cachedSurah(context, number)?.let { surah = it } }
    }
    // Opened from the ayat with notes: straight to that aya, once.
    val loaded = surah
    LaunchedEffect(loaded != null) {
        if (loaded == null || scrolled) return@LaunchedEffect
        scrolled = true
        val i = startAya?.let { n -> loaded.ayat.indexOfFirst { it.number == n } } ?: -1
        if (i >= 0) list.scrollToItem(i + if (loaded.notes.isNotBlank()) 1 else 0)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        val s = surah
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.quran_back)) }
            Text(
                if (s != null) "سورة ${s.name}" else "…",
                fontSize = 24.sp,
                fontFamily = FontFamily.Serif,
                color = GREEN,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Rtl),
                modifier = Modifier.weight(1f),
            )
            if (s != null) {
                IconButton(onClick = {
                    QuranStore.bookmarkSurah(context, s.number, !s.bookmarked)
                    com.knotes.nibras.PushCenter.drainAll(context)
                }) {
                    Icon(
                        if (s.bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = stringResource(if (s.bookmarked) R.string.quran_unbookmark_surah else R.string.quran_bookmark_surah),
                        tint = if (s.bookmarked) GREEN else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        offlineSince?.let { Banner(stringResource(R.string.quran_offline, FriendlyTime.ago(context, it))) }
        HorizontalDivider()
        when {
            s != null -> {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp), state = list) {
                    if (s.notes.isNotBlank()) item { Column { NotesBlock(stringResource(R.string.quran_notes), s.notes, emptyList()) } }
                    items(s.ayat, key = { it.number }) { a ->
                        AyaCard(
                            surah = s.number,
                            aya = a,
                            onBookmark = {
                                QuranStore.bookmarkAya(context, s.number, a.number, !a.bookmarked)
                                com.knotes.nibras.PushCenter.drainAll(context)
                            },
                            onNote = { noteFor = a },
                        )
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            missing -> Message(stringResource(R.string.quran_not_saved))
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }

    noteFor?.let { a ->
        var text by remember(a.number) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { noteFor = null },
            title = { Text("${stringResource(R.string.quran_add_note)} · $number:${a.number}") },
            text = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = { Text(stringResource(R.string.quran_note_hint)) },
                        minLines = 4,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl, textAlign = TextAlign.Right),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    QuranStore.addNote(context, number, a.number, text)
                    com.knotes.nibras.PushCenter.drainAll(context)
                    noteFor = null
                }) { Text(stringResource(R.string.quran_note_save)) }
            },
            dismissButton = { TextButton(onClick = { noteFor = null }) { Text(stringResource(R.string.quran_cancel)) } },
        )
    }
}

@Composable
private fun AyaCard(surah: Int, aya: QuranAya, onBookmark: () -> Unit, onNote: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$surah:${aya.number}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            IconButton(onClick = onNote) { Icon(Icons.Filled.EditNote, contentDescription = stringResource(R.string.quran_add_note)) }
            IconButton(onClick = onBookmark) {
                Icon(
                    if (aya.bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = stringResource(if (aya.bookmarked) R.string.quran_unbookmark_aya else R.string.quran_bookmark_aya),
                    tint = if (aya.bookmarked) GREEN else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            (aya.vocalized.ifBlank { aya.text }).trim() + "  ﴿${aya.number}﴾",
            fontSize = 23.sp,
            lineHeight = 44.sp,
            fontFamily = FontFamily.Serif,
            textAlign = TextAlign.Right,
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
            modifier = Modifier.fillMaxWidth(),
        )
        if (aya.exegesis.isNotBlank()) {
            Section(stringResource(R.string.quran_exegesis), GREEN)
            RtlText(aya.exegesis.trim(), 16.sp)
        }
        if (aya.notes.isNotBlank() || aya.pendingNotes.isNotEmpty()) {
            NotesBlock(stringResource(R.string.quran_notes), aya.notes, aya.pendingNotes)
        }
        if (aya.linked.isNotEmpty()) {
            Section(stringResource(R.string.quran_linked, countNotes(aya.linked)), MaterialTheme.colorScheme.onSurfaceVariant)
            LinkedNotes(aya.linked, 0)
        }
    }
}

private fun countNotes(ns: List<QuranLinkedNote>): Int = ns.sumOf { 1 + countNotes(it.children) }

@Composable
private fun Section(label: String, color: Color) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = color,
        textAlign = TextAlign.Right,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun RtlText(text: String, size: androidx.compose.ui.unit.TextUnit, color: Color = Color.Unspecified) {
    Text(
        text,
        fontSize = size,
        lineHeight = size * 1.7f,
        color = color,
        textAlign = TextAlign.Right,
        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.NotesBlock(label: String, notes: String, waiting: List<String>) {
    var unfold by remember(notes) { mutableStateOf(false) }
    val body = notes.trim()
    val long = body.length > FOLD
    Section(label, MaterialTheme.colorScheme.onSurfaceVariant)
    if (body.isNotEmpty()) {
        RtlText(if (long && !unfold) body.take(FOLD) + "…" else body, 15.sp)
        if (long) {
            TextButton(onClick = { unfold = !unfold }, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(if (unfold) R.string.quran_show_less else R.string.quran_show_all))
            }
        }
    }
    waiting.forEach { w ->
        Text(
            stringResource(R.string.quran_waiting),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
            textAlign = TextAlign.Right,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        RtlText(w, 15.sp, MaterialTheme.colorScheme.tertiary)
    }
}

@Composable
private fun LinkedNotes(notes: List<QuranLinkedNote>, depth: Int) {
    notes.forEach { n ->
        Column(Modifier.fillMaxWidth().padding(start = (depth * 14).dp, top = 4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        (if (depth > 0) "↳ " else "") + n.title.ifBlank { "#${n.id}" },
                        fontWeight = FontWeight.SemiBold,
                        color = GREEN,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val t = n.text.trim()
                    if (t.isNotEmpty() && t != n.title.trim()) {
                        Text(
                            if (t.length > 900) t.take(900) + "…" else t,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Box(Modifier.width(2.dp).height(18.dp).background(Color(0xFFC8E6C9)))
            }
            if (n.children.isNotEmpty()) LinkedNotes(n.children, depth + 1)
        }
    }
}

// ---- the ayat with notes ---------------------------------------------------------------------

private data class NotedSurah(val number: Int, val name: String, val ayat: List<QuranAya>)

private fun hasNotes(a: QuranAya) = a.notes.isNotBlank() || a.linked.isNotEmpty() || a.pendingNotes.isNotEmpty()

/**
 * Every aya with notes of its own, notes linked to it, or a note waiting to be sent — in mushaf
 * order, under its surah. Built from the surahs saved on the phone, so it works offline; a surah
 * whose saved copy no longer matches the server's counts (notes added since) is fetched again.
 * A tap opens the surah at that aya.
 */
@Composable
private fun AyatWithNotes(
    baseUrl: String,
    surahs: List<com.knotes.quran.QuranSurahRow>,
    onOpen: (Int, Int) -> Unit,
) {
    val context = LocalContext.current
    val version by QuranStore.version.collectAsState()
    val pending by QuranStore.pending.collectAsState()
    var groups by remember { mutableStateOf<List<NotedSurah>?>(null) }
    var missing by remember { mutableStateOf(0) }
    var reading by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(surahs, version, pending) {
        withContext(Dispatchers.IO) {
            val waiting = pending.filter { it.kind == com.knotes.quran.QuranOp.NOTE }.map { it.surah }.toSet()
            val targets = surahs.filter { it.withNotes + it.linked > 0 || it.number in waiting }.sortedBy { it.number }
            val out = mutableListOf<NotedSurah>()
            var notSaved = 0
            targets.forEachIndexed { i, row ->
                if (groups == null) reading = (i + 1) to targets.size
                val cached = QuranStore.cachedSurah(context, row.number)
                val stale = cached == null ||
                    cached.ayat.count { it.notes.isNotBlank() } != row.withNotes ||
                    cached.ayat.sumOf { it.linked.size } != row.linked
                val s = (if (stale) QuranStore.fetchSurah(context, baseUrl, row.number) else null) ?: cached
                if (s == null) { notSaved++; return@forEachIndexed }
                val noted = s.ayat.filter(::hasNotes)
                if (noted.isNotEmpty()) out += NotedSurah(s.number, s.name, noted)
            }
            groups = out
            missing = notSaved
            reading = null
        }
    }

    val g = groups
    if (g == null) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator()
            reading?.let {
                Text(stringResource(R.string.quran_noted_reading, it.first, it.second),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp))
            }
        }
        return
    }
    Text(
        stringResource(R.string.quran_noted_summary, g.sumOf { it.ayat.size }, g.size),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
    )
    if (missing > 0) Banner(stringResource(R.string.quran_noted_missing, missing))
    if (g.isEmpty()) {
        Message(stringResource(R.string.quran_noted_none))
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
        g.forEach { s ->
            item(key = "s${s.number}") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${s.number} · ${pluralStringResource(R.plurals.quran_noted_ayat, s.ayat.size, s.ayat.size)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "سورة ${s.name}",
                        fontSize = 21.sp,
                        fontFamily = FontFamily.Serif,
                        color = GREEN,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Rtl),
                    )
                }
                HorizontalDivider()
            }
            items(s.ayat, key = { "a${s.number}:${it.number}" }) { a -> NotedAyaRow(s.number, a) { onOpen(s.number, a.number) } }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun NotedAyaRow(surah: Int, aya: QuranAya, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        val marks = buildList {
            add("$surah:${aya.number}")
            if (aya.bookmarked) add("★")
            if (aya.linked.isNotEmpty()) add(stringResource(R.string.quran_noted_linked, countNotes(aya.linked)))
            if (aya.pendingNotes.isNotEmpty()) add(stringResource(R.string.quran_waiting))
        }
        Text(marks.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = muted)
        Text(
            (aya.vocalized.ifBlank { aya.text }).trim() + "  ﴿${aya.number}﴾",
            fontSize = 19.sp,
            lineHeight = 34.sp,
            fontFamily = FontFamily.Serif,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Right,
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
            modifier = Modifier.fillMaxWidth(),
        )
        val note = (aya.notes.trim().ifEmpty { aya.pendingNotes.firstOrNull()?.trim().orEmpty() })
        if (note.isNotEmpty()) {
            Text(
                note,
                fontSize = 15.sp,
                lineHeight = 24.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Right,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        if (aya.linked.isNotEmpty()) {
            Text(
                aya.linked.joinToString("\n") { "↳ " + it.title.ifBlank { "#${it.id}" } },
                color = GREEN,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}
