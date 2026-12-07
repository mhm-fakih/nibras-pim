package com.nibras.pim.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nibras.pim.domain.Indicator;
import com.nibras.pim.domain.IndicatorData;
import com.nibras.pim.repo.IndicatorDataRepository;
import com.nibras.pim.repo.IndicatorRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The browser journal: every hour, the pages visited in Firefox since the last run are appended to
 * the day's journal of type {@value #TYPE_CODE} ("Web dd-MM-yyyy", a date with no time, so not on the calendar), under a time-range stamp,
 * one line per page — and the indicator {@value #INDICATOR_CODE} gets the day's count of distinct
 * sites (domains) in that journal.
 *
 * <p>Runs inside the server because the server runs on the same machine as Firefox and needs no
 * login to save records. Off unless the setting {@value #ENABLED} is "true" — a server elsewhere
 * (the .41 deployment) has no Firefox profile to read.
 *
 * <p>Firefox keeps places.sqlite open and locked, so each run copies it (with its -wal) to a temp
 * folder and reads the copy with a small Python script (resources/scripts/firefox-history.py):
 * python3's sqlite3 is already on every machine this runs on, where a JDBC driver would be a new
 * dependency. Domains in {@value #EXCLUDE} are left out, by containment ("claude" drops claude.ai
 * and claude.com).
 */
@Service
public class BrowserJournalService {

    private static final Logger log = LoggerFactory.getLogger(BrowserJournalService.class);

    public static final String ENABLED = "browserJournal.enabled";
    public static final String EXCLUDE = "browserJournal.exclude";
    public static final String PROFILE = "browserJournal.profile";
    /** Firefox time (µs since the epoch) of the last visit taken; the next run starts after it. */
    public static final String LAST = "browserJournal.lastVisit";
    public static final String DEFAULT_EXCLUDE = "perplexity.ai, claude, localhost, 127.0.0.1";

    /** The journal type of the day's browser log: Web, date only (off the calendar's hours). */
    public static final String TYPE_CODE = "web";
    public static final String TYPE_NAME = "Web";
    /** Where the first days went (type "Browser", at noon) before Web; moved on the next run. */
    static final String OLD_TYPE_CODE = "ffj";
    public static final String INDICATOR_CODE = "sites-visited";

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern URL_HOST = Pattern.compile("https?://([^/\\s?#)]+)");

    private final SettingService settings;
    private final JournalDayService days;
    private final IndicatorRepository indicators;
    private final IndicatorDataRepository indicatorData;
    private final ObjectMapper json;

    public BrowserJournalService(SettingService settings, JournalDayService days, IndicatorRepository indicators,
                                 IndicatorDataRepository indicatorData, ObjectMapper json) {
        this.settings = settings;
        this.days = days;
        this.indicators = indicators;
        this.indicatorData = indicatorData;
        this.json = json;
    }

    public record Config(boolean enabled, String exclude, String profile, String places, LocalDateTime lastRun) {
    }

    public record RunResult(int visits, int pages, Map<LocalDate, Integer> sitesByDay) {
    }

    public record Visit(long t, String url, String title) {
    }

    public Config config() {
        Path places = placesFile();
        long last = lastVisit();
        return new Config(enabled(), settings.get(EXCLUDE, DEFAULT_EXCLUDE), settings.get(PROFILE, ""),
                places == null ? null : places.toString(), last <= 0 ? null : toLocal(last));
    }

    public Config updateConfig(Boolean enabled, String exclude, String profile) {
        if (enabled != null) {
            settings.set(ENABLED, enabled ? "true" : "false");
        }
        if (exclude != null) {
            settings.set(EXCLUDE, exclude.trim());
        }
        if (profile != null) {
            settings.set(PROFILE, profile.trim());
        }
        return config();
    }

    /** On the hour, when switched on. */
    @Scheduled(cron = "0 0 * * * *")
    public void hourly() {
        if (!enabled()) {
            return;
        }
        try {
            RunResult r = run();
            if (r.pages() > 0) {
                log.info("BrowserJournal: {} page(s) added, sites today {}", r.pages(), r.sitesByDay());
            }
        } catch (RuntimeException e) {
            log.warn("BrowserJournal: run failed: {}", e.toString());
        }
    }

    /** Take the visits since the last run into the day's browser journal(s). */
    @Transactional
    public synchronized RunResult run() {
        Path places = placesFile();
        if (places == null) {
            throw new IllegalStateException("No Firefox profile found — set " + PROFILE + " to the profile folder.");
        }
        int moved = days.moveDayJournals(OLD_TYPE_CODE, TYPE_CODE, TYPE_NAME, "Browser ", TYPE_NAME + " ");
        if (moved > 0) {
            log.info("BrowserJournal: {} earlier day(s) moved to type {} (date only)", moved, TYPE_NAME);
        }
        long now = System.currentTimeMillis() * 1000;
        long since = lastVisit();
        if (since <= 0) {
            // First run: today so far, not the whole history.
            since = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() * 1000;
        }
        List<Visit> visits = read(places, since, now);
        Set<String> exclude = excludeList();
        Map<LocalDate, List<Visit>> byDay = new TreeMap<>();
        long newest = since;
        for (Visit v : visits) {
            newest = Math.max(newest, v.t());
            if (excluded(hostOf(v.url()), exclude)) {
                continue;
            }
            byDay.computeIfAbsent(toLocal(v.t()).toLocalDate(), d -> new ArrayList<>()).add(v);
        }
        int pages = 0;
        Map<LocalDate, Integer> sites = new LinkedHashMap<>();
        for (Map.Entry<LocalDate, List<Visit>> e : byDay.entrySet()) {
            String block = block(e.getValue());
            pages += (int) block.lines().filter(l -> l.startsWith("- ")).count();
            days.appendToDayJournal(TYPE_CODE, TYPE_NAME, TYPE_NAME, e.getKey(), block, true);
            int n = countSites(days.dayJournalText(TYPE_CODE, e.getKey()));
            recordSites(e.getKey(), n);
            sites.put(e.getKey(), n);
        }
        settings.set(LAST, String.valueOf(newest));
        return new RunResult(visits.size(), pages, sites);
    }

    // ---- the text ------------------------------------------------------------------------------

    /**
     * One run's pages for one day: a "[13:02–13:58] 12 pages" stamp, then one line per page in the
     * order first visited — "- 13:05 Title — https://…". A page opened again in the same run is
     * listed once.
     */
    static String block(List<Visit> visits) {
        Map<String, Visit> first = new LinkedHashMap<>();
        for (Visit v : visits) {
            first.putIfAbsent(v.url(), v);
        }
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(toLocal(visits.get(0).t()).format(HM)).append('–')
                .append(toLocal(visits.get(visits.size() - 1).t()).format(HM)).append("] ")
                .append(first.size()).append(first.size() == 1 ? " page" : " pages");
        for (Visit v : first.values()) {
            String title = v.title() == null ? "" : v.title().replaceAll("\\s+", " ").strip();
            sb.append("\n- ").append(toLocal(v.t()).format(HM)).append(' ');
            if (!title.isEmpty()) {
                sb.append(title).append(" — ");
            }
            sb.append(v.url());
        }
        return sb.toString();
    }

    /** Distinct sites (hosts, without "www.") linked in a text. */
    static int countSites(String text) {
        Set<String> hosts = new LinkedHashSet<>();
        Matcher m = URL_HOST.matcher(text == null ? "" : text);
        while (m.find()) {
            hosts.add(normalHost(m.group(1)));
        }
        return hosts.size();
    }

    static String hostOf(String url) {
        try {
            String h = URI.create(url).getHost();
            return h == null ? "" : normalHost(h);
        } catch (IllegalArgumentException e) {
            Matcher m = URL_HOST.matcher(url);
            return m.find() ? normalHost(m.group(1)) : "";
        }
    }

    private static String normalHost(String h) {
        String s = h.toLowerCase(Locale.ROOT);
        int colon = s.lastIndexOf(':');
        if (colon > 0 && s.indexOf(']') < colon) {
            s = s.substring(0, colon);
        }
        return s.startsWith("www.") ? s.substring(4) : s;
    }

    /** Excluded when any entry is contained in the host: "claude" drops claude.ai and claude.com. */
    static boolean excluded(String host, Set<String> exclude) {
        for (String x : exclude) {
            if (host.contains(x)) {
                return true;
            }
        }
        return false;
    }

    static Set<String> parseExclude(String s) {
        Set<String> out = new LinkedHashSet<>();
        Arrays.stream(s.split("[,\\s]+"))
                .map(x -> x.trim().toLowerCase(Locale.ROOT))
                .filter(x -> !x.isEmpty())
                .forEach(out::add);
        return out;
    }

    private Set<String> excludeList() {
        return parseExclude(settings.get(EXCLUDE, DEFAULT_EXCLUDE));
    }

    // ---- the indicator -------------------------------------------------------------------------

    /** The day's value of the sites-visited indicator: one data point per day, replaced each run. */
    private void recordSites(LocalDate day, int n) {
        Indicator ind = indicators.findFirstByCode(INDICATOR_CODE).orElseGet(() -> {
            Indicator i = new Indicator();
            i.setCode(INDICATOR_CODE);
            i.setName("Sites visited");
            i.setDescription("Distinct sites (domains) visited in Firefox in the day, from the day's Web"
                    + " journal; updated every hour by the browser journal.");
            i.setFrequency("d");
            i.setScale("count");
            i.setBookmarked(true);
            return indicators.save(i);
        });
        List<IndicatorData> points = indicatorData.findByIndicatorIdAndDateBetween(
                ind.getId(), day.atStartOfDay(), day.atTime(23, 59, 59));
        IndicatorData d = points.isEmpty() ? new IndicatorData() : points.get(0);
        for (int k = 1; k < points.size(); k++) {
            indicatorData.delete(points.get(k));
        }
        d.setIndicator(ind);
        d.setDate(day.atTime(23, 0));
        d.setValue((double) n);
        d.setNotes("Browser journal");
        indicatorData.save(d);
    }

    // ---- Firefox -------------------------------------------------------------------------------

    private List<Visit> read(Path places, long since, long until) {
        Path tmp = null;
        try {
            tmp = Files.createTempDirectory("nibras-ffj-");
            Path copy = tmp.resolve("places.sqlite");
            Files.copy(places, copy, StandardCopyOption.REPLACE_EXISTING);
            Path wal = places.resolveSibling(places.getFileName() + "-wal");
            if (Files.exists(wal)) {
                Files.copy(wal, tmp.resolve("places.sqlite-wal"), StandardCopyOption.REPLACE_EXISTING);
            }
            Path script = tmp.resolve("firefox-history.py");
            try (InputStream in = new ClassPathResource("scripts/firefox-history.py").getInputStream()) {
                Files.copy(in, script);
            }
            Process p = new ProcessBuilder("python3", "-I", script.toString(), copy.toString(),
                    String.valueOf(since), String.valueOf(until))
                    .redirectErrorStream(false)
                    .start();
            byte[] out = p.getInputStream().readAllBytes();
            String err = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0) {
                throw new IllegalStateException("Reading Firefox history failed: " + err.strip());
            }
            return json.readValue(out, new TypeReference<List<Visit>>() {
            });
        } catch (IOException e) {
            throw new IllegalStateException("Reading Firefox history failed: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while reading Firefox history", e);
        } finally {
            deleteQuietly(tmp);
        }
    }

    /** places.sqlite of the configured profile, else of Firefox's default profile; null if none. */
    Path placesFile() {
        String configured = settings.get(PROFILE, "").trim();
        if (!configured.isEmpty()) {
            Path p = Path.of(configured.replaceFirst("^~", System.getProperty("user.home")));
            Path f = Files.isDirectory(p) ? p.resolve("places.sqlite") : p;
            return Files.isRegularFile(f) ? f : null;
        }
        String home = System.getProperty("user.home");
        for (Path root : List.of(Path.of(home, ".mozilla", "firefox"),
                Path.of(home, "snap", "firefox", "common", ".mozilla", "firefox"))) {
            for (String ini : List.of("installs.ini", "profiles.ini")) {
                String dflt = defaultIn(root.resolve(ini));
                if (dflt != null) {
                    Path dir = dflt.startsWith("/") ? Path.of(dflt) : root.resolve(dflt);
                    Path f = dir.resolve("places.sqlite");
                    if (Files.isRegularFile(f)) {
                        return f;
                    }
                }
            }
        }
        return null;
    }

    private static String defaultIn(Path ini) {
        try {
            for (String line : Files.readAllLines(ini)) {
                if (line.startsWith("Default=") && line.length() > 8) {
                    String v = line.substring(8).trim();
                    if (!v.equals("1")) {   // profiles.ini's [Profile] "Default=1" is a flag, not a path
                        return v;
                    }
                }
            }
        } catch (IOException e) {
            return null;
        }
        return null;
    }

    private boolean enabled() {
        return "true".equalsIgnoreCase(settings.get(ENABLED, "false"));
    }

    private long lastVisit() {
        try {
            return Long.parseLong(settings.get(LAST, "0").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static LocalDateTime toLocal(long micros) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(micros / 1000), ZoneId.systemDefault());
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (var s = Files.walk(dir)) {
            s.sorted(java.util.Comparator.reverseOrder()).forEach(f -> {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // a temp folder left behind is harmless
                }
            });
        } catch (IOException ignored) {
            // same
        }
    }
}
