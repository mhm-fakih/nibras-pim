package com.knotes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.knotes.R
import com.knotes.nibras.PushCenter
import com.knotes.nibras.WorkCapture
import com.knotes.nibras.WorkInbox
import com.knotes.nibras.WorkRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private enum class InboxTab { INBOX, GOALS, PARKED }

/**
 * The web's Work inbox on the phone: captures waiting to be sorted, the ones filed under a goal,
 * and the parked ones. Readable with no server — the last list is kept on the phone — and every
 * action (capture, link to a suggestion, make a task, park, drop) works offline too: it shows at
 * once and goes to the server when it can ([WorkInbox], drained by [PushCenter]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkInboxScreen(baseUrl: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<List<WorkCapture>?>(null) }
    var offlineSince by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(InboxTab.INBOX) }
    var draft by rememberSaveable { mutableStateOf("") }
    var confirmLink by remember { mutableStateOf<Pair<WorkCapture, WorkRef>?>(null) }
    var reload by remember { mutableStateOf(0) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val ops by WorkInbox.pending.collectAsState()
    val sentOps by WorkInbox.sent.collectAsState()
    val tick by com.knotes.nibras.ServerRefresh.tick.collectAsState()

    // Actions sent in the background (the connection came back): fetch the list afresh.
    LaunchedEffect(sentOps.size) { if (sentOps.isNotEmpty()) reload++ }

    LaunchedEffect(baseUrl, tick, reload) {
        WorkInbox.seed(context)
        val cached = withContext(Dispatchers.IO) { WorkInbox.cached(context) }
        if (cached != null && saved == null) saved = cached
        if (baseUrl.isBlank()) {
            if (saved == null) saved = emptyList()
            return@LaunchedEffect
        }
        // Send what was done offline first, so the fresh list already reflects it.
        withContext(Dispatchers.IO) { PushCenter.drainNow(context) }
        val fresh = withContext(Dispatchers.IO) { WorkInbox.refresh(context, baseUrl) }
        if (fresh != null) {
            saved = fresh; offlineSince = null; error = null
        } else if (cached != null) {
            offlineSince = WorkInbox.savedAt(context)
        } else {
            saved = emptyList()
            error = context.getString(R.string.server_unreachable_nothing_saved)
        }
    }

    // Send at once, then fetch afresh (the reload effect drains before it fetches).
    fun act(block: () -> Unit) {
        block()
        reload++
    }

    val all = WorkInbox.view(saved.orEmpty(), sentOps + ops)
    val inbox = all.filter { it.state == WorkInbox.RAW }
    val goals = all.filter { it.state == WorkInbox.LINKED && it.goalId != null }
    val parked = all.filter { it.state == WorkInbox.PARKED }
    val shown = when (tab) {
        InboxTab.INBOX -> inbox
        InboxTab.GOALS -> goals.sortedBy { it.goalTitle ?: "" }
        InboxTab.PARKED -> parked
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.work_inbox_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ops.isNotEmpty()) {
                Text(
                    stringResource(R.string.work_inbox_unsent, ops.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            IconButton(onClick = { reload++ }) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.work_inbox_refresh))
            }
        }
        offlineSince?.let {
            Text(
                stringResource(R.string.work_inbox_offline, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.work_inbox_capture_hint)) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                maxLines = 5,
            )
            IconButton(
                enabled = draft.isNotBlank(),
                onClick = {
                    val t = draft
                    draft = ""
                    act { WorkInbox.create(context, t) }
                    tab = InboxTab.INBOX
                    // The new capture goes on top; show it rather than keep the old scroll.
                    scope.launch { listState.scrollToItem(0) }
                },
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.work_inbox_capture))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(tab == InboxTab.INBOX, { tab = InboxTab.INBOX },
                label = { Text(stringResource(R.string.work_inbox_tab_inbox, inbox.size)) })
            FilterChip(tab == InboxTab.GOALS, { tab = InboxTab.GOALS },
                label = { Text(stringResource(R.string.work_inbox_tab_goals, goals.size)) })
            FilterChip(tab == InboxTab.PARKED, { tab = InboxTab.PARKED },
                label = { Text(stringResource(R.string.work_inbox_tab_parked, parked.size)) })
        }

        if (saved == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
        }
        if (shown.isEmpty() && error == null) {
            Text(
                stringResource(R.string.work_inbox_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(shown, key = { it.id }) { c ->
                CaptureCard(
                    c = c,
                    onLink = { ref -> confirmLink = c to ref },
                    onTask = { act { WorkInbox.promote(context, c) } },
                    onPark = { act { WorkInbox.setState(context, c, WorkInbox.PARKED) } },
                    onInbox = { act { WorkInbox.setState(context, c, WorkInbox.RAW) } },
                    onDrop = { act { WorkInbox.setState(context, c, WorkInbox.DROPPED) } },
                )
            }
        }
    }

    confirmLink?.let { (c, ref) ->
        AlertDialog(
            onDismissRequest = { confirmLink = null },
            title = {
                Text(stringResource(if (ref.module == "goals") R.string.work_inbox_link_goal else R.string.work_inbox_link_task))
            },
            text = {
                Text(
                    ref.title,
                    style = TextStyle(textDirection = TextDirection.Content),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLink = null
                    scope.launch { act { WorkInbox.link(context, c, ref) } }
                }) { Text(stringResource(R.string.work_inbox_link)) }
            },
            dismissButton = { TextButton(onClick = { confirmLink = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptureCard(
    c: WorkCapture,
    onLink: (WorkRef) -> Unit,
    onTask: () -> Unit,
    onPark: () -> Unit,
    onInbox: () -> Unit,
    onDrop: () -> Unit,
) {
    var expanded by rememberSaveable(c.id) { mutableStateOf(false) }
    // An Arabic capture is laid out right to left as a whole — its date line, suggestions and
    // buttons too, not just its text.
    val rtl = remember(c.text) { com.knotes.util.Bidi.isRtlLine(c.text) == true }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides
            if (rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
    ) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 2.dp)) {
            Text(
                c.text,
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
            )
            val meta = buildList {
                if (c.dateCreated.length >= 10) add(c.dateCreated.take(10))
                add(if (c.source == "note") stringResource(R.string.work_inbox_from_note) else c.source ?: "web")
                c.goalTitle?.let { add("◎ $it") }
                if (c.pending) add(stringResource(R.string.work_inbox_waiting))
            }
            Text(
                meta.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = if (c.pending) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (c.state == WorkInbox.RAW && c.suggestions.isNotEmpty() && c.id > 0) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    c.suggestions.take(4).forEach { ref ->
                        AssistChip(
                            onClick = { onLink(ref) },
                            label = {
                                Text(
                                    (if (ref.module == "goals") "◎ " else "☐ ") + ref.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                                )
                            },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                if (c.state == WorkInbox.RAW || c.state == WorkInbox.LINKED) {
                    TextButton(onClick = onTask) { Text(stringResource(R.string.work_inbox_make_task)) }
                }
                if (c.state == WorkInbox.PARKED || c.state == WorkInbox.LINKED) {
                    TextButton(onClick = onInbox) { Text(stringResource(R.string.work_inbox_to_inbox)) }
                } else {
                    TextButton(onClick = onPark) { Text(stringResource(R.string.work_inbox_park)) }
                }
                TextButton(onClick = onDrop) { Text(stringResource(R.string.work_inbox_drop)) }
            }
        }
    }
}
}
