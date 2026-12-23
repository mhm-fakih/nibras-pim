package com.nibras.pim.web;

import com.nibras.pim.service.AttachmentService;
import com.nibras.pim.service.UrlScrapeService;
import com.nibras.pim.web.dto.RepoFileDto;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Read-only access to a record's files in repositories 1/2/3: list the files, download one,
 * and serve the cover image. Files live only in the repositories — there is no separate
 * attachment store. All disk access is bounded to the record folder.
 */
@RestController
@RequestMapping("/api/attachments/{module}/{id}")
public class AttachmentController {

    private final AttachmentService service;
    private final UrlScrapeService scraper;
    private final com.nibras.pim.service.SlideService slides;
    private final com.nibras.pim.service.MediaLinkService links;

    public AttachmentController(AttachmentService service, UrlScrapeService scraper,
                                com.nibras.pim.service.SlideService slides,
                                com.nibras.pim.service.MediaLinkService links) {
        this.service = service;
        this.scraper = scraper;
        this.slides = slides;
        this.links = links;
    }

    /**
     * A document in the record's folder as slides: its page count, a signed link for its page
     * images ({@code &n=<page>&w=<width>} appended) and one for the file itself.
     */
    public record Slides(String name, int pages, String page, String file) {
    }

    @GetMapping("/slides")
    public Slides slides(@PathVariable String module, @PathVariable long id,
                         @RequestParam(defaultValue = "1") int repo, @RequestParam String path) throws IOException {
        Path file = service.resolveInRepo(module, id, repo, path);
        if (!Files.isRegularFile(file)) throw new ResponseStatusException(NOT_FOUND, "File not found.");
        var deck = slides.deck(file);
        return new Slides(file.getFileName().toString(), deck.pages(), links.link("slide", deck.pdf()), links.link("file", file));
    }

    /** Files in the record's folder across all three repositories. */
    @GetMapping("/files")
    public List<RepoFileDto> files(@PathVariable String module, @PathVariable long id) {
        return service.repoFiles(module, id).stream().map(RepoFileDto::of).toList();
    }

    /** Bytes in the record's folder per repository (1/2/3), nested files included. */
    @GetMapping("/folder-sizes")
    public java.util.Map<Integer, Long> folderSizes(@PathVariable String module, @PathVariable long id) {
        return service.folderSizes(module, id);
    }

    @GetMapping("/file")
    public ResponseEntity<Resource> download(@PathVariable String module, @PathVariable long id,
                                             @RequestParam(defaultValue = "1") int repo,
                                             @RequestParam String path) {
        Path file = service.resolveInRepo(module, id, repo, path);
        if (!Files.isRegularFile(file)) {
            throw new ResponseStatusException(BAD_REQUEST, "File not found.");
        }
        return stream(file);
    }

    /** Upload a file into the record's folder in repository {@code repo} (default 1). */
    @PostMapping("/file")
    public ResponseEntity<Void> upload(@PathVariable String module, @PathVariable long id,
                                       @RequestParam(defaultValue = "1") int repo,
                                       @RequestParam("file") MultipartFile file) {
        service.store(module, id, repo, file);
        return ResponseEntity.noContent().build();
    }

    /**
     * Move (or, with {@code move=false}, copy) a file from repository {@code repo} to repository
     * {@code to}, into the same record's folder there. Answers with the name it now has.
     */
    @PostMapping("/transfer")
    public java.util.Map<String, String> transfer(@PathVariable String module, @PathVariable long id,
                                                  @RequestParam int repo, @RequestParam int to,
                                                  @RequestParam String path,
                                                  @RequestParam(defaultValue = "true") boolean move) {
        return java.util.Map.of("name", service.transfer(module, id, repo, to, path, move));
    }

    /** Delete a file from the record's folder in repository {@code repo} (default 1). */
    @DeleteMapping("/file")
    public ResponseEntity<Void> delete(@PathVariable String module, @PathVariable long id,
                                       @RequestParam(defaultValue = "1") int repo,
                                       @RequestParam String path) {
        service.delete(module, id, repo, path);
        return ResponseEntity.noContent().build();
    }

    /** The record's cover image (cover.<ext>) in repo 1, if present. 404 otherwise. */
    @GetMapping("/cover")
    public ResponseEntity<Resource> cover(@PathVariable String module, @PathVariable long id) {
        Path file = service.cover(module, id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "No cover for this record."));
        return stream(file);
    }

    public record CoverFromUrl(String url) {
    }

    /**
     * Download an image from {@code url} and save it as this record's cover.
     *
     * <p>The companion to {@code POST /api/scrape}: that reads a page's fields before the record
     * exists, this attaches its picture once it does. The download has to happen server-side for
     * the same reason the scrape does — a browser cannot read a cross-origin image as bytes — and
     * carries the same SSRF guard, in {@link UrlScrapeService#fetchImage}.
     */
    @PostMapping("/cover-from-url")
    public ResponseEntity<Void> coverFromUrl(@PathVariable String module, @PathVariable long id,
                                             @RequestBody CoverFromUrl body) {
        UrlScrapeService.FetchedImage image;
        try {
            image = scraper.fetchImage(body == null ? null : body.url());
        } catch (IllegalArgumentException e) {
            // Every rejection is written for a person — a bad URL, a private address, a non-image.
            throw new ResponseStatusException(BAD_REQUEST, e.getMessage(), e);
        }
        service.storeCover(module, id, image.bytes(), image.extension());
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<Resource> stream(Path file) {
        String contentType;
        try {
            contentType = Files.probeContentType(file);
        } catch (IOException e) {
            contentType = null;
        }
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(file.getFileName().toString()).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(contentType != null ? MediaType.parseMediaType(contentType)
                        : MediaType.APPLICATION_OCTET_STREAM)
                .body(new PathResource(file));
    }
}
