#!/usr/bin/env bash
# Rebuilds the Word design documents from their Markdown sources and Mermaid diagrams.
#
#   docs/design/src/*.md          text of each document (edit these, not the .docx)
#   docs/design/diagrams/*.mmd    diagram sources -> *.png
#   docs/design/tools/make_wireframes.py -> docs/design/wireframes/*.svg -> *.png
#   docs/design/*.docx            generated Word files (committed so they can be read on GitHub/Word)
#
# Needs: pandoc 3.x, Node 18+ (for Mermaid CLI via npx), Python 3 and Chrome/Chromium (wireframes).
# All are free.
# Usage: docs/design/tools/build-docs.sh            (renders diagrams, then builds .docx)
#        SKIP_DIAGRAMS=1 docs/design/tools/build-docs.sh   (text-only change)
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
design="$here/.."

if [[ "${SKIP_DIAGRAMS:-0}" != "1" ]]; then
  "$here/render-diagrams.sh"
  "$here/render-wireframes.sh"
fi

build() {
  local src="$1" out="$2"
  echo "build $(basename "$src") -> $(basename "$out")"
  (cd "$design/src" && pandoc "$src" \
    --from markdown --to docx \
    --reference-doc "$here/reference.docx" \
    --lua-filter "$here/docx-filter.lua" \
    --number-sections \
    --resource-path "$design/src" \
    -o "$out")
  # Drop ZIP folder entries: Word has refused files with them when opened through cloud services.
  zip -q -d "$out" '*/' >/dev/null 2>&1 || true
}

build architecture-hld.md "$design/TradePilot-Architecture-HLD.docx"
build technical-design.md "$design/TradePilot-Technical-Design.docx"
build ui-design.md "$design/TradePilot-UI-Sitemap-Wireframes.docx"
echo "done"
