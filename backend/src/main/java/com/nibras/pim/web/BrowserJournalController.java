package com.nibras.pim.web;

import com.nibras.pim.service.BrowserJournalService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The browser journal (Firefox history → the day's Browser journal, hourly). See BrowserJournalService. */
@RestController
@RequestMapping("/api/browser-journal")
public class BrowserJournalController {

    private final BrowserJournalService service;

    public BrowserJournalController(BrowserJournalService service) {
        this.service = service;
    }

    public record ConfigRequest(Boolean enabled, String exclude, String profile) {
    }

    @GetMapping
    public BrowserJournalService.Config config() {
        return service.config();
    }

    @PutMapping
    public BrowserJournalService.Config update(@RequestBody ConfigRequest body) {
        return service.updateConfig(body.enabled(), body.exclude(), body.profile());
    }

    /** Take the visits since the last run now, rather than at the top of the hour. */
    @PostMapping("/run")
    public BrowserJournalService.RunResult run() {
        try {
            return service.run();
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
