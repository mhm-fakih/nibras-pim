package com.nibras.pim.web;

import com.nibras.pim.domain.Journal;
import com.nibras.pim.service.JournalDayService;
import com.nibras.pim.service.JournalService;
import com.nibras.pim.web.dto.JournalDto;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/journals")
public class JournalController extends AbstractCrudController<Journal, JournalDto> {

    private final JournalDayService days;

    public JournalController(JournalService service, JournalDayService days) {
        super(service);
        this.days = days;
    }

    public record BoardRequest(String text) {
    }

    /** Quick board: append to today's board journal (created, with its type, if missing). */
    @PostMapping("/board")
    public JournalDayService.BoardAppend board(@RequestBody BoardRequest body) {
        return days.appendToBoard(body.text(), LocalDateTime.now());
    }

    public record DiaryAppend(String entry) {
    }

    public record DiaryWrite(String description, Long version) {
    }

    /** Diary: the days in [from, to] with a summary-of-the-day (smm) journal, newest first. */
    @GetMapping("/diary")
    public List<JournalDayService.DiaryDay> diary(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return days.diary(from, to);
    }

    /** Diary: every page in [from, to] in full, newest first (the phone's offline copy). */
    @GetMapping("/diary/pages")
    public List<JournalDayService.DiaryPage> diaryPages(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return days.diaryPages(from, to);
    }

    /** Diary: add one stamped entry to the end of a day's page (safe to send twice). */
    @PostMapping("/diary/{date}/append")
    public JournalDayService.DiaryPage appendDiary(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody DiaryAppend body) {
        return days.appendDiaryEntry(date, body.entry());
    }

    /** Diary: one day's page (its smm journal's description), empty when the day has none. */
    @GetMapping("/diary/{date}")
    public JournalDayService.DiaryPage diaryPage(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return days.diaryPage(date);
    }

    /** Diary: save one day's page, creating the day's smm journal on its first words. */
    @PutMapping("/diary/{date}")
    public JournalDayService.DiaryPage saveDiaryPage(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody DiaryWrite body) {
        return days.saveDiaryPage(date, body.description(), body.version());
    }
}
