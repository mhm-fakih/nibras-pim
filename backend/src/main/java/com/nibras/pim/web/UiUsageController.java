package com.nibras.pim.web;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Web app usage totals: the browser counts clicks per page and control and sends them in batches
 * ({@code POST}); {@code GET} returns every total, most clicked first. No dates are kept.
 */
@RestController
@RequestMapping("/api/ui-usage")
public class UiUsageController {

    public record Count(String page, String feature, long clicks) {
    }

    private static final int MAX_BATCH = 500;

    private final JdbcTemplate jdbc;

    public UiUsageController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A count of 0 records a control as seen on its page but not clicked (the "Not used yet" list). */
    @PostMapping
    public void add(@RequestBody List<Count> counts) {
        if (counts == null) {
            return;
        }
        List<Object[]> rows = counts.stream()
                .limit(MAX_BATCH)
                .filter(c -> c.page() != null && !c.page().isBlank() && c.feature() != null
                        && !c.feature().isBlank() && c.clicks() >= 0 && c.clicks() < 100_000)
                .map(c -> new Object[] {cut(c.page(), 80), cut(c.feature(), 120), c.clicks()})
                .toList();
        if (rows.isEmpty()) {
            return;
        }
        jdbc.batchUpdate("insert into ui_usage (page, feature, clicks) values (?, ?, ?)"
                + " on duplicate key update clicks = clicks + values(clicks)", rows);
    }

    @GetMapping
    public List<Count> totals() {
        return jdbc.query("select page, feature, clicks from ui_usage order by clicks desc, page, feature",
                (rs, i) -> new Count(rs.getString(1), rs.getString(2), rs.getLong(3)));
    }

    private static String cut(String s, int max) {
        String t = s.strip();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
