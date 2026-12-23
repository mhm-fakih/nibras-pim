package com.nibras.pim.service;

import com.nibras.pim.domain.Capture;
import com.nibras.pim.domain.CaptureLink;
import com.nibras.pim.domain.Goal;
import com.nibras.pim.domain.Task;
import com.nibras.pim.repo.CaptureLinkRepository;
import com.nibras.pim.repo.CaptureRepository;
import com.nibras.pim.repo.GoalRepository;
import com.nibras.pim.repo.TaskRepository;
import com.nibras.pim.repo.WorkStatusRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * The "My work" board: what is expected of me now — open tasks by status column, in rows by goal,
 * with the inbox's captures beside them. Only work that is committed to, due, or recently active
 * shows; work that claims to be in progress but has gone quiet is listed for review instead of
 * crowding the board. The rules, and the data that shaped them, are in docs/dev/work-inbox.md.
 */
@Service
public class MyWorkService {

    public static final String INBOX = "inbox";
    public static final String NEXT = "next";
    public static final String DOING = "doing";
    public static final String WAITING = "waiting";
    public static final String DONE = "done";

    public static final int WIP_LIMIT = 3;
    /** Due within this many days, or overdue by at most this many, puts a task on the board. */
    static final int DUE_WINDOW_DAYS = 14;
    /** A card unchanged this long is marked stale. */
    static final int STALE_DAYS = 14;
    /** "Doing" untouched this long goes to review, not the board. */
    static final int DOING_QUIET_DAYS = 90;
    /** "Waiting" untouched this long goes to review. */
    static final int WAITING_QUIET_DAYS = 30;
    /** Created (or promoted from a capture) this recently: on the board as new. */
    static final int NEW_DAYS = 14;

    private static final Map<String, String> COLUMN_OF = Map.ofEntries(
            Map.entry("not-s", NEXT), Map.entry("ready", NEXT), Map.entry("Not-reported", NEXT),
            Map.entry("inp", DOING), Map.entry("al", DOING),
            Map.entry("Waiting", WAITING), Map.entry("pending", WAITING), Map.entry("Assigned", WAITING),
            Map.entry("done", DONE));

    /** The status a task gets when dropped in a column. */
    public static final Map<String, String> STATUS_FOR_COLUMN = Map.of(
            NEXT, "not-s", DOING, "inp", WAITING, "Waiting", DONE, "done");

    private final TaskRepository tasks;
    private final GoalRepository goals;
    private final CaptureRepository captures;
    private final CaptureLinkRepository links;
    private final WorkStatusRepository statuses;

    public MyWorkService(TaskRepository tasks, GoalRepository goals, CaptureRepository captures,
                         CaptureLinkRepository links, WorkStatusRepository statuses) {
        this.tasks = tasks;
        this.goals = goals;
        this.captures = captures;
        this.links = links;
        this.statuses = statuses;
    }

    public record Card(String kind, Long id, String title, String text, String column, Long goalId,
                       String statusCode, String statusName, Integer priority, boolean urgent, boolean starred,
                       LocalDateTime endDate, LocalDateTime lastUpdated, boolean stale, boolean overdue,
                       boolean dueToday, boolean fromCapture, List<String> why) {
    }

    public record Row(Long goalId, String title, String code, boolean starred, Integer priority,
                      boolean noNextTask, Map<String, List<Card>> cells) {
    }

    public record Warnings(int doing, int wipLimit, int goalsWithoutNext, int staleCards, int withoutGoal,
                           int rawCaptures, int longOverdue, int quietDoing, int quietWaiting) {
    }

    public record Board(List<Row> rows, List<Card> today, List<Card> review, Warnings warnings,
                        LocalDateTime generatedAt) {
    }

    @Transactional(readOnly = true)
    public Board board() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime endOfToday = LocalDate.now().plusDays(1).atStartOfDay();
        LocalDateTime dueUntil = now.plusDays(DUE_WINDOW_DAYS);
        LocalDateTime overdueFrom = now.minusDays(DUE_WINDOW_DAYS);
        LocalDateTime staleBefore = now.minusDays(STALE_DAYS);
        LocalDateTime newSince = now.minusDays(NEW_DAYS);

        List<Task> all = tasks.findAllForBoard();
        Map<Long, Goal> goalById = goals.findAllWithStatus().stream()
                .collect(Collectors.toMap(Goal::getId, g -> g, (a, b) -> a));
        Set<Long> starredGoals = goalById.values().stream()
                .filter(g -> Boolean.TRUE.equals(g.getBookmarked()) && !closed(CaptureService.code(g.getStatus())))
                .map(Goal::getId).collect(Collectors.toSet());
        Set<Long> fromCapture = links.findByModuleAndKindAndDateCreatedAfter(CaptureService.TASKS,
                        CaptureLink.CREATED, newSince).stream()
                .map(CaptureLink::getRecordId).collect(Collectors.toSet());

        // The next open task of each starred goal: lowest order number, then highest priority.
        Map<Long, Task> nextOfGoal = new HashMap<>();
        for (Task t : all) {
            if (t.getGoal() == null || !starredGoals.contains(t.getGoal().getId()) || !NEXT.equals(column(t))) {
                continue;
            }
            nextOfGoal.merge(t.getGoal().getId(), t, (a, b) -> nextOrder().compare(a, b) <= 0 ? a : b);
        }
        Set<Long> nextIds = nextOfGoal.values().stream().map(Task::getId).collect(Collectors.toSet());

        List<Card> onBoard = new ArrayList<>();
        List<Card> review = new ArrayList<>();
        int longOverdue = 0;
        int quietDoing = 0;
        int quietWaiting = 0;
        for (Task t : all) {
            String col = column(t);
            if (col == null) {
                continue;   // deferred, frozen, dismissed…: not current work
            }
            LocalDateTime touched = t.getLastUpdated() == null ? t.getDateCreated() : t.getLastUpdated();
            if (DONE.equals(col)) {
                LocalDateTime finished = t.getCompletedOn() != null ? t.getCompletedOn() : touched;
                if (finished != null && finished.isAfter(now.minusDays(7))) {
                    onBoard.add(card(t, col, List.of("done this week"), now, endOfToday, staleBefore, fromCapture));
                }
                continue;
            }
            LocalDateTime end = t.getEndDate();
            boolean starred = Boolean.TRUE.equals(t.getBookmarked());
            boolean urgent = Boolean.TRUE.equals(t.getUrgent());
            boolean dueSoon = end != null && end.isBefore(dueUntil) && !end.isBefore(overdueFrom);
            boolean longLate = end != null && end.isBefore(overdueFrom);
            boolean isNew = fromCapture.contains(t.getId())
                    || (t.getDateCreated() != null && t.getDateCreated().isAfter(newSince));

            List<String> why = new ArrayList<>();
            if (starred) why.add("starred");
            if (urgent) why.add("urgent");
            // "Overdue" only in TaskOverdue's sense (bookmarked, active status); other passed dates are "past due".
            if (dueSoon) why.add(TaskOverdue.is(t, now) ? "overdue" : end.isBefore(now) ? "past due" : "due soon");
            if (nextIds.contains(t.getId())) why.add("next for its goal");
            if (fromCapture.contains(t.getId())) why.add("from the inbox");
            else if (isNew) why.add("new");
            if (DOING.equals(col) && touched != null && touched.isAfter(now.minusDays(DOING_QUIET_DAYS))) {
                why.add("in progress");
            }
            if (WAITING.equals(col) && touched != null && touched.isAfter(now.minusDays(WAITING_QUIET_DAYS))) {
                why.add("waiting");
            }

            if (!why.isEmpty()) {
                onBoard.add(card(t, col, why, now, endOfToday, staleBefore, fromCapture));
                continue;
            }
            // Not on the board. Claimed work that went quiet, or long overdue, is listed for review.
            if (DOING.equals(col)) {
                quietDoing++;
                review.add(card(t, col, List.of("in progress, untouched " + DOING_QUIET_DAYS + "+ days"), now, endOfToday, staleBefore, fromCapture));
            } else if (WAITING.equals(col)) {
                quietWaiting++;
                review.add(card(t, col, List.of("waiting, untouched " + WAITING_QUIET_DAYS + "+ days"), now, endOfToday, staleBefore, fromCapture));
            } else if (longLate) {
                longOverdue++;
                review.add(card(t, col, List.of("past due " + DUE_WINDOW_DAYS + "+ days"), now, endOfToday, staleBefore, fromCapture));
            }
        }

        // Captures: raw ones in the No goal row's inbox, goal-linked ones in their goal's.
        List<Capture> raw = captures.findByStateInOrderByDateCreatedDesc(List.of(Capture.RAW));
        List<Capture> unsorted = captures.findByStateAndGoalIdIsNotNull(Capture.LINKED);
        List<Card> captureCards = new ArrayList<>();
        for (Capture c : raw) {
            captureCards.add(captureCard(c, null));
        }
        for (Capture c : unsorted) {
            captureCards.add(captureCard(c, c.getGoalId()));
        }

        // Rows: starred goals, and goals with a card; then No goal.
        Set<Long> rowGoals = new HashSet<>(starredGoals);
        onBoard.forEach(c -> { if (c.goalId() != null) rowGoals.add(c.goalId()); });
        captureCards.forEach(c -> { if (c.goalId() != null) rowGoals.add(c.goalId()); });
        Map<Long, Row> rows = new LinkedHashMap<>();
        rowGoals.stream()
                .map(goalById::get).filter(Objects::nonNull)
                .sorted(Comparator.comparing((Goal g) -> !starredGoals.contains(g.getId()))
                        .thenComparing(g -> -(g.getPriority() == null ? -1 : g.getPriority()))
                        .thenComparing(g -> String.valueOf(g.feedTitle()).toLowerCase()))
                .forEach(g -> rows.put(g.getId(), new Row(g.getId(), g.feedTitle(), g.getCode(),
                        starredGoals.contains(g.getId()), g.getPriority(),
                        starredGoals.contains(g.getId()) && !hasOpenTask(all, g.getId()), emptyCells())));
        Row noGoal = new Row(null, "No goal", null, false, null, false, emptyCells());
        for (Card c : onBoard) {
            Row r = c.goalId() != null && rows.containsKey(c.goalId()) ? rows.get(c.goalId()) : noGoal;
            r.cells().get(c.column()).add(c);
        }
        for (Card c : captureCards) {
            Row r = c.goalId() != null && rows.containsKey(c.goalId()) ? rows.get(c.goalId()) : noGoal;
            r.cells().get(INBOX).add(c);
        }
        Comparator<Card> order = Comparator.comparing((Card c) -> !c.overdue())
                .thenComparing(c -> !c.urgent())
                .thenComparing(c -> !c.starred())
                .thenComparing(c -> c.endDate() == null ? LocalDateTime.MAX : c.endDate())
                .thenComparing(c -> -(c.priority() == null ? -1 : c.priority()))
                .thenComparing(c -> c.lastUpdated() == null ? LocalDateTime.MIN : c.lastUpdated(), Comparator.reverseOrder());
        List<Row> rowList = new ArrayList<>(rows.values());
        rowList.add(noGoal);
        for (Row r : rowList) {
            r.cells().forEach((k, v) -> { if (!INBOX.equals(k)) v.sort(order); });
        }

        List<Card> today = onBoard.stream()
                .filter(c -> !DONE.equals(c.column()) && (c.dueToday() || c.overdue() || c.urgent() || DOING.equals(c.column())))
                .sorted(order).toList();
        review.sort(Comparator.comparing((Card c) -> c.lastUpdated() == null ? LocalDateTime.MIN : c.lastUpdated()).reversed());

        int doing = (int) onBoard.stream().filter(c -> DOING.equals(c.column())).count();
        int goalsWithoutNext = (int) rows.values().stream().filter(Row::noNextTask).count();
        int stale = (int) onBoard.stream().filter(c -> c.stale() && !DONE.equals(c.column())).count();
        int withoutGoal = (int) noGoal.cells().entrySet().stream()
                .filter(e -> !INBOX.equals(e.getKey()) && !DONE.equals(e.getKey()))
                .mapToLong(e -> e.getValue().size()).sum();
        Warnings w = new Warnings(doing, WIP_LIMIT, goalsWithoutNext, stale, withoutGoal, raw.size(),
                longOverdue, quietDoing, quietWaiting);
        return new Board(rowList, today, review, w, now);
    }

    /**
     * A card dropped somewhere else: a new column sets the task's status (done stamps its completion,
     * leaving done clears it), a new row its goal. {@code goalId} null with {@code setGoal} clears it.
     */
    @Transactional
    public void move(Long taskId, String column, boolean setGoal, Long goalId) {
        Task t = tasks.findById(taskId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "No task " + taskId + "."));
        if (column != null && !column.isBlank()) {
            String code = STATUS_FOR_COLUMN.get(column);
            if (code == null) {
                throw new ResponseStatusException(BAD_REQUEST, "No such column: " + column);
            }
            if (!column.equals(column(t))) {
                t.setStatus(statuses.findFirstByCode(code)
                        .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "No status " + code + ".")));
                if (DONE.equals(column)) {
                    t.setCompletedOn(LocalDateTime.now());
                } else {
                    t.setCompletedOn(null);
                }
            }
        }
        if (setGoal) {
            t.setGoal(goalId == null ? null
                    : goals.findById(goalId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "No goal " + goalId + ".")));
            t.inheritFromGoal();
        }
        tasks.saveAndFlush(t);
    }

    /** Put a quiet task aside (Deferred), off the board and out of review. */
    @Transactional
    public void defer(Long taskId) {
        Task t = tasks.findById(taskId).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "No task " + taskId + "."));
        statuses.findFirstByCode("def").ifPresent(t::setStatus);
        tasks.saveAndFlush(t);
    }

    // ---- helpers ---------------------------------------------------------------------------------

    /** The board column for a task's status; null when it isn't current work. */
    static String column(Task t) {
        String code = CaptureService.code(t.getStatus());
        if (t.getCompletedOn() != null && !"done".equals(code)) {
            return null == code || COLUMN_OF.containsKey(code) ? DONE : null;
        }
        if (code == null) {
            return NEXT;
        }
        return COLUMN_OF.get(code);
    }

    private static boolean closed(String code) {
        return code != null && (CaptureService.CLOSED.contains(code) || "def".equals(code) || "froz".equals(code));
    }

    private static boolean hasOpenTask(List<Task> all, Long goalId) {
        return all.stream().anyMatch(t -> t.getGoal() != null && goalId.equals(t.getGoal().getId())
                && column(t) != null && !DONE.equals(column(t)));
    }

    private static Comparator<Task> nextOrder() {
        return Comparator.comparing((Task t) -> t.getOrderNumber() == null ? Integer.MAX_VALUE : t.getOrderNumber())
                .thenComparing(t -> -(t.getPriority() == null ? -1 : t.getPriority()))
                .thenComparing(Task::getId);
    }

    private static Map<String, List<Card>> emptyCells() {
        Map<String, List<Card>> m = new LinkedHashMap<>();
        for (String c : List.of(INBOX, NEXT, DOING, WAITING, DONE)) {
            m.put(c, new ArrayList<>());
        }
        return m;
    }

    private static Card card(Task t, String col, List<String> why, LocalDateTime now, LocalDateTime endOfToday,
                             LocalDateTime staleBefore, Set<Long> fromCapture) {
        LocalDateTime end = t.getEndDate();
        LocalDateTime touched = t.getLastUpdated() == null ? t.getDateCreated() : t.getLastUpdated();
        boolean open = !DONE.equals(col);
        return new Card("task", t.getId(), t.feedTitle(), null, col,
                t.getGoal() == null ? null : t.getGoal().getId(),
                CaptureService.code(t.getStatus()), t.getStatus() == null ? null : t.getStatus().getName(),
                t.getPriority(), Boolean.TRUE.equals(t.getUrgent()), Boolean.TRUE.equals(t.getBookmarked()),
                end, touched, open && touched != null && touched.isBefore(staleBefore),
                open && TaskOverdue.is(t, now),
                open && end != null && !end.isBefore(endOfToday.minusDays(1)) && end.isBefore(endOfToday),
                fromCapture.contains(t.getId()), why);
    }

    private static Card captureCard(Capture c, Long goalId) {
        return new Card("capture", c.getId(), c.feedTitle(), c.getText(), INBOX, goalId, c.getState(), null,
                null, false, false, null, c.getLastUpdated(), false, false, false, false, List.of());
    }
}
