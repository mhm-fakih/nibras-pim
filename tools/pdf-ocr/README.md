# pdf-ocr — make scanned PDFs highlightable (Arabic OCR)

```bash
tools/pdf-ocr/pdf-ocr.sh book.pdf            # Arabic (default)
tools/pdf-ocr/pdf-ocr.sh -l ara+eng a.pdf b.pdf
```

For each PDF:

- **Text layer.** OCRmyPDF (Tesseract) lays invisible text over every scanned page, so any PDF
  viewer can select, search and highlight it. The page images are untouched (`--optimize 0`, no
  PDF/A conversion).
- **Plain text** next to it as `FILE.pdf.ocr.txt`.
- **In place.** The OCR'd PDF replaces the original, which goes to the Trash (`gio trash`) — never
  deleted outright. The file date is kept.
- **Restricted PDFs** (open without a password, but "no copy / no changes / no notes") are saved
  without those flags first: OCRmyPDF refuses encrypted input, and "no notes" would forbid
  highlighting. A PDF that needs a password to open is skipped.
- **Idempotent.** Pages that already have text are skipped.

Accuracy on old Arabic scans is modest (dotted leaders in a table of contents come out as noise) —
good enough to highlight over and search, not a faithful transcription. About 1–2 s per page on
four cores.

## Nemo action

Right-click one or more PDFs → **OCR PDF (Arabic) — make highlightable**. Runs in the background;
a notification when it starts and one when it is done. Log: `~/.cache/nemo-ocr-pdf.log`.

Install:

```bash
cp tools/pdf-ocr/ocr-pdf-nemo.sh tools/pdf-ocr/ocr-pdf.nemo_action ~/.local/share/nemo/actions/
```

Needs `ocrmypdf` and `tesseract-ocr-ara` (`apt install ocrmypdf tesseract-ocr-ara`).
