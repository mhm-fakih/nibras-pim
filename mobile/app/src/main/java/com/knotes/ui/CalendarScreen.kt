package com.knotes.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.knotes.NoteFiles
import com.knotes.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.knotes.nibras.CalendarEvent
import com.knotes.nibras.CalendarViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.IsoFields
import java.util.Locale

// Display-only, so they follow the app language. Getters (not cached vals) so a language switch
// at runtime is picked up on the next composition.
private val DOW: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
private val DAY: DateTimeFormatter get() = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
private val MONTH: DateTimeFormatter get() = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())
/**
 * 12- or 24-hour clock for every time this page shows (Settings → Calendar; 12-hour by default).
 * Set by [CalendarScreen] on each composition, so a change in Settings shows on the next visit.
 */
private var use24h = false
private val HHMM: DateTimeFormatter
    get() = DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", Locale.getDefault())

/** The label on an hour line: "13:00" or "1 PM". */
private fun hourLabel(h: Int): String =
    if (use24h) "%02d:00".format(h) else LocalTime.of(h % 24, 0).format(DateTimeFormatter.ofPattern("h a", Locale.getDefault()))

private fun LocalTime.minutesOfDay() = hour * 60 + minute

/** Default end one slot after [start], clamped so it never wraps past midnight. */
private fun endTimeFor(start: LocalTime, slotMin: Int): LocalTime =
    start.plusMinutes(slotMin.toLong()).takeIf { it.isAfter(start) } ?: LocalTime.of(23, 59)

/** Minute-of-day → LocalTime, clamping to a valid time of day. */
private fun timeOfMin(m: Int): LocalTime {
    val c = m.coerceIn(0, 24 * 60)
    return if (c >= 24 * 60) LocalTime.of(23, 59) else LocalTime.of(c / 60, c % 60)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    startHour: Int,
    endHour: Int,
    baseUrl: String,
    username: String,
    miniCalendarVisible: Boolean = true,
    clock24h: Boolean = false,
    onHoursChange: (start: Int, end: Int) -> Unit = { _, _ -> },
) {
    use24h = clock24h
    val vm: CalendarViewModel = viewModel()
    val fetched by vm.fetched.collectAsState()
    val pending by vm.pending.collectAsState()
    val loading by vm.loading.collectAsState()
    val message by vm.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(baseUrl, username) { vm.load(baseUrl, username) }
    LaunchedEffect(message) {
        message?.let { if (it.isNotBlank()) snackbar.showSnackbar(it); vm.consumeMessage() }
    }

    var dayCount by rememberSaveable { mutableStateOf(3) }
    var slotMin by rememberSaveable { mutableStateOf(30) }
    val context = LocalContext.current
    var anchorEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    val anchor = LocalDate.ofEpochDay(anchorEpochDay)
    val days = (0 until dayCount).map { anchor.plusDays(it.toLong()) }

    var addFor by remember { mutableStateOf<Triple<LocalDate, LocalTime, LocalTime>?>(null) }
    // The day whose three dates and official occasions are shown in a dialog (tap a day header).
    var dayInfo by remember { mutableStateOf<LocalDate?>(null) }
    // Non-null while the edit dialog is open for an existing (already-synced) event.
    var editing by remember { mutableStateOf<CalendarEvent?>(null) }
    var batchOpen by rememberSaveable { mutableStateOf(false) }

    val events = fetched + pending

    // The header's extras (week strip, Shamsi/Hijri dates, official occasions) fold away from a
    // toggle beside them, remembered, so the grid can have that height back.
    val headerPrefs = remember { context.getSharedPreferences("knotes_calendar_ui", android.content.Context.MODE_PRIVATE) }
    var headerCollapsed by remember { mutableStateOf(headerPrefs.getBoolean("header_collapsed", false)) }
    fun setHeaderCollapsed(v: Boolean) {
        headerCollapsed = v
        headerPrefs.edit().putBoolean("header_collapsed", v).apply()
    }
    // Full screen: the app's rail, the mini player and the system bars give way to the calendar.
    val fullScreen by CalendarChrome.fullScreen.collectAsState()
    androidx.activity.compose.BackHandler(enabled = fullScreen) { CalendarChrome.fullScreen.value = false }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(fullScreen) {
        val window = (view.context as? android.app.Activity)?.window
        val ctl = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        if (fullScreen && ctl != null) {
            ctl.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose { ctl?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
    // Leaving the page leaves full screen too, so no other page opens without its rail.
    DisposableEffect(Unit) { onDispose { CalendarChrome.fullScreen.value = false } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (dayCount == 1) anchor.format(DAY) else stringResource(R.string.server_calendar_date_range, anchor.format(DAY), days.last().format(DAY))) },
                actions = {
                    IconButton(onClick = { CalendarChrome.fullScreen.value = !fullScreen }) {
                        Icon(
                            if (fullScreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = stringResource(
                                if (fullScreen) R.string.server_calendar_exit_full_screen else R.string.server_calendar_full_screen),
                        )
                    }
                    IconButton(onClick = { batchOpen = true }) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = stringResource(R.string.server_calendar_batch_title))
                    }
                    IconButton(onClick = {
                        val s = LocalTime.of(startHour, 0)
                        addFor = Triple(anchor, s, endTimeFor(s, slotMin))
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.server_calendar_add_entry))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Quick-jump strip: the last two ISO weeks; tap a day to jump the view there. Hidden when
            // the "Mini calendar" setting is off.
            if (miniCalendarVisible && !headerCollapsed) {
                MiniCalendar(anchor = anchor, events = events, onPick = { anchorEpochDay = it.toEpochDay() })
                HorizontalDivider()
            }
            // Slot size and the hours the grid shows — with the folding header, so they give their
            // height back to the grid when it is folded.
            if (!headerCollapsed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(stringResource(R.string.server_calendar_slot), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.width(6.dp))
                    listOf(15, 30, 60).forEach { m ->
                        SmallToggle(stringResource(R.string.server_calendar_minutes_short, m), selected = slotMin == m) { slotMin = m }
                        Spacer(Modifier.width(4.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    HourPicker(startHour, 0..23) { h -> onHoursChange(h, maxOf(endHour, h + 1)) }
                    Text("–", modifier = Modifier.padding(horizontal = 2.dp))
                    HourPicker(endHour, 1..24) { h -> onHoursChange(minOf(startHour, h - 1), h) }
                }
                HorizontalDivider()
            }

            // Date navigation + view / slot toggles.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                IconButton(onClick = { anchorEpochDay = anchor.minusDays(dayCount.toLong()).toEpochDay() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.server_calendar_previous))
                }
                TextButton(onClick = { anchorEpochDay = LocalDate.now().toEpochDay() }) { Text(stringResource(R.string.server_calendar_today)) }
                IconButton(onClick = { anchorEpochDay = anchor.plusDays(dayCount.toLong()).toEpochDay() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.server_calendar_next))
                }
                Spacer(Modifier.weight(1f))
                if (loading) {
                    Text(stringResource(R.string.server_loading), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                }
                FilterChip(selected = dayCount == 1, onClick = { dayCount = 1 }, label = { Text(stringResource(R.string.server_calendar_days_short, 1)) })
                Spacer(Modifier.width(4.dp))
                FilterChip(selected = dayCount == 3, onClick = { dayCount = 3 }, label = { Text(stringResource(R.string.server_calendar_days_short, 3)) })
            }
            // Day-of-week / date header, aligned with the grid columns — with each day's Shamsi and
            // Hijri dates, and the occasions of Iran's official calendar (tap for the full list).
            val official by com.knotes.calendar.IranCalendar.days.collectAsState()
            val hijriOffset = remember { com.knotes.prayer.PrayerSettingsStore(context).value.hijriOffsetDays }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                // The fold toggle sits in the corner above the hour labels, beside what it folds.
                Box(Modifier.width(TIME_COL), contentAlignment = Alignment.TopCenter) {
                    IconButton(onClick = { setHeaderCollapsed(!headerCollapsed) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (headerCollapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                            contentDescription = stringResource(
                                if (headerCollapsed) R.string.server_calendar_show_header else R.string.server_calendar_hide_header),
                        )
                    }
                }
                days.forEach { d ->
                    val isToday = d == LocalDate.now()
                    val off = official[d]
                    val holiday = off?.holiday == true || d.dayOfWeek == java.time.DayOfWeek.FRIDAY
                    val sh = com.knotes.calendar.Shamsi.of(d)
                    val hj = com.knotes.prayer.Hijri.fromGregorian(d.year, d.monthValue, d.dayOfMonth, hijriOffset)
                    Column(
                        modifier = Modifier.weight(1f).clickable { dayInfo = d },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(d.format(DOW), style = MaterialTheme.typography.labelSmall,
                            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(d.format(DAY), style = MaterialTheme.typography.labelMedium,
                            color = if (holiday) Color(0xFFD32F2F) else if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        if (!headerCollapsed) Text(
                            "${com.knotes.calendar.Shamsi.faDigits(sh.day)} ${sh.monthFa} · ${com.knotes.calendar.Shamsi.arDigits(hj.day)} ${hj.monthArabic}",
                            style = MaterialTheme.typography.labelSmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Rtl),
                            fontSize = 10.sp, maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!headerCollapsed) off?.occasions?.take(2)?.forEach { o ->
                            Text(
                                o.shown,
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Rtl),
                                fontSize = 10.sp, maxLines = 2, lineHeight = 12.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Right,
                                color = if (o.holiday) Color(0xFFD32F2F) else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            )
                        }
                        if (!headerCollapsed && (off?.occasions?.size ?: 0) > 2) {
                            Text("+${off!!.occasions.size - 2}", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            HorizontalDivider()

            CalendarGrid(
                days = days,
                events = events,
                startHour = startHour,
                endHour = endHour.coerceAtLeast(startHour + 1),
                slotMin = slotMin,
                onTapSlot = { date, time -> addFor = Triple(date, time, endTimeFor(time, slotMin)) },
                onSelectRange = { date, s, e -> addFor = Triple(date, s, e) },
                onTapEvent = { editing = it },
                onEventMoved = { event, date, start, end -> vm.update(event, date, start, end) },
                modifier = Modifier.weight(1f),
            )

        }
    }

    dayInfo?.let { d ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dayInfo = null },
            confirmButton = { TextButton(onClick = { dayInfo = null }) { Text("OK") } },
            text = {
                androidx.compose.foundation.layout.Box(Modifier.verticalScroll(rememberScrollState())) {
                    com.knotes.calendar.DayDetails(d, com.knotes.prayer.PrayerSettingsStore(context).value.hijriOffsetDays,
                        com.knotes.calendar.IranCalendar.days.value[d])
                }
            },
        )
    }

    addFor?.let { (date, start, end) ->
        AddEntryDialog(
            initialDate = date,
            initialStart = start,
            initialEnd = end,
            initialType = vm.lastType,
            onDismiss = { addFor = null },
            onSave = { type, d, s, e, summary, description ->
                vm.add(type, d, s, e, summary, description)
                addFor = null
            },
        )
    }

    if (batchOpen) {
        WeekBatchDialog(
            initialType = "P",
            onDismiss = { batchOpen = false },
            onAdd = { entries, type, from, weeks ->
                vm.addBatch(entries, type, from, weeks)
                batchOpen = false
            },
        )
    }

    editing?.let { ev ->
        AddEntryDialog(
            initialDate = ev.date,
            initialStart = ev.start,
            initialEnd = ev.end,
            initialType = ev.type,
            initialSummary = ev.summary,
            initialDescription = ev.description,
            isEditing = true,
            onDismiss = { editing = null },
            onSave = { _, d, s, e, summary, description ->
                vm.update(ev, d, s, e, summary, description)
                editing = null
            },
        )
    }
}

private val TIME_COL = 52.dp

/**
 * Quick-navigation calendar. Folded, it is the two-week strip (previous and current ISO week);
 * unfolded, a whole month with ‹ › to page through months. Each row is prefixed with its ISO week
 * number; a dot marks days that have events; tapping a day jumps the main view there.
 */
@Composable
private fun MiniCalendar(anchor: LocalDate, events: List<CalendarEvent>, onPick: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    val eventDays = remember(events) { events.map { it.date }.toSet() }
    var expanded by rememberSaveable { mutableStateOf(false) }
    // The month on show while unfolded; follows the main view's date until paged away from.
    var monthEpoch by rememberSaveable(anchor.year, anchor.monthValue) {
        mutableStateOf(anchor.withDayOfMonth(1).toEpochDay())
    }
    val month = LocalDate.ofEpochDay(monthEpoch)

    val weekStarts = if (expanded) {
        val first = month.minusDays((month.dayOfWeek.value - 1).toLong())
        val last = month.plusMonths(1).minusDays(1)
        generateSequence(first) { it.plusWeeks(1) }.takeWhile { !it.isAfter(last) }.toList()
    } else {
        val mondayThisWeek = today.minusDays((today.dayOfWeek.value - 1).toLong())
        listOf(mondayThisWeek.minusWeeks(1), mondayThisWeek)
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
        if (expanded) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = { monthEpoch = month.minusMonths(1).toEpochDay() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.server_calendar_previous))
                }
                Text(
                    month.format(MONTH),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { monthEpoch = month.plusMonths(1).toEpochDay() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.server_calendar_next))
                }
                IconButton(onClick = { expanded = false }) {
                    Icon(Icons.Filled.ExpandLess, stringResource(R.string.server_calendar_month_fold))
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(TIME_COL))
                DayOfWeek.entries.forEach { dow ->
                    Text(
                        dow.getDisplayName(JavaTextStyle.NARROW, Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        weekStarts.forEachIndexed { row, ws ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.server_calendar_week_short, ws.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(TIME_COL),
                )
                (0..6).forEach { i ->
                    val d = ws.plusDays(i.toLong())
                    MiniDayCell(
                        day = d,
                        selected = d == anchor,
                        isToday = d == today,
                        hasEvents = d in eventDays,
                        outside = expanded && d.month != month.month,
                        modifier = Modifier.weight(1f),
                        onClick = { onPick(d) },
                    )
                }
                // Folded: the unfold button sits at the end of the last row, out of the way.
                if (!expanded) {
                    if (row == weekStarts.lastIndex) {
                        IconButton(onClick = {
                            monthEpoch = anchor.withDayOfMonth(1).toEpochDay()
                            expanded = true
                        }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.ExpandMore, stringResource(R.string.server_calendar_month_unfold))
                        }
                    } else {
                        Spacer(Modifier.width(32.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniDayCell(
    day: LocalDate,
    selected: Boolean,
    isToday: Boolean,
    hasEvents: Boolean,
    modifier: Modifier,
    outside: Boolean = false,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Column(
        modifier = modifier
            .padding(1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            day.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = when {
                selected -> onPrimary
                isToday -> primary
                // A day of the next or previous month, filling out the month view's first/last row.
                outside -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(
                    when {
                        !hasEvents -> Color.Transparent
                        selected -> onPrimary
                        else -> primary
                    },
                ),
        )
    }
}

@Composable
private fun CalendarGrid(
    days: List<LocalDate>,
    events: List<CalendarEvent>,
    startHour: Int,
    endHour: Int,
    slotMin: Int,
    onTapSlot: (LocalDate, LocalTime) -> Unit,
    onSelectRange: (LocalDate, LocalTime, LocalTime) -> Unit,
    onTapEvent: (CalendarEvent) -> Unit,
    onEventMoved: (event: CalendarEvent, date: LocalDate, start: LocalTime, end: LocalTime) -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalHours = (endHour - startHour).coerceAtLeast(1)
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val hourLineColor = MaterialTheme.colorScheme.outline
    val primary = MaterialTheme.colorScheme.primary
    val nowColor = MaterialTheme.colorScheme.error

    // Long-press-and-drag selection state (which day, and the swept minute range).
    var selDay by remember { mutableStateOf<LocalDate?>(null) }
    var selAnchorMin by remember { mutableStateOf(0) }
    var selCurMin by remember { mutableStateOf(0) }

    // Current-time indicator: a thin line across today's column, advanced once a minute.
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(60_000L)
        }
    }

    // Fit the whole day when that leaves each hour enough room; otherwise hours keep a readable
    // height and the grid scrolls (a fitted 15-hour day made a 30-minute plan ~25dp tall).
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val hourHeight = maxOf(maxHeight / totalHours, MIN_HOUR_HEIGHT)
        val hourPx = with(LocalDensity.current) { hourHeight.toPx() }
        // Open on the current time (an hour before it) rather than at the top of the day.
        LaunchedEffect(hourPx, startHour) {
            val mins = LocalTime.now().let { it.hour * 60 + it.minute } - 60 - startHour * 60
            scroll.scrollTo((hourPx * mins / 60f).toInt().coerceAtLeast(0))
        }

        // Pixel y within a day column → snapped minute-of-day, clamped to the visible window.
        fun snap(y: Float): Int {
            val mins = startHour * 60 + (y / hourPx * 60f).toInt()
            return ((mins / slotMin) * slotMin).coerceIn(startHour * 60, endHour * 60)
        }

        Row(modifier = Modifier.fillMaxWidth().verticalScroll(scroll).height(hourHeight * totalHours)) {
            // Hour labels: one box per hour, label sitting on that hour's line.
            Column(modifier = Modifier.width(TIME_COL).fillMaxHeight()) {
                for (h in startHour until endHour) {
                    Box(modifier = Modifier.height(hourHeight).fillMaxWidth()) {
                        Text(
                            hourLabel(h),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.TopEnd).padding(end = 4.dp),
                        )
                    }
                }
            }
            days.forEach { day ->
                val dayEvents = events.filter { it.date == day }
                // Overlapping events side by side, so a long one can't hide a short one under it.
                val slots = remember(dayEvents) { com.knotes.nibras.CalendarLanes.layout(dayEvents) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .drawBehind {
                            val slotPx = hourPx * slotMin / 60f
                            var y = 0f
                            var i = 0
                            while (y <= size.height + 1) {
                                val isHour = (i * slotMin) % 60 == 0
                                drawLine(
                                    color = if (isHour) hourLineColor else lineColor,
                                    start = Offset(0f, y), end = Offset(size.width, y),
                                    strokeWidth = if (isHour) 1.5f else 1f,
                                )
                                y += slotPx; i++
                            }
                            drawLine(lineColor, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 1f)
                        }
                        // The "now" line + dot, drawn OVER the events (it used to vanish under one),
                        // only on today's column and within the window.
                        .drawWithContent {
                            drawContent()
                            if (day == LocalDate.now()) {
                                val nowMin = now.hour * 60 + now.minute
                                if (nowMin in (startHour * 60)..(endHour * 60)) {
                                    val ny = hourPx * (nowMin - startHour * 60) / 60f
                                    drawLine(
                                        color = nowColor,
                                        start = Offset(0f, ny), end = Offset(size.width, ny),
                                        strokeWidth = 2f,
                                    )
                                    drawCircle(nowColor, radius = 4f, center = Offset(0f, ny))
                                }
                            }
                        }
                        .pointerInput(day, slotMin, startHour, endHour, hourPx) {
                            detectTapGestures { pos ->
                                onTapSlot(day, timeOfMin(snap(pos.y)))
                            }
                        }
                        // Long-press then drag to sweep a multi-slot duration.
                        .pointerInput(day, slotMin, startHour, endHour, hourPx) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { pos ->
                                    val m = snap(pos.y)
                                    selDay = day; selAnchorMin = m; selCurMin = m
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    selCurMin = snap(change.position.y)
                                },
                                onDragEnd = {
                                    if (selDay == day) {
                                        val top = minOf(selAnchorMin, selCurMin)
                                        val bot = (maxOf(selAnchorMin, selCurMin) + slotMin).coerceAtMost(endHour * 60)
                                        onSelectRange(day, timeOfMin(top), timeOfMin(bot))
                                    }
                                    selDay = null
                                },
                                onDragCancel = { selDay = null },
                            )
                        },
                ) {
                    dayEvents.forEachIndexed { i, e ->
                        EventBlock(
                            e = e,
                            slot = slots[i],
                            startHour = startHour,
                            endHour = endHour,
                            slotMin = slotMin,
                            hourHeight = hourHeight,
                            hourPx = hourPx,
                            onTap = { onTapEvent(e) },
                            onCommit = { newStart, newEnd -> onEventMoved(e, day, newStart, newEnd) },
                        )
                    }

                    // Live selection rectangle, expanding as the finger drags.
                    if (selDay == day) {
                        val top = minOf(selAnchorMin, selCurMin)
                        val bot = (maxOf(selAnchorMin, selCurMin) + slotMin).coerceAtMost(endHour * 60)
                        val topDp = (hourHeight * ((top - startHour * 60) / 60f)).coerceAtLeast(0.dp)
                        val hDp = (hourHeight * ((bot - top) / 60f)).coerceAtLeast(2.dp)
                        Box(
                            modifier = Modifier
                                .offset(y = topDp)
                                .fillMaxWidth()
                                .height(hDp)
                                .padding(horizontal = 2.dp)
                                .background(primary.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                .border(1.dp, primary, RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${timeOfMin(top).format(HHMM)}–${timeOfMin(bot).format(HHMM)}",
                                // A time range reads left-to-right in every language.
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                color = primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Which edge (or the whole block) is being dragged. */
private enum class DragMode { RESIZE_START, RESIZE_END, MOVE }

/**
 * A calendar event on the grid. Tap opens it for editing; the thin strips at the very top/bottom
 * resize its start/end; long-press-and-drag the body moves it (kept within the same day/column —
 * matching the grid's own long-press-drag idiom for sweeping a new range). Both gestures show a
 * live snapped preview and only commit (via [onCommit]) on release.
 */
@Composable
private fun EventBlock(
    e: CalendarEvent,
    slot: com.knotes.nibras.CalendarLanes.Slot,
    startHour: Int,
    endHour: Int,
    slotMin: Int,
    hourHeight: androidx.compose.ui.unit.Dp,
    hourPx: Float,
    onTap: () -> Unit,
    onCommit: (start: LocalTime, end: LocalTime) -> Unit,
) {
    // Live preview while resizing/moving; null (the common case) just renders e's own times.
    var previewStartMin by remember(e) { mutableStateOf<Int?>(null) }
    var previewEndMin by remember(e) { mutableStateOf<Int?>(null) }
    var dragMode by remember { mutableStateOf<DragMode?>(null) }
    var dragMoved by remember { mutableStateOf(false) }

    fun beginDrag(mode: DragMode) {
        dragMode = mode
        dragMoved = false
        previewStartMin = e.start.minutesOfDay()
        previewEndMin = e.end.minutesOfDay()
    }

    fun applyDelta(deltaPx: Float) {
        val deltaMin = ((deltaPx / hourPx) * 60f).toInt().let { (it / slotMin) * slotMin }
        if (deltaMin == 0) return
        dragMoved = true
        val origStart = e.start.minutesOfDay()
        val origEnd = e.end.minutesOfDay()
        when (dragMode) {
            DragMode.RESIZE_START -> previewStartMin = (origStart + deltaMin)
                .coerceIn(startHour * 60, (previewEndMin ?: origEnd) - slotMin)
            DragMode.RESIZE_END -> previewEndMin = (origEnd + deltaMin)
                .coerceIn((previewStartMin ?: origStart) + slotMin, endHour * 60)
            DragMode.MOVE -> {
                val duration = origEnd - origStart
                val s = (origStart + deltaMin).coerceIn(startHour * 60, endHour * 60 - duration)
                previewStartMin = s
                previewEndMin = s + duration
            }
            null -> {}
        }
    }

    fun endDrag() {
        val moved = dragMoved
        val finalStart = previewStartMin
        val finalEnd = previewEndMin
        dragMode = null
        previewStartMin = null
        previewEndMin = null
        if (moved && finalStart != null && finalEnd != null) {
            onCommit(timeOfMin(finalStart), timeOfMin(finalEnd))
        }
    }

    fun cancelDrag() {
        dragMode = null
        previewStartMin = null
        previewEndMin = null
    }

    val startMin = previewStartMin ?: e.start.minutesOfDay()
    val endMin = previewEndMin ?: e.end.minutesOfDay()
    // Drawn inside the shown hours even when it falls outside them: an event after the end hour
    // used to sit below the grid, invisible, while its reminder still went off. Pinned to the top
    // or bottom edge instead; its label keeps the real time.
    val winStart = startHour * 60
    val winEnd = endHour * 60
    val shownStart = startMin.coerceIn(winStart, maxOf(winStart, winEnd - 30))
    val shownEnd = endMin.coerceIn(minOf(shownStart + 30, winEnd), winEnd)
    val top = (hourHeight * ((shownStart - winStart) / 60f)).coerceAtLeast(0.dp)
    val height = (hourHeight * ((shownEnd - shownStart) / 60f)).coerceAtLeast(14.dp)
    // Planner (P, from exportJsonP) → green; Journal (J) → light blue. A computed occurrence of a
    // recurring planner is drawn paler than a stored one: it has no record behind it yet, and the
    // difference matters — editing one creates a record, and offline it can't be edited at all.
    val container = when {
        e.type != "P" -> Color(0xFFB3E5FC)
        e.virtual -> Color(0xFFE4F3E5)
        else -> Color(0xFFC8E6C9)
    }
    val onContainer = if (e.type == "P") Color(0xFF1B5E20) else Color(0xFF01579B)
    // Let the summary wrap to as many lines as the block height can hold (~14dp per line).
    val maxLines = (height.value / 14f).toInt().coerceIn(1, 8)
    // A short block (a 30-minute plan when the whole day is fitted on screen is ~25dp) can't take
    // a normal line plus padding: the text was cut in half. One smaller line, centred, with no
    // vertical padding, fits it whole.
    val compact = height < 34.dp

    Box(
        modifier = Modifier
            .offset(y = top)
            // Its share of the day column: lane `slot.lane` of `slot.lanes` (from the start edge).
            .layout { measurable, constraints ->
                // Events stop short of the column's end edge: a free strip where the grid lines and
                // the "now" line always show, and an empty slot can still be tapped.
                val usable = (constraints.maxWidth - EVENT_GUTTER.roundToPx()).coerceAtLeast(constraints.maxWidth / 2)
                val laneW = usable / slot.lanes.coerceAtLeast(1)
                val placeable = measurable.measure(constraints.copy(minWidth = laneW, maxWidth = laneW))
                layout(constraints.maxWidth, placeable.height) {
                    placeable.placeRelative(laneW * slot.lane, 0)
                }
            }
            .height(height)
            .padding(horizontal = 2.dp, vertical = 1.dp)
            .background(container, RoundedCornerShape(4.dp))
            .pointerInput(e.type, e.id) {
                detectTapGestures(onTap = { onTap() })
            }
            .pointerInput(e.type, e.id, hourPx, slotMin, startHour, endHour) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { beginDrag(DragMode.MOVE) },
                    onDrag = { change, dragAmount -> change.consume(); applyDelta(dragAmount.y) },
                    onDragEnd = { endDrag() },
                    onDragCancel = { cancelDrag() },
                )
            }
            .padding(horizontal = 4.dp, vertical = if (compact) 0.dp else 1.dp),
        contentAlignment = if (compact) Alignment.CenterStart else Alignment.TopStart,
    ) {
        val base = MaterialTheme.typography.labelSmall
        Text(
            (if (e.seriesId.isNotBlank()) "⟳ " else "") +
                // The time stays one left-to-right unit (an RTL line showed "AM 9:00"); a short or
                // side-by-side block leaves it out — its place on the grid already says when, and
                // the narrow width is better spent on the summary.
                (if (compact || slot.lanes > 1) "" else "\u2066${timeOfMin(startMin).format(HHMM)}\u2069 ") +
                e.summary,
            // Not trimmed to the font size: Arabic letters reach well above and below it and were
            // clipped. A smaller size with its natural line height fits a 30-minute block.
            style = if (compact) base.copy(fontSize = 10.sp, lineHeight = 14.sp).withSummaryDirection(e.summary) else base.withSummaryDirection(e.summary),
            color = onContainer,
            maxLines = if (compact) 1 else maxLines,
            modifier = Modifier.fillMaxWidth(),
            overflow = TextOverflow.Ellipsis,
        )

        // Resize handles: a plain (no long-press needed) drag on these thin edge strips resizes
        // that edge instead of moving the whole event.
        val handleDragModifier: (DragMode) -> Modifier = { mode ->
            Modifier.pointerInput(e.type, e.id, hourPx, slotMin, startHour, endHour) {
                detectDragGestures(
                    onDragStart = { beginDrag(mode) },
                    onDrag = { change, dragAmount -> change.consume(); applyDelta(dragAmount.y) },
                    onDragEnd = { endDrag() },
                    onDragCancel = { cancelDrag() },
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(10.dp)
                .then(handleDragModifier(DragMode.RESIZE_START)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(10.dp)
                .then(handleDragModifier(DragMode.RESIZE_END)),
        )
    }
}

@Composable
private fun AddEntryDialog(
    initialDate: LocalDate,
    initialStart: LocalTime,
    initialEnd: LocalTime,
    initialType: String,
    initialSummary: String = "",
    initialDescription: String = "",
    isEditing: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (type: String, date: LocalDate, start: LocalTime, end: LocalTime, summary: String, description: String) -> Unit,
) {
    val context = LocalContext.current
    var type by remember { mutableStateOf(initialType) }
    var date by remember { mutableStateOf(initialDate) }
    var start by remember { mutableStateOf(initialStart) }
    var end by remember { mutableStateOf(initialEnd) }
    var summary by remember { mutableStateOf(initialSummary) }
    var description by remember { mutableStateOf(initialDescription) }
    val summaryFocus = remember { FocusRequester() }
    // Land in the summary field with the keyboard up as soon as the dialog appears.
    LaunchedEffect(Unit) { summaryFocus.requestFocus() }

    fun pickTime(initial: LocalTime, onPicked: (LocalTime) -> Unit) {
        TimePickerDialog(context, { _, h, m -> onPicked(LocalTime.of(h, m)) }, initial.hour, initial.minute, use24h).show()
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (isEditing) stringResource(R.string.server_calendar_edit_entry) else stringResource(R.string.server_calendar_new_entry), style = MaterialTheme.typography.titleLarge)

            // The type is locked once created — its id lives in a different server table per type
            // (Journal vs. Planner), so switching type mid-edit would push this id to the wrong one.
            if (isEditing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.server_calendar_type), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(64.dp))
                    Text(if (type == "P") stringResource(R.string.server_calendar_type_plan) else stringResource(R.string.server_calendar_type_journal), style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.server_calendar_type), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(64.dp))
                    FilterChip(selected = type == "J", onClick = { type = "J" }, label = { Text(stringResource(R.string.server_calendar_type_journal)) })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = type == "P", onClick = { type = "P" }, label = { Text(stringResource(R.string.server_calendar_type_plan)) })
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.server_calendar_date), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(64.dp))
                IconButton(onClick = { date = date.minusDays(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.server_calendar_previous_day)) }
                Text(date.format(DAY), style = MaterialTheme.typography.bodyLarge)
                IconButton(onClick = { date = date.plusDays(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.server_calendar_next_day)) }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.server_calendar_start), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(64.dp))
                TextButton(onClick = { pickTime(start) { start = it; if (!end.isAfter(it)) end = it.plusHours(1) } }) { Text(start.format(HHMM)) }
                Spacer(Modifier.width(16.dp))
                Text(stringResource(R.string.server_calendar_end), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { pickTime(end) { end = it } }) { Text(end.format(HHMM)) }
            }

            // Direction per line, from each line's first strong letter: Arabic lines right, English left.
            OutlinedTextField(
                value = summary,
                onValueChange = { summary = it },
                label = { Text(stringResource(R.string.server_calendar_summary)) },
                keyboardOptions = KeyboardOptions(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    textAlign = TextAlign.Start,
                    textDirection = TextDirection.Content,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(summaryFocus),
                minLines = 2,
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.server_calendar_description)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    textAlign = TextAlign.Start,
                    textDirection = TextDirection.Content,
                ),
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
            )

            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.server_cancel)) }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { onSave(type, date, start, end, summary, description) },
                    enabled = summary.isNotBlank() && end.isAfter(start),
                ) { Text(stringResource(R.string.server_save)) }
            }
        }
    }
}

/**
 * An Arabic (or other right-to-left) summary reads right-to-left and sits on the right, the time
 * first on that side. The time's Latin "AM/PM" would otherwise make the line left-to-right.
 */
private fun androidx.compose.ui.text.TextStyle.withSummaryDirection(summary: String) =
    if (com.knotes.util.Bidi.isRtlLine(summary) == true)
        copy(textDirection = TextDirection.Rtl, textAlign = androidx.compose.ui.text.style.TextAlign.Start)
    else this

/** The least height an hour gets on the grid: a 30-minute block (~26dp) then holds one compact line. */
private val MIN_HOUR_HEIGHT = 52.dp

/** Whether the calendar is shown full screen (read by the app shell to drop its rail and player). */
object CalendarChrome {
    val fullScreen = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/** The strip at the end of each day column that events leave free. */
private val EVENT_GUTTER = 14.dp

/** An hour as a chip that opens the list of [range]; 24 reads as midnight at the day's end. */
@Composable
private fun HourPicker(hour: Int, range: IntRange, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SmallToggle(hourLabel(hour), selected = false) { open = true }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            range.forEach { h ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(hourLabel(h)) },
                    onClick = { open = false; onPick(h) },
                )
            }
        }
    }
}

/** A compact outlined toggle for the calendar's settings row (Material chips were too wide to fit). */
@Composable
private fun SmallToggle(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    )
}
