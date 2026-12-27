package com.nibras.pim.web;

import com.nibras.pim.service.MediaLinkService;
import com.nibras.pim.service.SettingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The book folder (setting {@value #FOLDER_SETTING}): the readable files in it, and a signed base
 * link that serves the folder ({@code /api/public/media/dir/…}) so its pages open in a browser tab
 * and their links to one another keep working — a plain link cannot carry the session.
 */
@RestController
@RequestMapping("/api/docs")
public class DocsController {

    public static final String FOLDER_SETTING = "docs.folder";
    private static final Set<String> SHOWN = Set.of("html", "htm", "pdf", "epub", "md");

    private final SettingService settings;
    private final MediaLinkService links;

    public DocsController(SettingService settings, MediaLinkService links) {
        this.settings = settings;
        this.links = links;
    }

    public record DocFile(String name, long size, long modified) {}

    public record Docs(String folder, String base, List<DocFile> files) {}

    /** The configured folder, or null when none is set. */
    Path folder() {
        String f = settings.get(FOLDER_SETTING, "").trim();
        if (f.startsWith("~/")) f = System.getProperty("user.home") + f.substring(1);
        return f.isEmpty() ? null : Path.of(f).toAbsolutePath().normalize();
    }

    @GetMapping
    public Docs list() throws IOException {
        Path dir = folder();
        if (dir == null || !Files.isDirectory(dir)) return new Docs(dir == null ? "" : dir.toString(), "", List.of());
        List<DocFile> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        int dot = n.lastIndexOf('.');
                        return dot > 0 && SHOWN.contains(n.substring(dot + 1).toLowerCase());
                    })
                    .map(p -> {
                        try {
                            return new DocFile(p.getFileName().toString(), Files.size(p), Files.getLastModifiedTime(p).toMillis());
                        } catch (IOException e) {
                            return new DocFile(p.getFileName().toString(), 0, 0);
                        }
                    })
                    .sorted(java.util.Comparator.comparing(DocFile::name))
                    .toList();
        }
        return new Docs(dir.toString(), links.folderLink(dir), files);
    }
}
