package com.nibras.pim.web;

import com.nibras.pim.service.CaptureService;
import com.nibras.pim.service.localnotes.NoteInboxService;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/**
 * The work inbox (docs/dev/work-inbox.md): capture free text, then link, promote, split, park or
 * drop it. Every write is a POST under /api, so SecurityConfig's content.write gate applies.
 */
@RestController
@RequestMapping("/api/captures")
public class CaptureController {

    private final CaptureService service;

    private final NoteInboxService notesFeed;

    public CaptureController(CaptureService service, NoteInboxService notesFeed) {
        this.notesFeed = notesFeed;
        this.service = service;
    }

    /** sourceRef: the sender's own id for it, so a resend returns the first one instead of a copy. */
    public record CreateRequest(String text, String source, Boolean perLine, String sourceRef) {
    }

    public record LinkRequest(String module, Long recordId) {
    }

    public record PromoteRequest(String module, String title, Long goalId, String statusCode) {
    }

    public record SplitRequest(List<String> parts) {
    }

    public record StateRequest(String state) {
    }

    public record EditRequest(String text) {
    }

    @PostMapping
    public List<CaptureService.CaptureView> create(@RequestBody CreateRequest body) {
        return service.create(body.text(), body.source(), Boolean.TRUE.equals(body.perLine()), body.sourceRef());
    }

    /** Captures in the given states (comma-separated; default raw), newest first, with suggestions. */
    @GetMapping
    public List<CaptureService.CaptureView> list(@RequestParam(defaultValue = "raw") String state) {
        return service.list(Arrays.stream(state.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList());
    }

    /** Open tasks and goals for "link to…": t12 / g12 / a goal code, else by text. */
    @GetMapping("/lookup")
    public List<CaptureService.Ref> lookup(@RequestParam String q,
                                           @RequestParam(defaultValue = "10") int limit) {
        return service.lookup(q, Math.min(limit, 50));
    }

    @GetMapping("/{id}")
    public CaptureService.CaptureView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping("/{id}/link")
    public CaptureService.CaptureView link(@PathVariable Long id, @RequestBody LinkRequest body) {
        return service.link(id, body.module(), body.recordId());
    }

    @PostMapping("/{id}/promote")
    public CaptureService.CaptureView promote(@PathVariable Long id, @RequestBody PromoteRequest body) {
        return service.promote(id, body.module(), body.title(), body.goalId(), body.statusCode());
    }

    @PostMapping("/{id}/split")
    public List<CaptureService.CaptureView> split(@PathVariable Long id, @RequestBody SplitRequest body) {
        return service.split(id, body.parts());
    }

    @PostMapping("/{id}/state")
    public CaptureService.CaptureView state(@PathVariable Long id, @RequestBody StateRequest body) {
        return service.setState(id, body.state());
    }

    @PostMapping("/{id}/text")
    public CaptureService.CaptureView edit(@PathVariable Long id, @RequestBody EditRequest body) {
        return service.edit(id, body.text());
    }

    public record NotesFeedRequest(Boolean enabled, String types, Integer priority) {
    }

    /** The notes folder feed: which local notes (type, priority) go to the inbox by themselves. */
    @GetMapping("/notes-feed")
    public NoteInboxService.Config notesFeed() {
        return notesFeed.config();
    }

    @PutMapping("/notes-feed")
    public NoteInboxService.Config updateNotesFeed(@RequestBody NotesFeedRequest body) {
        return notesFeed.updateConfig(body.enabled(), body.types(), body.priority());
    }

    /** Scan the folder now rather than waiting for the five-minute poll. */
    @PostMapping("/notes-feed/scan")
    public NoteInboxService.ScanResult scanNotes() {
        return notesFeed.scan();
    }
}
