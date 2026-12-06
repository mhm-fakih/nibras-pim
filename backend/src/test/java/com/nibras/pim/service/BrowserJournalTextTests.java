package com.nibras.pim.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The browser journal's text, site count and domain exclusion — no database, no Firefox. */
class BrowserJournalTextTests {

    private static long at(int h, int m) {
        return LocalDateTime.of(2026, 12, 5, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() * 1000;
    }

    @Test
    void blockListsEachPageOnceInOrder() {
        String b = BrowserJournalService.block(List.of(
                new BrowserJournalService.Visit(at(13, 5), "https://github.com/x", "Repo  x"),
                new BrowserJournalService.Visit(at(13, 20), "https://ar.wikipedia.org/wiki/قرآن", "قرآن"),
                new BrowserJournalService.Visit(at(13, 40), "https://github.com/x", "Repo x"),
                new BrowserJournalService.Visit(at(13, 58), "https://example.org/", "")));
        assertThat(b).isEqualTo("""
                [13:05–13:58] 3 pages
                - 13:05 Repo x — https://github.com/x
                - 13:20 قرآن — https://ar.wikipedia.org/wiki/قرآن
                - 13:58 https://example.org/""");
    }

    @Test
    void countsDistinctSitesWithoutWww() {
        String text = """
                [09:00–09:30] 3 pages
                - 09:00 A — https://www.github.com/a
                - 09:10 B — https://github.com/b
                - 09:20 C — http://news.ycombinator.com:443/item?id=1

                [10:00–10:10] 1 page
                - 10:00 D — https://ar.wikipedia.org/wiki/x""";
        assertThat(BrowserJournalService.countSites(text)).isEqualTo(3);
        assertThat(BrowserJournalService.countSites("")).isZero();
    }

    @Test
    void excludesByContainment() {
        Set<String> ex = BrowserJournalService.parseExclude("perplexity.ai, claude  localhost,127.0.0.1");
        assertThat(BrowserJournalService.excluded(BrowserJournalService.hostOf("https://claude.ai/chat/1"), ex)).isTrue();
        assertThat(BrowserJournalService.excluded(BrowserJournalService.hostOf("https://www.perplexity.ai/search"), ex)).isTrue();
        assertThat(BrowserJournalService.excluded(BrowserJournalService.hostOf("http://localhost:8081/tasks"), ex)).isTrue();
        assertThat(BrowserJournalService.excluded(BrowserJournalService.hostOf("https://github.com/"), ex)).isFalse();
    }
}
