package com.knotes.ui

import com.knotes.util.submitOnEnterCombo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.knotes.NoteFiles
import com.knotes.R
import com.knotes.StarAction
import com.knotes.nibras.BookmarkSync
import com.knotes.nibras.ConnState
import com.knotes.nibras.NIBRAS_TYPES
import com.knotes.nibras.NibrasRecord
import com.knotes.nibras.RecordOrdering
import com.knotes.nibras.htmlToPlain
import com.knotes.nibras.NibrasViewModel
import com.knotes.nibras.RESOURCES_CODE
import com.knotes.util.Bidi
import com.knotes.util.Clauses
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Content for one Nibras type (no rail — the persistent [AppRail] sits beside it). Records are
 * grouped bookmarked → unread → read on a single page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NibrasContent(
    vm: NibrasViewModel,
    code: String,
    baseUrl: String,
    username: String,
    folders: RecordFolders,
    fulltextScale: Float,
    starAction: StarAction,
    onPlayMedia: (File) -> Unit,
) {
    val conn by vm.conn.collectAsState()
    val records by vm.records.collectAsState()
    val loading by vm.loading.collectAsState()
    val readSet by vm.store.read.collectAsState()
    val localBookmarks by vm.store.bookmarked.collectAsState()
    val unbookmarkedSet by vm.store.unbookmarked.collectAsState()
    // In backend mode the star no longer writes the local set, so grouping by it would freeze a
    // "★ Bookmarked" section the user can no longer change. One list instead.
    val backendMode = starAction == StarAction.BACKEND_UNBOOKMARK
    val bookmarkedSet = if (backendMode) emptySet() else localBookmarks
    val completedSet by vm.store.completed.collectAsState()
    val message by vm.message.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val recordNotes by vm.store.recordNotes.collectAsState()
    val pendingNotes by vm.store.pendingNotes.collectAsState()
    val pendingHighlights by vm.store.pendingHighlights.collectAsState()

    val snackbar = remember { SnackbarHostState() }
    var query by rememberSaveable(code) { mutableStateOf("") }
    var expandedKey by rememberSaveable(code) { mutableStateOf<String?>(null) }
    // Scroll position, kept across navigation by the parent SaveableStateHolder.
    val listState = rememberLazyListState()
    // Resource-type group headers the user has collapsed (by type label).
    val collapsedGroups = rememberSaveable(
        code,
        saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() }),
    ) { mutableStateListOf<String>() }

    LaunchedEffect(code) { vm.openType(baseUrl, code, username) }
    LaunchedEffect(message) {
        message?.let {
            if (it.isNotBlank()) snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    val label = NIBRAS_TYPES.firstOrNull { it.code == code }?.labelRes?.takeIf { it != 0 }
        ?.let { stringResource(it) } ?: code

    val filtered = records.filter { r ->
        query.isBlank() ||
            r.summary.contains(query, true) ||
            r.description.contains(query, true) ||
            r.meta.contains(query, true)
    }
    // Two groups only: bookmarked and the rest. Read state no longer regroups records, so
    // reading one doesn't make it jump out of view.
    // Group and sort by the fields the cards show (type, context, status, priority, department)
    // or the summary A→Z; chosen from the top bar and remembered per page.
    val appContext = LocalContext.current.applicationContext
    var order by remember(code) { mutableStateOf(RecordOrdering.load(appContext, code)) }
    val fields = RecordOrdering.availableFields(records)
    val groupField = order.groupBy?.takeIf { it in fields }
    val bookmarked = RecordOrdering.sorted(filtered.filter { it.key in bookmarkedSet }, order.sortBy)
    val others = RecordOrdering.sorted(filtered.filter { it.key !in bookmarkedSet }, order.sortBy)
    val groups = groupField?.let { RecordOrdering.grouped(others, it) }

    // Group labels (for the collapse-all / expand-all control), in display order.
    val groupLabels = groups?.map { it.first }.orEmpty()

    // Map each visible record to its LazyColumn item index, mirroring the list built below, so we
    // can scroll to a record by key.
    val recordIndex: Map<String, Int> = buildMap {
        var idx = 0
        if (bookmarked.isNotEmpty()) {
            idx++ // "★ Bookmarked" header
            bookmarked.forEach { put(it.key, idx); idx++ }
        }
        if (others.isNotEmpty()) {
            if (groups != null) {
                groups.forEach { (g, recs) ->
                    idx++ // group header
                    if (g !in collapsedGroups) recs.forEach { put(it.key, idx); idx++ }
                }
            } else {
                idx++ // "Unbookmarked" header
                others.forEach { put(it.key, idx); idx++ }
            }
        }
    }

    // When a record is newly opened, scroll it into view: collapsing the previously-open (possibly
    // long) article shifts the layout and can push the just-clicked record off-screen. The first
    // pass is skipped so a restored scroll position / open record (e.g. returning to the page) sticks.
    var skipFirstExpandScroll by remember { mutableStateOf(true) }
    LaunchedEffect(expandedKey) {
        val key = expandedKey
        if (skipFirstExpandScroll) {
            skipFirstExpandScroll = false
            return@LaunchedEffect
        }
        if (key != null) recordIndex[key]?.let { listState.animateScrollToItem(it) }
    }

    val rowContent: @Composable (NibrasRecord) -> Unit = { record ->
        NibrasRow(
            record = record,
            isRead = record.key in readSet,
            isBookmarked = record.key in bookmarkedSet,
            starAction = starAction,
            isPendingUnbookmark = record.key in unbookmarkedSet,
            isExpanded = record.key == expandedKey,
            isCompleted = record.key in completedSet,
            queuedNotes = recordNotes[record.key].orEmpty(),
            onToggleExpand = {
                if (record.key == expandedKey) expandedKey = null
                else { expandedKey = record.key; vm.setRead(record, true) }
            },
            onToggleBookmark = {
                if (backendMode) vm.toggleBackendBookmark(baseUrl, record) else vm.toggleBookmark(record)
            },
            onToggleComplete = { vm.toggleComplete(baseUrl, record) },
            onMarkUnread = { vm.setRead(record, false) },
            onAddNote = { note -> vm.addNote(baseUrl, record, note) },
            folders = folders,
            textScale = fulltextScale,
            onPlayMedia = onPlayMedia,
            highlightContent = if (code == RESOURCES_CODE) {
                { ResourcesHighlighter(vm, record, baseUrl, fulltextScale) }
            } else null,
        )
        HorizontalDivider()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                // One line, cut short when long, so the sort and collapse buttons always keep their place.
                title = {
                    Text(
                        pluralStringResource(R.plurals.server_browser_title_cards, records.size, label, records.size),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    RecordOrderMenu(order, fields, canSortByUpdated = records.any { it.lastUpdated.isNotBlank() }) {
                        order = it
                        collapsedGroups.clear()
                        RecordOrdering.save(appContext, code, it)
                    }
                    if (groupLabels.isNotEmpty()) {
                        val allCollapsed = groupLabels.all { it in collapsedGroups }
                        IconButton(onClick = {
                            if (allCollapsed) collapsedGroups.clear()
                            else { collapsedGroups.clear(); collapsedGroups.addAll(groupLabels) }
                        }) {
                            Icon(
                                if (allCollapsed) Icons.Filled.UnfoldMore else Icons.Filled.UnfoldLess,
                                contentDescription = if (allCollapsed) stringResource(R.string.server_browser_expand_all) else stringResource(R.string.server_browser_collapse_all),
                            )
                        }
                    }
                    StatusDot(conn)
                    IconButton(onClick = { vm.connect(baseUrl, username) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.server_refresh))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.server_browser_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            )
            if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            HorizontalDivider()
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Bottom padding: room for the two jump buttons floating over the list's corner,
                // so the last record's actions can scroll clear of them instead of under them.
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 120.dp),
                ) {
                    if (bookmarked.isNotEmpty()) {
                        item { SectionHeader(stringResource(R.string.server_browser_section_bookmarked), bookmarked.size) }
                        items(bookmarked, key = { it.key }) { rowContent(it) }
                    }
                    if (others.isNotEmpty()) {
                        if (groups != null) {
                            // Split the unbookmarked records into one collapsible section per group
                            // (resource type / task context / month) instead of a flat list.
                            groups.forEach { (g, recs) ->
                                val collapsed = g in collapsedGroups
                                item(key = "h:$g") {
                                    CollapsibleSectionHeader(g, recs.size, collapsed) {
                                        if (collapsed) collapsedGroups.remove(g) else collapsedGroups.add(g)
                                    }
                                }
                                if (!collapsed) {
                                    items(recs, key = { it.key }) { rowContent(it) }
                                }
                            }
                        } else {
                            item {
                                SectionHeader(
                                    if (backendMode) stringResource(R.string.server_browser_section_bookmarked_in_nibras) else stringResource(R.string.server_browser_section_unbookmarked),
                                    others.size,
                                )
                            }
                            items(others, key = { it.key }) { rowContent(it) }
                        }
                    }
                }
                // Jump to the open record's title / end of its full text (or the whole page when
                // nothing is expanded) — handy in long articles.
                ScrollJumpButtons(listState, expandedKey, Modifier.align(Alignment.BottomEnd))
            }
            NibrasStatusBar(conn, syncing, pendingNotes.size, pendingHighlights.size)
        }
    }
}

/**
 * Floating jump controls. With a record open they scroll to that record's title (up) and to the end
 * of its full text (down); with nothing open they jump to the top/bottom of the whole page. Only
 * shown when the list can actually scroll.
 */
@Composable
private fun ScrollJumpButtons(listState: LazyListState, expandedKey: String?, modifier: Modifier = Modifier) {
    if (!listState.canScrollForward && !listState.canScrollBackward) return
    val scope = rememberCoroutineScope()

    // The open record's currently-laid-out item, if it's within the visible window.
    fun activeItem() = expandedKey?.let { key ->
        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    }

    Column(
        modifier = modifier.padding(end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SmallFloatingActionButton(
            onClick = {
                scope.launch {
                    val item = activeItem()
                    if (item != null) listState.animateScrollToItem(item.index)
                    else listState.animateScrollToItem(0)
                }
            },
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.server_browser_move_to_top))
        }
        SmallFloatingActionButton(
            onClick = {
                scope.launch {
                    val item = activeItem()
                    if (item != null) {
                        // Align the record's bottom with the viewport bottom.
                        val info = listState.layoutInfo
                        val viewport = info.viewportEndOffset - info.viewportStartOffset
                        val offset = (item.size - viewport).coerceAtLeast(0)
                        listState.animateScrollToItem(item.index, offset)
                    } else {
                        val last = listState.layoutInfo.totalItemsCount - 1
                        if (last >= 0) listState.animateScrollToItem(last, scrollOffset = 100_000)
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.server_browser_move_to_bottom))
        }
    }
}

@Composable
private fun NibrasStatusBar(conn: ConnState, syncing: Boolean, queuedNotes: Int, queuedHighlights: Int) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(conn)
            Text(
                when (conn) {
                    ConnState.Online -> stringResource(R.string.server_conn_online)
                    ConnState.Offline -> stringResource(R.string.server_conn_offline)
                    ConnState.Connecting -> stringResource(R.string.server_conn_connecting)
                    ConnState.Unknown -> "—"
                },
                style = MaterialTheme.typography.labelMedium,
            )
            if (syncing) {
                Spacer(Modifier.width(10.dp))
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.server_syncing), style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.weight(1f))
            Text(
                "✎ $queuedNotes   ★ $queuedHighlights",
                style = MaterialTheme.typography.labelMedium,
                color = if (queuedNotes + queuedHighlights > 0) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionHeader(label: String, count: Int) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Text(
            "$label · $count",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * A prominent, full-width tappable group header: a coloured bar with a chevron, the group label, and
 * a count badge. Tapping anywhere toggles the group open/closed.
 */
@Composable
private fun CollapsibleSectionHeader(label: String, count: Int, collapsed: Boolean, onToggle: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                contentDescription = if (collapsed) stringResource(R.string.server_browser_expand) else stringResource(R.string.server_browser_collapse),
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label.ifBlank { "—" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(10.dp)) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun StatusDot(conn: ConnState) {
    val color = when (conn) {
        ConnState.Online -> Color(0xFF2E7D32)
        ConnState.Offline -> Color(0xFFC62828)
        ConnState.Connecting -> MaterialTheme.colorScheme.tertiary
        ConnState.Unknown -> MaterialTheme.colorScheme.outline
    }
    Surface(color = color, shape = CircleShape, modifier = Modifier.padding(end = 4.dp).size(10.dp)) {}
}

/** Types whose records get a reading-length bar (long-form text). */
private val READING_TYPES = setOf("R", "N", "W")

/** Rough characters per page, used for the reading-bar length and colour thresholds. */
private const val READING_CHARS_PER_PAGE = 1_800

/** Char count that fills the reading bar — roughly a 10-page read. */
private const val READING_FULL_CHARS = 18_000f

@Composable
private fun NibrasRow(
    record: NibrasRecord,
    isRead: Boolean,
    isBookmarked: Boolean,
    starAction: StarAction,
    /** Backend mode only: the un-bookmark is recorded and the row is waiting for the sync to drop it. */
    isPendingUnbookmark: Boolean,
    isExpanded: Boolean,
    isCompleted: Boolean,
    queuedNotes: List<String>,
    onToggleExpand: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleComplete: () -> Unit,
    onMarkUnread: () -> Unit,
    onAddNote: (String) -> Unit,
    folders: RecordFolders,
    textScale: Float,
    onPlayMedia: (File) -> Unit,
    highlightContent: (@Composable () -> Unit)?,
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    // The record's files as they are on THIS phone (see recordFiles), re-read whenever the card is
    // recomposed for a different record or opened/closed — not the server's stale files_list.
    val files = remember(record, folders, isExpanded) { recordFiles(folders, record) }
    // Direction per LINE (each paragraph from its first strong letter, aligned to its own start):
    // an Arabic title over an English description, or the reverse, each reads on its own side.
    val align = TextAlign.Start
    // Scale the record's body text (title + description) by the font-size setting.
    val body = MaterialTheme.typography.bodyMedium
    val bodyScaled = body.copy(
        textDirection = TextDirection.Content,
        fontSize = body.fontSize * textScale,
        lineHeight = body.fontSize * textScale * 1.4f,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Lighter tint for the opened record panel; a retired row is tinted instead, so it
            // reads as on-its-way-out without disappearing before the user can change their mind.
            .background(
                when {
                    isPendingUnbookmark -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.30f)
                    isExpanded -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                    else -> Color.Transparent
                },
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        if (isPendingUnbookmark) {
            Text(
                text = stringResource(R.string.server_browser_unbookmarked_banner),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onToggleExpand() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Two readings of the same glyph (see StarAction). In backend mode the star is filled
            // by default because it states a fact — this record IS bookmarked in Nibras, which is
            // why it is here — and an emptied star means "un-bookmarked, waiting for the sync".
            val backendStar = starAction == StarAction.BACKEND_UNBOOKMARK
            val filled = BookmarkSync.starFilled(starAction, isBookmarked, isPendingUnbookmark)
            IconButton(onClick = onToggleBookmark, modifier = Modifier.size(48.dp)) {
                Icon(
                    if (filled) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = when {
                        !backendStar -> stringResource(R.string.server_browser_bookmark)
                        isPendingUnbookmark -> stringResource(R.string.server_browser_unbookmarked_tap_undo)
                        else -> stringResource(R.string.server_browser_unbookmark_in_nibras)
                    },
                    tint = when {
                        isPendingUnbookmark -> MaterialTheme.colorScheme.error
                        filled -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outline
                    },
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            // "Complete" checkbox stacked above the record id.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Checkbox(
                    checked = isCompleted,
                    onCheckedChange = { onToggleComplete() },
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = record.id,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Comment icon when the record has a (queued) note.
            if (queuedNotes.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.AutoMirrored.Filled.Comment,
                    contentDescription = stringResource(R.string.server_browser_has_note),
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            // Attachment icon when the record has files.
            if (files.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Filled.AttachFile,
                    contentDescription = stringResource(R.string.server_browser_has_files),
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(6.dp))
            // Title takes the full remaining width; its metadata sits underneath it.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.line().ifBlank { stringResource(R.string.server_browser_no_summary) },
                    style = bodyScaled,
                    fontWeight = if (isRead) FontWeight.Normal else FontWeight.Bold,
                    textDecoration = if (isCompleted) TextDecoration.LineThrough else null,
                    maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = align,
                    modifier = Modifier.fillMaxWidth(),
                )
                val typeTag = if (record.resourceType.isNotBlank()) "#${record.resourceType}" else ""
                val metaLine = listOf(typeTag, record.textDate, record.meta, record.context)
                    .filter { it.isNotBlank() }.joinToString("  ·  ")
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = align,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Reading-length bar (Resources/Notes/Writings), spanning the whole row: a full line ≈ a
        // 10-page read.
        if (record.type in READING_TYPES) {
            val chars = record.description.length + record.fulltext.length
            if (chars > 0) {
                val fraction = (chars / READING_FULL_CHARS).coerceIn(0.02f, 1f)
                // Longer reads warn by colour: >15 pages orange, >20 pages red.
                val barColor = when {
                    chars > 20 * READING_CHARS_PER_PAGE -> Color(0xFFD32F2F)
                    chars > 15 * READING_CHARS_PER_PAGE -> Color(0xFFF57C00)
                    else -> MaterialTheme.colorScheme.primary
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(2.dp)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(3.dp)
                            .background(barColor, RoundedCornerShape(2.dp)),
                    )
                }
            }
        }

        if (isExpanded) {
            Spacer(Modifier.size(6.dp))
            if (record.description.isNotBlank()) {
                // Decode server HTML (entities + <br/>) and split into paragraphs so we can put
                // generous space between them for comfortable long-form reading.
                val paragraphs = remember(record.id, record.description) {
                    htmlToPlain(record.description).split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }
                }
                Column(
                    // A little side padding so long-form text isn't flush to the screen edge
                    // (noticeable on a wide e-reader; harmless on a phone).
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    paragraphs.forEach { para ->
                        Text(para, style = bodyScaled, textAlign = align, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (files.isNotEmpty()) {
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.server_browser_files_count, files.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                files.forEach { fname ->
                    Spacer(Modifier.height(4.dp))
                    // Each file in its own light, rounded box (icon + name) so multi-line filenames
                    // in a long list stay visually separate and easy to scan.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .clickable {
                                openRecordFile(context, folders, record, fname, onPlayMedia)
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(fname, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                }
            }

            highlightContent?.invoke()

            Spacer(Modifier.size(6.dp))
            NoteAdder(onAddNote)

            // Notes the user has added to this record, shown directly under the add-note field.
            if (queuedNotes.isNotEmpty()) {
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.server_browser_notes_count, queuedNotes.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                queuedNotes.forEach { note ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.Comment,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp).padding(top = 2.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            note,
                            style = MaterialTheme.typography.bodyMedium.copy(

                            ),

                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onMarkUnread) { Text(stringResource(R.string.server_browser_mark_unread)) }
                // The record's own folder (the phone's synced copy of repository 1), in the default
                // file manager — the same resolution the file list above uses (recordDir).
                TextButton(onClick = { openFolder(context, recordDir(folders, record)) }) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.server_browser_open_folder))
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.server_more)) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.server_browser_mark_unread)) }, onClick = { menuOpen = false; onMarkUnread() })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.server_browser_open_folder)) },
                            leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                            onClick = { menuOpen = false; openFolder(context, recordDir(folders, record)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteAdder(onAddNote: (String) -> Unit) {
    var note by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.Bottom) {
        // A compact bordered field (much less vertical padding than an OutlinedTextField).
        Box(
            modifier = Modifier
                .weight(1f)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            BasicTextField(
                value = note,
                onValueChange = { note = it },
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    // Flip to right-to-left automatically when Arabic is typed (like the home field).

                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().submitOnEnterCombo(note.isNotBlank()) { onAddNote(note.trim()); note = "" },
                decorationBox = { inner ->
                    if (note.isEmpty()) {
                        Text(
                            stringResource(R.string.server_browser_add_note_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    inner()
                },
            )
        }
        Spacer(Modifier.width(8.dp))
        IconButton(
            onClick = { if (note.isNotBlank()) { onAddNote(note.trim()); note = "" } },
            enabled = note.isNotBlank(),
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.server_browser_send_note))
        }
    }
}

/** Resources full text rendered as tappable sentences; tapping highlights (bold) + queues a sync. */
@Composable
private fun ResourcesHighlighter(vm: NibrasViewModel, record: NibrasRecord, baseUrl: String, fulltextScale: Float) {
    val highlighted by vm.store.highlighted.collectAsState()
    // The full text flows as one block, exactly like the original; sentences are character ranges
    // within it so a tap can highlight just the tapped sentence (a text highlight that wraps with
    // the lines, not a rectangular box).
    val plain = remember(record.id, record.fulltext) { htmlToPlain(record.fulltext) }
    // A tap highlights a whole sentence — same boundaries as the web client and the note reader.
    val sentences = remember(plain) { Clauses.sentenceSpans(plain) }
    // Highlights saved while taps were clause-sized are keyed by the CLAUSE text, which no sentence
    // key matches. Still painted, so a record already worked through doesn't come back looking
    // untouched; a tap on their sentence folds them into one sentence highlight.
    val legacyClauses = remember(plain) { Clauses.clauseSpans(plain) }
    if (sentences.isEmpty()) return
    val base = MaterialTheme.typography.bodyMedium
    // The Resources font size from Settings, times the reading panes' zoom slider.
    val scale = fulltextScale * ReadingZoom.factor
    val fullStyle = base.copy(
        fontSize = base.fontSize * scale,
        // Roomier line spacing (1.6×) for comfortable long-form reading.
        lineHeight = base.fontSize * scale * 1.6f,
    )
    val highlightColor = MaterialTheme.colorScheme.tertiaryContainer

    val annotated = remember(plain, sentences, legacyClauses, highlighted, record.id, highlightColor) {
        val style = SpanStyle(background = highlightColor, fontWeight = FontWeight.Bold)
        buildAnnotatedString {
            append(plain)
            // Direction decided per line from its first strong letter, and justified — a mostly
            // English article quoting one Arabic line used to flip the whole body.
            Bidi.lines(plain, fallbackRtl = record.isRtl).forEach {
                addStyle(Bidi.paragraphStyle(it.rtl), it.start, it.end)
            }
            sentences.forEach { s ->
                if (vm.store.highlightKey(record.id, s.text) in highlighted) {
                    addStyle(style, s.start, s.end)
                }
            }
            legacyClauses.forEach { s ->
                if (vm.store.highlightKey(record.id, s.text) in highlighted) {
                    addStyle(style, s.start, s.end)
                }
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }

    Spacer(Modifier.size(8.dp))
    HorizontalDivider()
    Spacer(Modifier.size(6.dp))
    Text(stringResource(R.string.server_browser_fulltext_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    ReadingZoom.Slider(Modifier.padding(horizontal = 12.dp))
    Text(
        text = annotated,
        style = fullStyle,
        onTextLayout = { layout = it },
        modifier = Modifier
            .fillMaxWidth()
            // Side padding (before pointerInput so tap coordinates still match the text layout).
            .padding(horizontal = 12.dp)
            .pointerInput(sentences, legacyClauses) {
                detectTapGestures { pos ->
                    val lr = layout ?: return@detectTapGestures
                    val offset = lr.getOffsetForPosition(pos)
                    val hit = sentences.firstOrNull { offset in it.start until it.end }
                        ?: sentences.minByOrNull { minOf(abs(offset - it.start), abs(offset - (it.end - 1))) }
                        ?: return@detectTapGestures
                    // Older clause highlights overlapping this sentence are folded into it (or
                    // cleared with it), never left behind as a second, overlapping highlight.
                    val older = legacyClauses.filter { it.start < hit.end && it.end > hit.start }.map { it.text }
                    vm.toggleSentence(baseUrl, record, hit.text, older)
                }
            },
    )
    Spacer(Modifier.size(8.dp))
}

