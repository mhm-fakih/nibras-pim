package com.nibras.pim.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MediaLinkFolderTest {

    @TempDir
    Path dir;

    private final MediaLinkService links = new MediaLinkService("test-secret-test-secret-test-secret-1234");

    @Test
    void aFolderLinkServesItsFilesAndNothingOutside() throws Exception {
        Files.writeString(dir.resolve("reading-index.html"), "<a href=\"book.html#x\">x</a>");
        Files.writeString(dir.resolve("book.html"), "book");
        Files.writeString(dir.getParent().resolve("outside.txt"), "secret");

        String link = links.folderLink(dir);
        assertTrue(link.startsWith("api/public/media/dir/") && link.endsWith("/"));
        String[] parts = link.split("/");
        long e = Long.parseLong(parts[4]);
        String s = parts[5];

        // The index and the page its relative link points to both open under the same base.
        assertEquals(dir.resolve("reading-index.html"), links.verifyInFolder(dir, e, s, "reading-index.html"));
        assertEquals(dir.resolve("book.html"), links.verifyInFolder(dir, e, s, "book.html"));
        // No climbing out of the folder, no forged signature, no link for another folder.
        assertThrows(ResponseStatusException.class, () -> links.verifyInFolder(dir, e, s, "../outside.txt"));
        assertThrows(ResponseStatusException.class, () -> links.verifyInFolder(dir, e, s + "x", "book.html"));
        assertThrows(ResponseStatusException.class, () -> links.verifyInFolder(dir.getParent(), e, s, "outside.txt"));
        assertThrows(ResponseStatusException.class, () -> links.verifyInFolder(dir, 1, s, "book.html"));
    }
}
