#!/usr/bin/env bash
# pdf-ocr.sh — make scanned PDFs selectable / highlightable by OCR (Arabic by default).
#
#   pdf-ocr.sh [-l LANGS] [-j JOBS] FILE.pdf...
#
# For each PDF:
#   * OCRmyPDF lays an invisible text layer over every scanned page, so a PDF viewer can select,
#     search and highlight it. The page images are left exactly as they were.
#   * The recognised text is written next to it as FILE.pdf.ocr.txt.
#   * The OCR'd PDF replaces the original in place; the original goes to the Trash (gio trash),
#     so it can be restored. Nothing is deleted outright.
#   * Pages that already carry text are skipped (--skip-text), so a second run is harmless.
#   * A PDF that opens without a password but carries restriction flags (no copy / change / notes)
#     is first saved without them — OCRmyPDF refuses encrypted input, and "no notes" would forbid
#     the highlighting this is for. One that needs a password to open is skipped.
#
# Accuracy on old Arabic scans is modest — the point is a text layer good enough to highlight
# over and search, plus a rough plain-text copy, not a faithful transcription.
#
# Needs: ocrmypdf, tesseract with the language data (ara: tesseract-ocr-ara), gio.
set -uo pipefail

LANGS="ara"
JOBS="$(nproc 2>/dev/null || echo 2)"
while getopts "l:j:h" o; do
  case "$o" in
    l) LANGS="$OPTARG" ;;
    j) JOBS="$OPTARG" ;;
    *) sed -n '2,17p' "$0" | sed 's/^# \{0,1\}//'; exit 2 ;;
  esac
done
shift $((OPTIND - 1))
[ $# -gt 0 ] || { echo "usage: $0 [-l LANGS] [-j JOBS] FILE.pdf..." >&2; exit 2; }
command -v ocrmypdf >/dev/null || { echo "ocrmypdf not found (apt install ocrmypdf)" >&2; exit 1; }

ok=0; failed=0
for pdf in "$@"; do
  case "${pdf,,}" in *.pdf) ;; *) echo "skip (not a PDF): $pdf"; continue ;; esac
  [ -f "$pdf" ] || { echo "skip (missing): $pdf"; failed=$((failed+1)); continue; }
  dir="$(dirname "$pdf")"
  tmp="$(mktemp -p "$dir" --suffix=.pdf .ocr-XXXXXX)"   # same folder: the final mv is a rename
  side="$pdf.ocr.txt"
  echo "==> OCR ($LANGS): $pdf"
  src="$pdf"
  python3 - "$pdf" "$tmp.in.pdf" <<'PY'
import sys, pikepdf
try:
    pdf = pikepdf.open(sys.argv[1])
except pikepdf.PasswordError:
    sys.exit("needs a password to open")
if not pdf.is_encrypted:
    sys.exit(3)                        # nothing to do: OCR the file itself
pdf.save(sys.argv[2])                  # saved without the restriction flags
PY
  prc=$?
  if [ $prc -eq 0 ]; then
    src="$tmp.in.pdf"                  # the unrestricted copy
  elif [ $prc -ne 3 ]; then
    echo "!! cannot read: $pdf"; rm -f "$tmp" "$tmp.in.pdf"; failed=$((failed+1)); continue
  fi
  # --output-type pdf: keep the PDF as it is (no PDF/A conversion, which re-encodes images).
  # --optimize 0: don't recompress the page images either.
  ocrmypdf -l "$LANGS" --skip-text --output-type pdf --optimize 0 -j "$JOBS" \
           --sidecar "$tmp.txt" "$src" "$tmp"
  rc=$?
  rm -f "$tmp.in.pdf"
  # 6 = "already has text" — every page skipped: nothing to replace, but still a success.
  if [ $rc -ne 0 ] && [ $rc -ne 6 ]; then
    echo "!! OCR failed ($rc): $pdf"; rm -f "$tmp" "$tmp.txt"; failed=$((failed+1)); continue
  fi
  if [ $rc -eq 0 ]; then
    touch -r "$pdf" "$tmp"                      # keep the file's date
    chmod --reference="$pdf" "$tmp"             # and its permissions (mktemp makes it 600)
    if gio trash "$pdf"; then
      mv "$tmp" "$pdf"
    else
      echo "!! could not move the original to the Trash; the OCR'd copy is $tmp"
      failed=$((failed+1)); continue
    fi
  else
    rm -f "$tmp"
  fi
  # Tesseract's page separators are form feeds; keep them as a blank line between pages.
  [ -s "$tmp.txt" ] && tr '\f' '\n' < "$tmp.txt" > "$side"
  rm -f "$tmp.txt"
  echo "    text: $side ($(wc -w < "$side" 2>/dev/null || echo 0) words)"
  ok=$((ok+1))
done
echo "done: $ok OCR'd, $failed failed"
[ "$failed" -eq 0 ]
