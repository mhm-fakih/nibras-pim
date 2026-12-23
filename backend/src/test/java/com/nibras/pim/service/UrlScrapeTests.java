package com.nibras.pim.service;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * URL → Resource scraping. Plain unit tests: the service separates fetching from parsing precisely
 * so the interesting half — which is also the half that breaks when a site changes its markup — can
 * be driven from fixture HTML with no network.
 *
 * <p>In the service's own package on purpose: {@code parse} and {@code assertFetchable} stay
 * package-private rather than being widened to public just so a test in another package can reach
 * them.
 */
class UrlScrapeTests {

    private final UrlScrapeService scraper = new UrlScrapeService();

    private UrlScrapeService.Scraped parse(String html) {
        return scraper.parse(Jsoup.parse(html, "https://example.com/a"), URI.create("https://example.com/a"));
    }

    // ------------------------------------------------------- streamed (App Router) pages

    /**
     * A page shaped like the al-akhbar.com article that prompted this: the DOM carries the headline
     * and furniture only, and the article itself arrives as React Server Component flight chunks.
     */
    private static final String STREAMED_PAGE = """
            <html><head><meta property="og:title" content="Streamed headline"></head>
            <body>
              <article><h1>Streamed headline</h1><span>Some byline</span></article>
              <script>self.__next_f.push([1,"3:[\\"$\\",\\"div\\",null,{\\"html\\":\\"<p>%s</p><p>%s</p>\\"}]"])</script>
            </body></html>
            """.formatted(
            "The first paragraph of the article, long enough to be unmistakably real prose "
                    + "rather than a stray caption or a navigation label sitting in the markup.",
            "A second paragraph, so the recovered body is plainly more than one line.");

    @Test
    void recoversAnArticleThatThePageStreamedInsteadOfRendering() {
        var s = parse(STREAMED_PAGE);
        // The DOM alone yields the headline and nothing else — which is the single line that
        // started this.
        assertThat(s.fullText()).contains("The first paragraph of the article");
        assertThat(s.fullText()).contains("A second paragraph");
        assertThat(s.fullText().length()).isGreaterThan(150);
    }

    @Test
    void theRenderedDomStillWinsWhenThereIsOne() {
        // The flight payload also carries navigation and related-article furniture that the DOM
        // pass strips by structure and the streamed pass cannot, so it must stay a fallback.
        var s = parse("""
                <html><body>
                  <article>
                    <p>A properly rendered article paragraph that is comfortably long enough to
                       clear the threshold on its own, so nothing needs recovering here at all.</p>
                    <p>And a second rendered paragraph for good measure.</p>
                  </article>
                  <script>self.__next_f.push([1,"\\"<p>Streamed furniture that must not win</p>\\""])</script>
                </body></html>
                """);
        assertThat(s.fullText()).contains("A properly rendered article paragraph");
        assertThat(s.fullText()).doesNotContain("Streamed furniture");
    }

    @Test
    void aPageWithNeitherStillReportsThatItFoundNothing() {
        var s = parse("<html><body><div><a href=/x>Nav</a></div></body></html>");
        assertThat(s.warnings()).anyMatch(w -> w.contains("No article text found"));
    }

    @Test
    void escapesInTheStreamedPayloadAreDecoded() {
        // Flight chunks are JSON string literals, so \\uXXXX and \\" have to survive the trip — or
        // recovered Arabic comes back as mojibake and the markup as broken tags.
        //
        // The escape is assembled rather than written out: javac resolves \\uXXXX during LEXING,
        // even inside a text block, so a literal one in this source would be a compile error
        // before any test could run.
        String u = "\\" + "u";
        String arabic = u + "0627" + u + "0644" + u + "0639" + u + "0631" + u + "0628" + u + "064a" + u + "0629";
        String payload = "\"<p>" + arabic + " quoted " + "\\" + "\\" + "\\" + "\"word"
                + "\\" + "\\" + "\\" + "\" and enough further text to clear the threshold</p>\"";
        var s = parse("<html><body><article><h1>t</h1></article><script>"
                + "self.__next_f.push([1," + payload + "])</script></body></html>");
        assertThat(s.fullText()).contains("\u0627\u0644\u0639\u0631\u0628\u064a\u0629".replace("x", ""));
        assertThat(s.fullText()).contains("word");
    }

    @Test
    void aVeryLongStreamedChunkDoesNotBlowTheStack() {
        /*
         * The first attempt at this matched flight chunks with "(?:\\\\.|[^"\\\\])*" and died with a
         * StackOverflowError on the very first real page it met: Java's regex engine recurses once
         * per repetition, and these chunks run to thousands of characters. The scan is hand-written
         * and linear now, and this holds it that way — a scraper that crashes on a common page
         * shape is worse than one that returns nothing.
         */
        String prose = "\u0627\u0644\u0646\u0635 ".repeat(4000);   // ~20k chars in one chunk
        String page = "<html><body><article><h1>t</h1></article><script>"
                + "self.__next_f.push([1,\"<p>" + prose + "</p>\"])"
                + "</script></body></html>";
        var s = parse(page);
        assertThat(s.fullText().length()).isGreaterThan(10_000);
    }

    /** A flight text row as a page streams it: {@code id:T<hex UTF-8 byte length>,<text>}. */
    private static String row(String id, String text) {
        return id + ":T" + Integer.toHexString(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                + "," + text;
    }

    /** JSON-escapes a payload piece the way it sits inside {@code __next_f.push([1,"…"])}. */
    private static String push(String piece) {
        return "<script>self.__next_f.push([1,\"" + piece.replace("\\", "\\\\").replace("\"", "\\\"")
                + "\"])</script>";
    }

    @Test
    void takesOnlyTheArticlesOwnTextRowNotTheRelatedPostsOrADuplicate() {
        /*
         * The al-akhbar.com shape behind resource 26125: the article body is a text row, the
         * "related" posts shown inside it are text rows too (and longer), and the article's row
         * appears a second time for the post list. Taking every chunk gave article + two related
         * posts + all three again. Rows run straight into each other with no newline, and a row
         * can be split across two pushes.
         */
        String lead = "أحبط الجمهوريون في مجلس النواب الأميركي، أمس، محاولة مساءلة وزير الدفاع";
        String article = "<p>" + lead + " تمهيداً لعزله.</p><p>الفقرة الثانية من الخبر نفسه.</p>";
        String related = "<p><br />رغم أن المقاومة فاجأت العدوّ بصمودها، مقال آخر تماماً "
                + "يظهر في أسفل الصفحة ونصه أطول من نص الخبر الذي نقرأه.</p>".repeat(3);
        String payload = row("15", article) + row("16", related) + "8b:{\"content\":\"$8f\"}\n"
                + row("8f", article) + row("98", related);
        int cut = payload.indexOf("الثانية");
        String page = "<html><head><meta property=\"og:description\" content=\"" + lead + " تمهيداً\">"
                + "</head><body><article><h1>t</h1></article>"
                + push(payload.substring(0, cut)) + push(payload.substring(cut)) + "</body></html>";

        String text = parse(page).fullText();

        assertThat(text).startsWith(lead).contains("الفقرة الثانية من الخبر نفسه.")
                .doesNotContain("رغم أن المقاومة");
        assertThat(text.indexOf(lead)).isEqualTo(text.lastIndexOf(lead));
    }

    @Test
    void textRowsAreDelimitedByTheirByteLengthNotByCharacters() {
        // Two-byte Arabic letters: a char count would run into the next row's head.
        String payload = row("1", "<p>نص</p>") + row("2", "<p>آخر</p>");
        assertThat(scraper.textRows(payload)).containsExactly("<p>نص</p>", "<p>آخر</p>");
    }

    // ------------------------------------------------------------------ extraction

    @Test
    void takesTitleAuthorPublisherDescriptionAndYearFromMetadata() {
        var s = parse("""
                <html><head>
                  <title>Ignored — og wins</title>
                  <meta property="og:title" content="The Real Headline">
                  <meta name="author" content="Jane Q. Author">
                  <meta property="og:site_name" content="The Publisher">
                  <meta property="og:description" content="A short summary.">
                  <meta property="article:published_time" content="2021-04-05T10:00:00Z">
                </head><body><article><p>Body text long enough to count as an article, several words over.</p></article></body></html>
                """);

        assertThat(s.title()).isEqualTo("The Real Headline");
        assertThat(s.author()).isEqualTo("Jane Q. Author");
        assertThat(s.publisher()).isEqualTo("The Publisher");
        assertThat(s.shortDescription()).isEqualTo("A short summary.");
        assertThat(s.resourceYear()).isEqualTo("2021");
    }

    @Test
    void readsSchemaOrgAuthorWhetherItIsAStringOrAnObject() {
        String flat = """
                <html><head><script type="application/ld+json">
                {"@type":"Article","headline":"H","author":"Flat Author","datePublished":"2019-02-02"}
                </script></head><body><p>x</p></body></html>""";
        String nested = """
                <html><head><script type="application/ld+json">
                {"@type":"Article","author":{"@type":"Person","name":"Nested Author"}}
                </script></head><body><p>x</p></body></html>""";

        assertThat(parse(flat).author()).isEqualTo("Flat Author");
        assertThat(parse(flat).resourceYear()).isEqualTo("2019");
        assertThat(parse(nested).author()).isEqualTo("Nested Author");
    }

    @Test
    void fallsBackToTheDocumentTitleAndTheHostWhenThereIsNoMetadata() {
        var s = parse("<html><head><title>Just A Title</title></head><body><p>hello</p></body></html>");

        assertThat(s.title()).isEqualTo("Just A Title");
        // The host is a better publisher guess than nothing, minus the www. noise.
        assertThat(s.publisher()).isEqualTo("example.com");
    }

    /** The core of the request: the article, without the furniture around it. */
    @Test
    void keepsTheArticleAndDropsNavHeaderFooterAndComments() {
        var s = parse("""
                <html><body>
                  <header><h1>Site Name</h1></header>
                  <nav><a href="/1">Home</a><a href="/2">About</a><a href="/3">Contact</a></nav>
                  <article>
                    <h1>Article Heading</h1>
                    <p>First paragraph of the actual article, with enough words to be real prose.</p>
                    <p>Second paragraph, also prose.</p>
                  </article>
                  <aside class="related"><a href="/x">Related thing</a></aside>
                  <div id="comments"><p>A reader comment that must not be imported.</p></div>
                  <footer><p>Copyright notice</p></footer>
                </body></html>
                """);

        assertThat(s.fullText()).contains("First paragraph of the actual article");
        assertThat(s.fullText()).contains("Second paragraph");
        assertThat(s.fullText())
                .doesNotContain("Home").doesNotContain("About")
                .doesNotContain("Related thing")
                .doesNotContain("reader comment")
                .doesNotContain("Copyright notice");
    }

    @Test
    void emitsMarkdownBecauseTheFullTextFieldIsEditedAsMarkdown() {
        var s = parse("""
                <html><body><article>
                  <h2>A Section</h2>
                  <p>Prose paragraph here for the article body.</p>
                  <ul><li>first item</li><li>second item</li></ul>
                  <blockquote>a quotation</blockquote>
                </article></body></html>
                """);

        assertThat(s.fullText()).contains("## A Section");
        assertThat(s.fullText()).contains("- first item").contains("- second item");
        assertThat(s.fullText()).contains("> a quotation");
    }

    /**
     * A page with no semantic markup at all — the common case on older sites. The densest block
     * wins, scored by text minus link text, which is what separates prose from a menu column.
     */
    @Test
    void findsTheArticleByTextDensityWhenThereIsNoArticleTag() {
        var s = parse("""
                <html><body>
                  <div class="menu"><a href="/a">One</a><a href="/b">Two</a><a href="/c">Three</a>
                    <a href="/d">Four</a><a href="/e">Five</a><a href="/f">Six</a></div>
                  <div class="body-copy"><p>%s</p></div>
                </body></html>
                """.formatted("Real article prose repeated to give it weight. ".repeat(12)));

        assertThat(s.fullText()).contains("Real article prose");
        assertThat(s.fullText()).doesNotContain("Three");
    }

    @Test
    void saysWhatItCouldNotFindRatherThanFailingSilently() {
        var s = parse("<html><head><title>T</title></head><body></body></html>");

        assertThat(s.warnings()).anySatisfy(w -> assertThat(w).contains("No article text"));
        assertThat(s.warnings()).anySatisfy(w -> assertThat(w).contains("No author"));
    }

    @Test
    void unescapesEntitiesAndCollapsesWhitespaceInMetadata() {
        var s = parse("""
                <html><head><meta property="og:title" content="Caf&eacute;   &amp;   Co.
                  Continued"></head><body><p>x</p></body></html>
                """);

        assertThat(s.title()).isEqualTo("Café & Co. Continued");
    }

    // ------------------------------------------------------------------ cover image

    @Test
    void takesTheSocialPreviewImageAsTheCover() {
        var s = parse("""
                <html><head>
                  <meta property="og:image" content="https://cdn.example.com/lead.jpg">
                </head><body><article><p>Prose.</p><img src="/inline.png"></article></body></html>
                """);

        // og:image is the publisher's own answer to "which picture represents this page", so it
        // beats anything found by scanning the body.
        assertThat(s.imageUrl()).isEqualTo("https://cdn.example.com/lead.jpg");
        assertThat(s.warnings()).noneSatisfy(w -> assertThat(w).contains("cover image"));
    }

    @Test
    void resolvesRelativeAndProtocolRelativeImageUrls() {
        assertThat(parse("""
                <html><head><meta property="og:image" content="/img/lead.jpg"></head>
                <body><p>x</p></body></html>""").imageUrl())
                .isEqualTo("https://example.com/img/lead.jpg");

        // URI.resolve leaves "//host/path" schemeless, which is unusable outside a browser.
        assertThat(parse("""
                <html><head><meta name="twitter:image" content="//cdn.example.com/lead.jpg"></head>
                <body><p>x</p></body></html>""").imageUrl())
                .isEqualTo("https://cdn.example.com/lead.jpg");
    }

    /**
     * With no preview metadata the body is scanned — and most {@code <img>} tags in a page are not
     * illustrations. The junk has to be stepped over rather than taken because it comes first.
     */
    @Test
    void skipsSpritesAvatarsAndTinyImagesWhenScanningTheArticle() {
        var s = parse("""
                <html><body><article>
                  <img src="/assets/logo.png">
                  <img src="/i/avatar-42.jpg">
                  <img src="/t/thumb.jpg" width="80" height="60">
                  <img data-src="/photos/the-real-one.jpg" width="1200">
                  <p>Prose long enough to make this the article element.</p>
                </article></body></html>
                """);

        assertThat(s.imageUrl()).isEqualTo("https://example.com/photos/the-real-one.jpg");
    }

    @Test
    void readsTheFirstSrcsetCandidateWhenThereIsNoPlainSrc() {
        var s = parse("""
                <html><body><article>
                  <img srcset="/p/small.jpg 480w, /p/large.jpg 1200w">
                  <p>Prose long enough to make this the article element.</p>
                </article></body></html>
                """);

        assertThat(s.imageUrl()).isEqualTo("https://example.com/p/small.jpg");
    }

    @Test
    void saysWhenThereIsNoCoverImageRatherThanLeavingItUnexplained() {
        var s = parse("<html><head><title>T</title></head><body><p>text</p></body></html>");

        assertThat(s.imageUrl()).isEmpty();
        assertThat(s.warnings()).anySatisfy(w -> assertThat(w).contains("No cover image"));
    }

    // ------------------------------------------------------------------ SSRF guard

    /**
     * The endpoint makes the SERVER fetch a URL the user chose, so it can reach things the browser
     * cannot: loopback, the LAN, and cloud metadata endpoints. Each of these must be refused.
     */
    @Test
    void refusesToFetchPrivateAndLocalAddresses() {
        for (String url : new String[]{
                "http://127.0.0.1:8081/api/users",
                "http://localhost/",
                "http://[::1]/",
                "http://169.254.169.254/latest/meta-data/",   // cloud metadata
                "http://10.0.0.5/",
                "http://192.168.1.1/",
                "http://172.16.0.1/",
        }) {
            assertThatThrownBy(() -> scraper.assertFetchable(url))
                    .as("must refuse %s", url)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void refusesSchemesThatAreNotHttp() {
        // file: would read the server's own disk; the others are equally not web pages. These parse
        // as valid URIs, so they reach the scheme check and get its specific message.
        for (String url : new String[]{"file:///etc/passwd", "ftp://example.com/x", "jar:file:///x!/y",
                "gopher://example.com/"}) {
            assertThatThrownBy(() -> scraper.assertFetchable(url))
                    .as("must refuse %s", url)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("http");
        }
        // A data: URL carrying markup doesn't even parse as a URI, so it is refused one step
        // earlier with a different message. Asserted separately: what matters is that it is
        // refused, not which of the two guards catches it.
        assertThatThrownBy(() -> scraper.assertFetchable("data:text/html,<h1>x</h1>"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesRubbishInputWithAnActionableMessage() {
        assertThatThrownBy(() -> scraper.assertFetchable("")).hasMessageContaining("No URL");
        assertThatThrownBy(() -> scraper.assertFetchable(null)).hasMessageContaining("No URL");
        assertThatThrownBy(() -> scraper.assertFetchable("http://")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void allowsAnOrdinaryPublicUrl() {
        assertThatCode(() -> scraper.assertFetchable("https://example.com/some/article"))
                .doesNotThrowAnyException();
    }

    // ------------------------------------------------------- pasted pages (no fetch)

    @Test
    void pastedHtmlIsParsedWithItsCanonicalLinkWhenNoUrlIsGiven() {
        String html = """
                <html><head><title>T | Site</title>
                <link rel="canonical" href="https://example.org/policy/piece">
                <meta property="og:title" content="Pasted headline">
                <meta name="author" content="A. Writer">
                <meta property="og:image" content="/img/cover.jpg"></head>
                <body><article><p>%s</p></article></body></html>
                """.formatted("Body text of the pasted article. ".repeat(20));
        UrlScrapeService.Scraped s = scraper.scrapePasted("", html, null);
        assertThat(s.url()).isEqualTo("https://example.org/policy/piece");
        assertThat(s.title()).isEqualTo("Pasted headline");
        assertThat(s.author()).isEqualTo("A. Writer");
        assertThat(s.imageUrl()).isEqualTo("https://example.org/img/cover.jpg");
        assertThat(s.fullText()).contains("Body text of the pasted article.");
    }

    @Test
    void pastedPlainTextUsesItsFirstLineAsTheTitle() {
        UrlScrapeService.Scraped s = scraper.scrapePasted("https://example.org/x",
                null, "\n  Can it work?\r\nFirst paragraph here.\n\nSecond paragraph.\n");
        assertThat(s.title()).isEqualTo("Can it work?");
        assertThat(s.url()).isEqualTo("https://example.org/x");
        assertThat(s.fullText()).contains("First paragraph here.").contains("Second paragraph.");
    }

    @Test
    void pastedPageNeedsSomethingAndAnHttpLink() {
        assertThatThrownBy(() -> scraper.scrapePasted("https://example.org/x", " ", null))
                .hasMessageContaining("Nothing was pasted");
        assertThatThrownBy(() -> scraper.scrapePasted("", "<p>no link anywhere</p>", null))
                .hasMessageContaining("URL");
        assertThatThrownBy(() -> scraper.scrapePasted("file:///etc/passwd", "<p>x</p>", null))
                .hasMessageContaining("http");
    }

    @Test
    void authorComesFromTheProfileLinkNotATaglineByline() {
        UrlScrapeService.Scraped s = parse("""
                <html><body><p class="byline">Views on the United States, Israel, and Outside Powers</p>
                <h1>Can Federalism Work?</h1><div> by <a href="/experts/robert-rabil-0">Robert Rabil</a></div>
                </body></html>""");
        assertThat(s.author()).isEqualTo("Robert Rabil");
    }

    @Test
    void authorFromAPlainByLine() {
        UrlScrapeService.Scraped s = parse("<html><body><h1>T</h1><div>by Jane Doe</div></body></html>");
        assertThat(s.author()).isEqualTo("Jane Doe");
    }
}
