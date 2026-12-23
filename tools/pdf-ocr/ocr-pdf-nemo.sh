#!/usr/bin/env bash
# Nemo action "OCR PDF (Arabic)": runs pdf-ocr.sh on the selected PDFs in the background, then a
# desktop notification. Install: copy this and ocr-pdf.nemo_action to ~/.local/share/nemo/actions/.
# Full output in the log below.
log="$HOME/.cache/nemo-ocr-pdf.log"
script="$HOME/prj/nibras-pkm/tools/pdf-ocr/pdf-ocr.sh"
mkdir -p "$(dirname "$log")"
n=$#
notify-send -i document-properties "OCR PDF" "Started on $n PDF(s) — a notification follows when done."
(
  echo "=== $(date '+%F %T') $n file(s): $*" >>"$log"
  out="$(mktemp)"
  "$script" "$@" >"$out" 2>&1
  cat "$out" >>"$log"
  summary="$(grep '^done:' "$out" | tail -n1)"
  notify-send -i document-properties "OCR PDF" "${summary:-$(tail -n1 "$out")}. Text next to each PDF as .pdf.ocr.txt; originals in the Trash. Log: $log"
  rm -f "$out"
) </dev/null >/dev/null 2>&1 &
disown
