package com.nibras.pim.service.localnotes;

import com.nibras.pim.domain.Capture;
import com.nibras.pim.repo.CaptureRepository;
import com.nibras.pim.service.SettingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Feeds the work inbox from the local notes folder: every note of the chosen types at the chosen
 * priority (by default T and G at p4 — the phone's Top priority widget) becomes a capture, once.
 *
 * <p>The note's time stamp (the file name up to the first {@code ~}) is the key, because it is the
 * one part of the name that survives retagging. Later edits to the note update its capture while
 * the capture is still raw; once it has been triaged the capture is left alone, and a dropped one
 * never comes back. Lowering the note's priority does not withdraw the capture. The folder is a
 * Syncthing share, so notes written on either phone arrive here without any app change.
 *
 * <p>Off unless the setting {@value #ENABLED} is "true". See docs/dev/work-inbox.md.
 */
@Service
public class NoteInboxService {

    private static final Logger log = LoggerFactory.getLogger(NoteInboxService.class);

    public static final String ENABLED = "workInbox.notes.enabled";
    public static final String TYPES = "workInbox.notes.types";
    public static final String PRIORITY = "workInbox.notes.priority";
    public static final String SOURCE = "note";

    private final LocalNotesService notes;
    private final SettingService settings;
    private final CaptureRepository captures;

    public NoteInboxService(LocalNotesService notes, SettingService settings, CaptureRepository captures) {
        this.notes = notes;
        this.settings = settings;
        this.captures = captures;
    }

    public record Config(boolean enabled, String types, int priority, String dir, int matching) {
    }

    public record ScanResult(int matching, int added, int updated) {
    }

    public Config config() {
        Set<String> types = types();
        int priority = priority();
        int matching = listMatching(types, priority).size();
        return new Config(enabled(), String.join(",", types), priority, notes.dir().toString(), matching);
    }

    public Config updateConfig(Boolean enabled, String types, Integer priority) {
        if (enabled != null) {
            settings.set(ENABLED, enabled ? "true" : "false");
        }
        if (types != null) {
            settings.set(TYPES, String.join(",", parseTypes(types)));
        }
        if (priority != null) {
            settings.set(PRIORITY, String.valueOf(Math.max(0, priority)));
        }
        return config();
    }

    /** Every five minutes, when switched on. */
    @Scheduled(fixedDelay = 300_000, initialDelay = 60_000)
    public void poll() {
        if (!enabled()) {
            return;
        }
        try {
            ScanResult r = scan();
            if (r.added() > 0 || r.updated() > 0) {
                log.info("NoteInboxService: {} note(s) added to the work inbox, {} updated", r.added(), r.updated());
            }
        } catch (RuntimeException e) {
            log.warn("NoteInboxService: scan failed: {}", e.toString());
        }
    }

    @Transactional
    public ScanResult scan() {
        Map<String, Path> matching = listMatching(types(), priority());
        Map<String, Capture> known = new HashMap<>();
        for (Capture c : captures.findBySource(SOURCE)) {
            if (c.getSourceRef() != null) {
                known.put(c.getSourceRef(), c);
            }
        }
        int added = 0;
        int updated = 0;
        for (Map.Entry<String, Path> e : matching.entrySet()) {
            String text = read(e.getValue());
            if (text.isBlank()) {
                continue;
            }
            Capture c = known.get(e.getKey());
            if (c == null) {
                c = new Capture();
                c.setText(text);
                c.setSource(SOURCE);
                c.setSourceRef(e.getKey());
                c.setState(Capture.RAW);
                captures.save(c);
                added++;
            } else if (Capture.RAW.equals(c.getState()) && !text.equals(c.getText())) {
                c.setText(text);
                captures.save(c);
                updated++;
            }
        }
        return new ScanResult(matching.size(), added, updated);
    }

    /** Matching notes by key (the name up to the first {@code ~}); sorted oldest first. */
    private Map<String, Path> listMatching(Set<String> types, int priority) {
        Path dir = notes.dir();
        Map<String, Path> out = new java.util.TreeMap<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.md")) {
            for (Path p : ds) {
                String name = p.getFileName().toString();
                NoteFileName.Parsed n = NoteFileName.parse(name);
                if (n == null || !Files.isRegularFile(p) || n.priority() == null || n.priority() != priority
                        || n.type() == null || !types.contains(n.type())) {
                    continue;
                }
                out.put(name.substring(0, name.indexOf('~')), p);
            }
        } catch (IOException e) {
            log.warn("NoteInboxService: cannot list {}: {}", dir, e.toString());
        }
        return out;
    }

    private boolean enabled() {
        return "true".equalsIgnoreCase(settings.get(ENABLED, "false"));
    }

    private Set<String> types() {
        return parseTypes(settings.get(TYPES, "T,G"));
    }

    private int priority() {
        try {
            return Integer.parseInt(settings.get(PRIORITY, "4").trim());
        } catch (NumberFormatException e) {
            return 4;
        }
    }

    static Set<String> parseTypes(String s) {
        return Arrays.stream(s.split("[,\\s]+"))
                .map(t -> t.trim().toUpperCase(Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    private static String read(Path p) {
        try {
            return Files.readString(p, StandardCharsets.UTF_8).replace("\r\n", "\n").strip();
        } catch (IOException e) {
            return "";
        }
    }
}
