package com.nibras.pim.service;

import com.nibras.pim.domain.Capture;
import com.nibras.pim.domain.CaptureLink;
import com.nibras.pim.domain.Goal;
import com.nibras.pim.domain.Task;
import com.nibras.pim.domain.lookup.WorkStatus;
import com.nibras.pim.repo.CaptureLinkRepository;
import com.nibras.pim.repo.CaptureRepository;
import com.nibras.pim.repo.GoalRepository;
import com.nibras.pim.repo.TaskRepository;
import com.nibras.pim.repo.WorkStatusRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * The work inbox: free text kept verbatim as captures, then triaged — linked to an existing task or
 * goal, promoted to a new one, split, parked or dropped. Nothing here deletes anything. See
 * docs/dev/work-inbox.md.
 */
@Service
public class CaptureService {

    public static final String TASKS = "tasks";
    public static final String GOALS = "goals";

    /** Statuses of a task or goal that is no longer work: never suggested. */
    static final Set<String> CLOSED = Set.of("done", "dismissed", "abon", "conv-wrt");

    /** {@code >CODE}, {@code >g12}, {@code >t34}: a pointer to an existing goal or task. */
    private static final Pattern HINT = Pattern.compile("(?<!\\S)>([\\p{L}\\p{N}_.\\-]+)");
    private static final Pattern ID_HINT = Pattern.compile("(?i)([tg])(\\d+)");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final CaptureRepository captures;
    private final CaptureLinkRepository links;
    private final TaskRepository tasks;
    private final GoalRepository goals;
    private final WorkStatusRepository statuses;
    private final BatchEntryService batch;
    private final ObjectProvider<SearchIndexService> searchIndex;
    private final JdbcTemplate jdbc;

    public CaptureService(CaptureRepository captures, CaptureLinkRepository links, TaskRepository tasks,
                          GoalRepository goals, WorkStatusRepository statuses, BatchEntryService batch,
                          ObjectProvider<SearchIndexService> searchIndex, JdbcTemplate jdbc) {
        this.captures = captures;
        this.links = links;
        this.tasks = tasks;
        this.goals = goals;
        this.statuses = statuses;
        this.batch = batch;
        this.searchIndex = searchIndex;
        this.jdbc = jdbc;
    }

    // ---- views -----------------------------------------------------------------------------------

    /** A task or goal as the inbox shows it. */
    public record Ref(String module, Long id, String title, String status, double score, boolean hinted) {
    }

    public record LinkView(String module, Long recordId, String kind, String title) {
    }

    public record CaptureView(Long id, String text, String source, String sourceRef, String state, Long goalId, String goalTitle,
                              Long parentId, String createdBy, LocalDateTime dateCreated,
                              LocalDateTime lastUpdated, List<Ref> suggestions, List<LinkView> links) {
    }

    // ---- capture ---------------------------------------------------------------------------------

    /** One capture, or (perLine) one per non-blank line. */
    @Transactional
    public List<CaptureView> create(String text, String source, boolean perLine) {
        return create(text, source, perLine, null);
    }

    /**
     * As above; a {@code sourceRef} (the sender's own id for the capture — the phone sends one)
     * makes a resend return the capture already made rather than a second copy. Implies one
     * capture, never one per line.
     */
    @Transactional
    public List<CaptureView> create(String text, String source, boolean perLine, String sourceRef) {
        if (text == null || text.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "Nothing to capture.");
        }
        if (sourceRef != null && !sourceRef.isBlank() && source != null && !source.isBlank()) {
            String ref = sourceRef.strip();
            Capture c = captures.findFirstBySourceAndSourceRef(source, ref).orElse(null);
            if (c == null) {
                c = newCapture(text.strip(), source, null);
                c.setSourceRef(ref);
                c = captures.saveAndFlush(c);
            }
            return views(List.of(c), true);
        }
        List<String> parts = perLine
                ? text.lines().map(String::strip).filter(l -> !l.isEmpty()).toList()
                : List.of(text.strip());
        List<Capture> made = new ArrayList<>();
        for (String p : parts) {
            made.add(newCapture(p, source, null));
        }
        return views(made, true);
    }

    private Capture newCapture(String text, String source, Long parentId) {
        Capture c = new Capture();
        c.setText(text.replace("\r\n", "\n"));
        c.setSource(source == null || source.isBlank() ? "web" : source);
        c.setState(Capture.RAW);
        c.setParentId(parentId);
        c.setCreatedBy(currentUser());
        return captures.saveAndFlush(c);
    }

    @Transactional(readOnly = true)
    public List<CaptureView> list(Collection<String> states) {
        return views(captures.findByStateInOrderByDateCreatedDesc(states), true);
    }

    @Transactional(readOnly = true)
    public CaptureView get(Long id) {
        return views(List.of(load(id)), true).get(0);
    }

    // ---- triage ----------------------------------------------------------------------------------

    /**
     * Attach a capture to an existing record. A task gets the text appended to its notes, under a
     * dated heading (so it shows as updated); a goal gets it as an unsorted card in its board row.
     */
    @Transactional
    public CaptureView link(Long id, String module, Long recordId) {
        Capture c = load(id);
        // A repeat (the phone resending an action whose answer it never got) must not add the
        // text to the task's notes twice.
        if (links.existsByCaptureIdAndModuleAndRecordIdAndKind(id, module, recordId, CaptureLink.LINKED)) {
            throw new ResponseStatusException(CONFLICT, "Already linked to that record.");
        }
        if (TASKS.equals(module)) {
            Task t = tasks.findById(recordId).orElseThrow(() -> notFound("task", recordId));
            String before = t.getNotes() == null ? "" : t.getNotes().stripTrailing();
            String entry = "### Capture " + c.getDateCreated().format(STAMP) + "\n\n" + c.getText().strip();
            t.setNotes(before.isEmpty() ? entry : before + "\n\n" + entry);
            tasks.saveAndFlush(t);
            c.setState(Capture.LINKED);
            c.setGoalId(null);
        } else if (GOALS.equals(module)) {
            goals.findById(recordId).orElseThrow(() -> notFound("goal", recordId));
            c.setState(Capture.LINKED);
            c.setGoalId(recordId);
        } else {
            throw new ResponseStatusException(BAD_REQUEST, "Can only link to a task or a goal.");
        }
        addLink(c.getId(), module, recordId, CaptureLink.LINKED);
        return views(List.of(captures.saveAndFlush(c)), false).get(0);
    }

    /**
     * Make a new task or goal of a capture. The title is {@code title} if given, else the
     * capture's first line; either way it is read as an "add many" line, so {@code #type ?status
     * @context p2 ! (date )date} in it apply. The whole capture becomes the description.
     * {@code goalId} (a task's goal) falls back to the goal the capture was linked to, then to a
     * {@code >goal} hint; {@code statusCode} (a board column) wins over a {@code ?status} hint, and
     * a task with neither starts as "Needs action".
     */
    @Transactional
    public CaptureView promote(Long id, String module, String title, Long goalId, String statusCode) {
        Capture c = load(id);
        if (links.existsByCaptureIdAndKind(id, CaptureLink.CREATED)) {
            throw new ResponseStatusException(CONFLICT, "A record was already made from this capture.");
        }
        if (!TASKS.equals(module) && !GOALS.equals(module)) {
            throw new ResponseStatusException(BAD_REQUEST, "Can only promote to a task or a goal.");
        }
        String line = stripHints(title != null && !title.isBlank() ? title : firstLine(c.getText()));
        if (line.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "The capture has no words to make a title of.");
        }
        BatchEntryService.Created made = batch.createIn(module, line);
        String body = stripHints(c.getText()).strip();
        if (TASKS.equals(module)) {
            Task t = tasks.findById(made.id()).orElseThrow();
            if (!body.equals(made.title())) {
                t.setDescription(body);
            }
            Long goal = goalId != null ? goalId : c.getGoalId() != null ? c.getGoalId() : hintedGoal(c.getText());
            if (goal != null) {
                t.setGoal(goals.findById(goal).orElseThrow(() -> notFound("goal", goal)));
                t.inheritFromGoal();
            }
            if (statusCode != null && !statusCode.isBlank()) {
                t.setStatus(status(statusCode));
            } else if (t.getStatus() == null) {
                statuses.findFirstByCode("not-s").ifPresent(t::setStatus);
            }
            if (t.getStatus() != null && "done".equals(t.getStatus().getCode()) && t.getCompletedOn() == null) {
                t.setCompletedOn(LocalDateTime.now());
            }
            t = tasks.saveAndFlush(t);
            reindex(TASKS, t.getId(), t.feedTitle(), t.feedDescription());
        } else {
            Goal g = goals.findById(made.id()).orElseThrow();
            if (!body.equals(made.title())) {
                g.setDescription(body);
            }
            if (statusCode != null && !statusCode.isBlank()) {
                g.setStatus(status(statusCode));
            }
            g = goals.saveAndFlush(g);
            reindex(GOALS, g.getId(), g.feedTitle(), g.feedDescription());
        }
        c.setState(Capture.PROMOTED);
        c.setGoalId(null);
        addLink(c.getId(), module, made.id(), CaptureLink.CREATED);
        return views(List.of(captures.saveAndFlush(c)), false).get(0);
    }

    /** One capture becomes several; the original stays, marked split. */
    @Transactional
    public List<CaptureView> split(Long id, List<String> parts) {
        Capture c = load(id);
        List<String> clean = parts == null ? List.of()
                : parts.stream().map(p -> p == null ? "" : p.strip()).filter(p -> !p.isEmpty()).toList();
        if (clean.size() < 2) {
            throw new ResponseStatusException(BAD_REQUEST, "Split into at least two parts.");
        }
        List<Capture> made = new ArrayList<>();
        for (String p : clean) {
            Capture n = newCapture(p, "split", c.getId());
            n.setGoalId(c.getGoalId());
            if (c.getGoalId() != null) {
                n.setState(Capture.LINKED);
            }
            made.add(captures.saveAndFlush(n));
        }
        c.setState(Capture.SPLIT);
        captures.saveAndFlush(c);
        return views(made, true);
    }

    /** Park, drop, or bring back to the inbox (raw). */
    @Transactional
    public CaptureView setState(Long id, String state) {
        Capture c = load(id);
        if (!Set.of(Capture.PARKED, Capture.DROPPED, Capture.RAW).contains(state)) {
            throw new ResponseStatusException(BAD_REQUEST, "State must be parked, dropped or raw.");
        }
        c.setState(state);
        if (Capture.RAW.equals(state)) {
            c.setGoalId(null);
        }
        return views(List.of(captures.saveAndFlush(c)), true).get(0);
    }

    /** Edit a capture's text (before it is triaged, or to correct it). */
    @Transactional
    public CaptureView edit(Long id, String text) {
        if (text == null || text.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "A capture can't be empty — drop it instead.");
        }
        Capture c = load(id);
        c.setText(text.replace("\r\n", "\n").strip());
        return views(List.of(captures.saveAndFlush(c)), true).get(0);
    }

    // ---- finding tasks and goals ------------------------------------------------------------------

    /** Open tasks and goals matching {@code q}: {@code t12}/{@code g12}/a goal code, else full text. */
    @Transactional(readOnly = true)
    public List<Ref> lookup(String q, int limit) {
        if (q == null || q.isBlank()) {
            return List.of();
        }
        Map<String, Ref> out = new LinkedHashMap<>();
        for (Ref r : resolveHints(">" + q.strip())) {
            out.put(r.module() + r.id(), r);
        }
        for (Ref r : similar(q, limit * 2, Set.of(TASKS, GOALS))) {
            out.putIfAbsent(r.module() + r.id(), r);
        }
        // Short words fall under FULLTEXT's minimum length: a plain title match covers them.
        jdbc.query("""
                        select module, record_id, title from search_doc
                        where module in ('tasks','goals') and title like concat('%', ?, '%')
                        order by updated_at desc limit ?
                        """,
                rs -> {
                    String key = rs.getString(1) + rs.getLong(2);
                    out.putIfAbsent(key, new Ref(rs.getString(1), rs.getLong(2), rs.getString(3), null, 0, false));
                }, q.strip(), limit * 2);
        return withStatus(new ArrayList<>(out.values())).stream()
                .filter(r -> r.status() == null || !CLOSED.contains(r.status()))
                .limit(limit)
                .toList();
    }

    /** Up to 3 tasks and 3 goals like the capture, its hinted records first. */
    List<Ref> suggestions(Capture c) {
        List<Ref> out = new ArrayList<>(resolveHints(c.getText()));
        Set<String> seen = new LinkedHashSet<>();
        out.forEach(r -> seen.add(r.module() + r.id()));
        String q = stripHints(c.getText());
        if (q.length() > 600) {
            q = q.substring(0, 600);
        }
        List<Ref> found = withStatus(similar(q, 30, Set.of(TASKS, GOALS)));
        int t = 0;
        int g = 0;
        for (Ref r : found) {
            if (r.status() != null && CLOSED.contains(r.status()) || !seen.add(r.module() + r.id())) {
                continue;
            }
            if (TASKS.equals(r.module()) && t < 3) {
                out.add(r);
                t++;
            } else if (GOALS.equals(r.module()) && g < 3) {
                out.add(r);
                g++;
            }
        }
        return out;
    }

    private List<Ref> similar(String q, int limit, Set<String> modules) {
        if (q == null || q.isBlank()) {
            return List.of();
        }
        String in = String.join(",", modules.stream().map(m -> "'" + m + "'").toList());
        return jdbc.query("""
                        select module, record_id, title, match(title, body) against (? in natural language mode) score
                        from search_doc
                        where module in (%s) and match(title, body) against (? in natural language mode)
                        order by score desc limit ?
                        """.formatted(in),
                (rs, i) -> new Ref(rs.getString(1), rs.getLong(2), rs.getString(3), null, rs.getDouble(4), false),
                q, q, limit);
    }

    /** The records named by {@code >…} hints in the text. */
    List<Ref> resolveHints(String text) {
        List<Ref> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        Matcher m = HINT.matcher(text);
        while (m.find()) {
            String h = m.group(1);
            Matcher id = ID_HINT.matcher(h);
            if (id.matches()) {
                long n = Long.parseLong(id.group(2));
                if (id.group(1).equalsIgnoreCase("t")) {
                    tasks.findById(n).ifPresent(t -> out.add(new Ref(TASKS, t.getId(), t.feedTitle(), code(t.getStatus()), 1, true)));
                } else {
                    goals.findById(n).ifPresent(g -> out.add(new Ref(GOALS, g.getId(), g.feedTitle(), code(g.getStatus()), 1, true)));
                }
                continue;
            }
            goals.findFirstByCodeIgnoreCase(h)
                    .ifPresent(g -> out.add(new Ref(GOALS, g.getId(), g.feedTitle(), code(g.getStatus()), 1, true)));
        }
        return out;
    }

    private Long hintedGoal(String text) {
        return resolveHints(text).stream().filter(r -> GOALS.equals(r.module())).map(Ref::id).findFirst().orElse(null);
    }

    static String stripHints(String text) {
        return text == null ? "" : HINT.matcher(text).replaceAll("").replaceAll("[ \\t]{2,}", " ").strip();
    }

    private static String firstLine(String text) {
        for (String l : text.split("\n")) {
            if (!l.isBlank()) {
                String s = l.strip();
                return s.length() > 200 ? s.substring(0, 200) : s;
            }
        }
        return "";
    }

    /** The refs with their current status code (from the tables; search_doc has none). */
    private List<Ref> withStatus(List<Ref> refs) {
        Map<Long, String> taskStatus = new HashMap<>();
        Map<Long, String> goalStatus = new HashMap<>();
        List<Long> tIds = refs.stream().filter(r -> TASKS.equals(r.module())).map(Ref::id).toList();
        List<Long> gIds = refs.stream().filter(r -> GOALS.equals(r.module())).map(Ref::id).toList();
        tasks.findAllById(tIds).forEach(t -> taskStatus.put(t.getId(), code(t.getStatus())));
        goals.findAllById(gIds).forEach(g -> goalStatus.put(g.getId(), code(g.getStatus())));
        List<Ref> out = new ArrayList<>();
        for (Ref r : refs) {
            Map<Long, String> m = TASKS.equals(r.module()) ? taskStatus : goalStatus;
            if (!m.containsKey(r.id())) {
                continue;   // deleted since it was indexed
            }
            out.add(new Ref(r.module(), r.id(), r.title(), m.get(r.id()), r.score(), r.hinted()));
        }
        return out;
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private List<CaptureView> views(List<Capture> list, boolean withSuggestions) {
        Map<Long, List<CaptureLink>> byCapture = new HashMap<>();
        if (!list.isEmpty()) {
            links.findByCaptureIdIn(list.stream().map(Capture::getId).toList())
                    .forEach(l -> byCapture.computeIfAbsent(l.getCaptureId(), k -> new ArrayList<>()).add(l));
        }
        Map<Long, String> goalTitles = new HashMap<>();
        goals.findAllById(list.stream().map(Capture::getGoalId).filter(java.util.Objects::nonNull).distinct().toList())
                .forEach(g -> goalTitles.put(g.getId(), g.feedTitle()));
        List<CaptureView> out = new ArrayList<>();
        for (Capture c : list) {
            List<LinkView> lv = byCapture.getOrDefault(c.getId(), List.of()).stream()
                    .map(l -> new LinkView(l.getModule(), l.getRecordId(), l.getKind(), title(l.getModule(), l.getRecordId())))
                    .toList();
            List<Ref> sugg = withSuggestions && Capture.RAW.equals(c.getState()) ? suggestions(c) : List.of();
            out.add(new CaptureView(c.getId(), c.getText(), c.getSource(), c.getSourceRef(), c.getState(), c.getGoalId(),
                    goalTitles.get(c.getGoalId()), c.getParentId(), c.getCreatedBy(), c.getDateCreated(),
                    c.getLastUpdated(), sugg, lv));
        }
        return out;
    }

    private String title(String module, Long id) {
        if (TASKS.equals(module)) {
            return tasks.findById(id).map(Task::feedTitle).orElse("(deleted task)");
        }
        if (GOALS.equals(module)) {
            return goals.findById(id).map(Goal::feedTitle).orElse("(deleted goal)");
        }
        return null;
    }

    private void addLink(Long captureId, String module, Long recordId, String kind) {
        CaptureLink l = new CaptureLink();
        l.setCaptureId(captureId);
        l.setModule(module);
        l.setRecordId(recordId);
        l.setKind(kind);
        links.save(l);
    }

    private WorkStatus status(String code) {
        return statuses.findFirstByCode(code)
                .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "No such status: " + code));
    }

    private void reindex(String module, Long id, String title, String body) {
        SearchIndexService si = searchIndex.getIfAvailable();
        if (si != null) {
            si.upsert(module, id, title, body);
        }
    }

    private Capture load(Long id) {
        return captures.findById(id).orElseThrow(() -> notFound("capture", id));
    }

    private static ResponseStatusException notFound(String what, Long id) {
        return new ResponseStatusException(NOT_FOUND, "No " + what + " " + id + ".");
    }

    static String code(WorkStatus s) {
        return s == null ? null : s.getCode();
    }

    private static String currentUser() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a == null ? null : a.getName();
    }
}
