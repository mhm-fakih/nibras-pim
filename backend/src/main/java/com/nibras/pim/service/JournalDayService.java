package com.nibras.pim.service;

import com.nibras.pim.domain.Journal;
import com.nibras.pim.repo.JournalRepository;
import com.nibras.pim.repo.JournalTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nibras.pim.domain.lookup.JournalType;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;

/**
 * Enforces "one and only one summary-of-the-day journal" (type {@code smm}) per calendar day, and
 * keeps its repo-1 folder symlinks in sync. Triggered by clicking a day in the mini-calendar.
 */
@Service
public class JournalDayService {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    /** Type code (and name) of the day's board journal that Quick board appends to. */
    public static final String BOARD = "board";

    private final JournalRepository journals;
    private final JournalTypeRepository journalTypes;
    private final RepositoryService repos;
    private final LookupAdminService lookups;
    private final JournalService journalService;

    public JournalDayService(JournalRepository journals, JournalTypeRepository journalTypes,
                             RepositoryService repos, LookupAdminService lookups, JournalService journalService) {
        this.journals = journals;
        this.journalTypes = journalTypes;
        this.repos = repos;
        this.lookups = lookups;
        this.journalService = journalService;
    }

    public record BoardAppend(Long id, String summary, boolean created, boolean typeCreated) {
    }

    /**
     * Quick board: add {@code text} to the day's {@code board} journal, under a {@code [HH:mm]}
     * stamp. The entry is created on the first jot of the day, and the type itself the first time
     * ever, so the form works on a fresh database. Later jots go below the earlier ones, one blank
     * line apart, so the entry reads as the day's log in order.
     */
    @Transactional
    public BoardAppend appendToBoard(String text, LocalDateTime now) {
        if (text == null || text.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "Nothing to add.");
        }
        String entry = "[" + now.format(HM) + "] " + text.strip().replace("\r\n", "\n");
        // Date-only (00:00, no end), like the browser journal: the day's board is a page of the day,
        // not an event at noon — at noon it showed on the phone's "Upcoming plans" and could remind.
        return appendToDayJournal(BOARD, "Board", "Board", now.toLocalDate(), entry, true);
    }

    /**
     * Add {@code entry} to the day's journal of type {@code code}, below what it already holds, one
     * blank line apart. The entry is created on the day's first append (at noon, titled
     * "{@code titlePrefix} dd-MM-yyyy"), and the type itself the first time ever. Quick board and
     * the browser journal both write this way.
     */
    @Transactional
    public BoardAppend appendToDayJournal(String code, String typeName, String titlePrefix, LocalDate day, String entry) {
        return appendToDayJournal(code, typeName, titlePrefix, day, entry, false);
    }

    /**
     * As above; {@code dateOnly} creates the entry at 00:00 with no end — a date without a time,
     * which the calendar leaves out of its hours ({@link Journal#isDateOnly()}).
     */
    @Transactional
    public BoardAppend appendToDayJournal(String code, String typeName, String titlePrefix, LocalDate day, String entry,
                                          boolean dateOnly) {
        boolean typeCreated = false;
        JournalType type = journalTypes.findFirstByCode(code).orElse(null);
        if (type == null) {
            lookups.create("journal_type", typeName, code);
            type = journalTypes.findFirstByCode(code).orElseThrow();
            typeCreated = true;
        }
        List<Journal> existing = journals.findOfTypeOnDay(code, day.atStartOfDay(), day.plusDays(1).atStartOfDay());
        boolean created = existing.isEmpty();
        Journal j;
        if (created) {
            j = new Journal();
            j.setType(type);
            // noon, as the day's smm: unambiguously on the day — or the bare date
            j.setStartDate(dateOnly ? day.atStartOfDay() : day.atTime(12, 0));
            j.setSummary(titlePrefix + " " + day.format(DMY));
            j.setBookmarked(false);
            j.setDescription(entry);
        } else {
            j = existing.get(0);
            String before = j.getDescription() == null ? "" : j.getDescription().stripTrailing();
            j.setDescription(before.isEmpty() ? entry : before + "\n\n" + entry);
        }
        j = journals.saveAndFlush(j);
        journalService.reindexRecord(j.getId());
        return new BoardAppend(j.getId(), j.getSummary(), created, typeCreated);
    }

    /**
     * Moves every journal of type {@code fromCode} to type {@code toCode} (created as {@code toName} if
     * missing), as date-only entries, their titles' {@code fromPrefix} becoming {@code toPrefix}.
     * Returns how many moved; 0 once done, so it is cheap to call on every run.
     */
    @Transactional
    public int moveDayJournals(String fromCode, String toCode, String toName, String fromPrefix, String toPrefix) {
        List<Journal> old = journals.findOfTypeOnDay(fromCode, LocalDateTime.of(1900, 1, 1, 0, 0),
                LocalDateTime.of(3000, 1, 1, 0, 0));
        if (old.isEmpty()) {
            return 0;
        }
        JournalType to = journalTypes.findFirstByCode(toCode).orElse(null);
        if (to == null) {
            lookups.create("journal_type", toName, toCode);
            to = journalTypes.findFirstByCode(toCode).orElseThrow();
        }
        for (Journal j : old) {
            j.setType(to);
            j.setStartDate(j.getStartDate().toLocalDate().atStartOfDay());
            j.setEndDate(null);
            if (j.getSummary() != null && j.getSummary().startsWith(fromPrefix)) {
                j.setSummary(toPrefix + j.getSummary().substring(fromPrefix.length()));
            }
            journals.saveAndFlush(j);
            journalService.reindexRecord(j.getId());
        }
        return old.size();
    }

    /** The text of the day's journal of type {@code code}, or "" when there is none. */
    @Transactional(readOnly = true)
    public String dayJournalText(String code, LocalDate day) {
        return journals.findOfTypeOnDay(code, day.atStartOfDay(), day.plusDays(1).atStartOfDay()).stream()
                .findFirst().map(Journal::getDescription).orElse("");
    }

    public record DayJournal(String module, Long id, boolean created) {
    }

    /** Get (or create) the day's smm journal, then ensure its repo-1 symlinks exist. */
    @Transactional
    public DayJournal getOrCreate(LocalDate date) {
        List<Journal> existing = journals.findSmmOnDay(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        boolean created = false;
        Journal j;
        if (!existing.isEmpty()) {
            j = existing.get(0);
        } else {
            j = new Journal();
            journalTypes.findFirstByCode("smm").ifPresent(j::setType);
            // Date-only (00:00, no end), like the Board and browser journals: the day's summary is a
            // page of the day, not an event — at noon the phone reminded about it as one.
            j.setStartDate(date.atStartOfDay());
            j.setSummary("ملخص اليوم " + date.format(DMY));
            j.setBookmarked(false);
            journals.save(j);
            created = true;
        }
        repos.linkJournalDay(date, j.getId());
        return new DayJournal("journals", j.getId(), created);
    }

    // ---- Diary: the day's smm journal written page by page ---------------------------------------

    /** One day in the diary's list: its smm journal, if any, with the start of its text. */
    public record DiaryDay(LocalDate date, Long id, String preview, int words, LocalDateTime lastUpdated) {
    }

    /** One day's page: its smm journal's description, or an empty page when it has none yet. */
    public record DiaryPage(LocalDate date, Long id, String summary, String description, Long version,
                            LocalDateTime lastUpdated) {
    }

    /** The days in [from, to] that have a summary journal, newest first (one per day, the oldest record). */
    @Transactional(readOnly = true)
    public List<DiaryDay> diary(LocalDate from, LocalDate to) {
        Map<LocalDate, Journal> byDay = new LinkedHashMap<>();
        for (Journal j : journals.findSmmOnDay(from.atStartOfDay(), to.plusDays(1).atStartOfDay())) {
            byDay.putIfAbsent(j.getStartDate().toLocalDate(), j);
        }
        return byDay.values().stream()
                .sorted((a, b) -> b.getStartDate().compareTo(a.getStartDate()))
                .map(j -> new DiaryDay(j.getStartDate().toLocalDate(), j.getId(), preview(j.getDescription()),
                        words(j.getDescription()), j.getLastUpdated()))
                .toList();
    }

    @Transactional(readOnly = true)
    public DiaryPage diaryPage(LocalDate date) {
        List<Journal> existing = journals.findSmmOnDay(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        if (existing.isEmpty()) {
            return new DiaryPage(date, null, null, "", null, null);
        }
        return page(date, existing.get(0));
    }

    /**
     * Write the day's page. The smm journal is created on the first save, as a click on the day in
     * the mini-calendar would (with its repo-1 links), so opening an empty day leaves no record
     * behind. {@code version} is the one the page was loaded with: a page changed elsewhere since is
     * refused rather than overwritten.
     */
    @Transactional
    public DiaryPage saveDiaryPage(LocalDate date, String description, Long version) {
        List<Journal> existing = journals.findSmmOnDay(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        Journal j;
        if (existing.isEmpty()) {
            if (description == null || description.isBlank()) {
                return new DiaryPage(date, null, null, "", null, null);
            }
            j = journals.findById(getOrCreate(date).id()).orElseThrow();
        } else {
            j = existing.get(0);
            if (version != null && !version.equals(j.getVersion())) {
                throw new ResponseStatusException(CONFLICT,
                        "This day was changed elsewhere since you opened it. Reload it and reapply your change.");
            }
        }
        j.setDescription(description == null ? "" : description.replace("\r\n", "\n"));
        j = journals.saveAndFlush(j);
        journalService.reindexRecord(j.getId());
        return page(date, j);
    }

    /**
     * Add one entry (the phone writes it already stamped, {@code [HH:mm] text}) to the end of the
     * day's page, a blank line apart, creating the day's journal if it has none. An append makes no
     * version check: adding below never loses what someone else wrote, which is what lets the phone
     * queue entries offline. Sending the same entry again (a reply the phone never got) is a no-op —
     * a page that already holds it is returned as it is.
     */
    @Transactional
    public DiaryPage appendDiaryEntry(LocalDate date, String entry) {
        String e = entry == null ? "" : entry.replace("\r\n", "\n").strip();
        if (e.isEmpty()) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Nothing to add.");
        }
        List<Journal> existing = journals.findSmmOnDay(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        Journal j = existing.isEmpty()
                ? journals.findById(getOrCreate(date).id()).orElseThrow()
                : existing.get(0);
        String before = j.getDescription() == null ? "" : j.getDescription().replace("\r\n", "\n");
        if (before.contains(e)) {
            return page(date, j);
        }
        String trimmed = before.stripTrailing();
        j.setDescription(trimmed.isEmpty() ? e : trimmed + "\n\n" + e);
        j = journals.saveAndFlush(j);
        journalService.reindexRecord(j.getId());
        return page(date, j);
    }

    /** Every page in [from, to] in full, newest first — what the phone keeps for offline reading. */
    @Transactional(readOnly = true)
    public List<DiaryPage> diaryPages(LocalDate from, LocalDate to) {
        Map<LocalDate, Journal> byDay = new LinkedHashMap<>();
        for (Journal j : journals.findSmmOnDay(from.atStartOfDay(), to.plusDays(1).atStartOfDay())) {
            byDay.putIfAbsent(j.getStartDate().toLocalDate(), j);
        }
        return byDay.entrySet().stream()
                .sorted((a, b) -> b.getKey().compareTo(a.getKey()))
                .map(en -> page(en.getKey(), en.getValue()))
                .toList();
    }

    private static DiaryPage page(LocalDate date, Journal j) {
        return new DiaryPage(date, j.getId(), j.getSummary(), j.getDescription() == null ? "" : j.getDescription(),
                j.getVersion(), j.getLastUpdated());
    }

    /** The first line with words in it, without Markdown heading or list marks. */
    static String preview(String text) {
        if (text == null) {
            return "";
        }
        for (String line : text.split("\n")) {
            String t = line.replaceFirst("^\\s*(#+|[-*+>]|\\d+[.)])\\s*", "").strip();
            if (t.codePoints().anyMatch(Character::isLetter)) {   // not a bare "?" or "■■■"
                return t.length() > 140 ? t.substring(0, 140) + "…" : t;
            }
        }
        return "";
    }

    static int words(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.strip().split("\\s+").length;
    }
}
