#!/usr/bin/env bash
# Renders every Mermaid source in docs/design/diagrams/*.mmd to a PNG next to it.
# Needs Node 18+ (npx downloads @mermaid-js/mermaid-cli on first run; it is open source).
# If Chrome cannot be found, set PUPPETEER_EXECUTABLE_PATH to a local Chrome/Chromium binary.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
diagrams="$here/../diagrams"
for src in "$diagrams"/*.mmd; do
  out="${src%.mmd}.png"
  echo "render $(basename "$src") -> $(basename "$out")"
  npx --yes @mermaid-js/mermaid-cli@11 \
    -i "$src" -o "$out" \
    -c "$here/mermaid-config.json" -p "$here/puppeteer.json" \
    -b white -s 2 -w 1400 --quiet
done
