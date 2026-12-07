package com.nibras.pim.scheduling;

import com.nibras.pim.service.AttachmentService;
import com.nibras.pim.service.CalendarEventService;
import com.nibras.pim.service.SettingService;
import com.nibras.pim.web.dto.CalendarEventDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps a symlink to the repo-1 folder of the plan and the journal entry that are active right now
 * — the ones the taskbar status shows — in a drop folder ({@code active.link.dir}, default
 * {@code ~/new}), named after the record's summary, so files can be dropped straight into the
 * record's folder. Checked every minute; when the active record changes, the old link goes and the
 * new one appears.
 *
 * <p>Active means: a plan that has started and not ended (a plan with no end counts for an hour
 * after its start, as on the taskbar); a journal entry likewise, and one with no end only during
 * the hour after it started (so the day's 12:00 Board entry doesn't hold the link all afternoon).
 * The latest-starting one of each wins. A recurring plan's occurrence with no row of its own links
 * the series' folder.
 *
 * <p>Only links this job made are ever removed: their names are kept in the setting
 * {@code active.link.names}, and a name is removed only while it is still a symlink. On by default
 * (setting {@code active.link}, "false" turns it off and removes the links).
 */
@Component
public class ActiveLinkScheduler {

    private static final Logger log = LoggerFactory.getLogger(ActiveLinkScheduler.class);
    static final String ENABLED_KEY = "active.link";
    static final String DIR_KEY = "active.link.dir";
    static final String NAMES_KEY = "active.link.names";

    private final CalendarEventService events;
    private final AttachmentService attachments;
    private final SettingService settings;
    private final boolean jobEnabled;

    public ActiveLinkScheduler(CalendarEventService events, AttachmentService attachments, SettingService settings,
                               @Value("${nibras.active-link.enabled:true}") boolean jobEnabled) {
        this.jobEnabled = jobEnabled;
        this.events = events;
        this.attachments = attachments;
        this.settings = settings;
    }

    @Scheduled(cron = "15 * * * * *") // every minute, server-local time
    public void refresh() {
        if (!jobEnabled) return;   // off in tests (application-test.yml)
        try {
            sync(LocalDateTime.now());
        } catch (RuntimeException e) {
            log.warn("ActiveLinkScheduler: {}", e.toString());
        }
    }

    void sync(LocalDateTime now) {
        Path dir = linkDir();
        Map<String, Path> wanted = new LinkedHashMap<>();   // link name -> record folder
        List<String> previous = new ArrayList<>();
        for (String n : settings.get(NAMES_KEY, "").split("\n")) {
            if (!n.isBlank()) previous.add(n);
        }
        if (!"false".equalsIgnoreCase(settings.get(ENABLED_KEY, "true").trim())) {
            List<CalendarEventDto> evs = events.events(now.minusDays(1), now, Set.of("planners", "journals"));
            for (String module : List.of("planners", "journals")) {
                active(evs, module, now).ifPresent(e -> {
                    long id = e.id() != null ? e.id() : e.seriesId();
                    Path target = attachments.recordDir(module, id);
                    String name = linkName(e.title(), module, id);
                    wanted.put(uniqueName(dir, name, (module.equals("journals") ? "J" : "P") + id, previous, wanted), target);
                });
            }
        }

        for (String name : previous) {
            Path link = dir.resolve(name);
            if (wanted.containsKey(name) && isLinkTo(link, wanted.get(name))) continue;
            try {
                if (Files.isSymbolicLink(link)) Files.delete(link);
            } catch (IOException e) {
                log.warn("ActiveLinkScheduler: could not remove {}: {}", link, e.toString());
            }
        }
        List<String> kept = new ArrayList<>();
        for (Map.Entry<String, Path> w : wanted.entrySet()) {
            Path link = dir.resolve(w.getKey());
            try {
                if (!isLinkTo(link, w.getValue())) {
                    Files.createDirectories(w.getValue());
                    Files.createDirectories(dir);
                    if (Files.isSymbolicLink(link)) Files.delete(link);
                    Files.createSymbolicLink(link, w.getValue());
                }
                kept.add(w.getKey());
            } catch (IOException e) {
                log.warn("ActiveLinkScheduler: could not link {} -> {}: {}", link, w.getValue(), e.toString());
            }
        }
        String names = String.join("\n", kept);
        if (!names.equals(String.join("\n", previous))) {
            settings.set(NAMES_KEY, names);
        }
    }

    /** The latest-starting event of {@code module} active at {@code now}, if any. */
    static Optional<CalendarEventDto> active(List<CalendarEventDto> evs, String module, LocalDateTime now) {
        return evs.stream()
                .filter(e -> module.equals(e.module()) && e.start() != null && !e.start().isAfter(now))
                .filter(e -> (e.id() != null || e.seriesId() != null))
                .filter(e -> (e.end() != null ? e.end() : e.start().plusHours(1)).isAfter(now))
                .max(Comparator.comparing(CalendarEventDto::start));
    }

    Path linkDir() {
        String def = System.getProperty("user.home") + "/new";
        String v = settings.get(DIR_KEY, def).trim();
        if (v.startsWith("~/")) v = System.getProperty("user.home") + v.substring(1);
        return Paths.get(v).toAbsolutePath().normalize();
    }

    /** The summary as a file name: no slashes or control characters, one line, at most 80 chars. */
    static String linkName(String title, String module, long id) {
        String s = title == null ? "" : title.replaceAll("[/\\\\\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
        if (s.startsWith(".")) s = s.replaceFirst("^\\.+", "").trim();
        if (s.length() > 80) s = s.substring(0, 80).trim();
        return s.isEmpty() ? (module.equals("journals") ? "J" : "P") + id : s;
    }

    /** {@code name}, or "name (P123)" when a file, folder or link not made by this job holds it. */
    private static String uniqueName(Path dir, String name, String ref, List<String> ours, Map<String, Path> taken) {
        Path p = dir.resolve(name);
        boolean free = !taken.containsKey(name)
                && (!Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    || (Files.isSymbolicLink(p) && ours.contains(name)));
        return free ? name : name + " (" + ref + ")";
    }

    private static boolean isLinkTo(Path link, Path target) {
        try {
            return Files.isSymbolicLink(link) && Files.readSymbolicLink(link).equals(target);
        } catch (IOException e) {
            return false;
        }
    }
}
