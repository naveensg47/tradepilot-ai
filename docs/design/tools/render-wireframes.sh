#!/usr/bin/env bash
# Generates the page wireframes (SVG) and renders each to a PNG for the Word document.
#
# Uses the same headless Chrome/Chromium the Mermaid step already needs, so there is nothing new to
# install. Chrome is found from $CHROME, then $PUPPETEER_EXECUTABLE_PATH, then common install paths.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
wireframes="$here/../wireframes"

python3 "$here/make_wireframes.py"

chrome="${CHROME:-${PUPPETEER_EXECUTABLE_PATH:-}}"
if [[ -z "$chrome" ]]; then
  for c in google-chrome google-chrome-stable chromium chromium-browser \
           "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" \
           "/c/Program Files/Google/Chrome/Application/chrome.exe"; do
    if command -v "$c" >/dev/null 2>&1 || [[ -x "$c" ]]; then chrome="$c"; break; fi
  done
fi
if [[ -z "$chrome" ]]; then
  echo "No Chrome found: set CHROME or PUPPETEER_EXECUTABLE_PATH" >&2
  exit 1
fi

for svg in "$wireframes"/*.svg; do
  png="${svg%.svg}.png"
  echo "render $(basename "$svg") -> $(basename "$png")"
  url="file://$svg"
  # Git Bash on Windows: Chrome needs a C:/... path, not /c/...
  if command -v cygpath >/dev/null 2>&1; then url="file:///$(cygpath -m "$svg")"; fi
  # Each wireframe is 1280x800; scale 2 keeps text sharp when Word shrinks it to page width.
  "$chrome" --headless --no-sandbox --disable-gpu --hide-scrollbars --force-device-scale-factor=2 \
    --window-size=1280,800 --screenshot="$png" "$url" >/dev/null 2>&1
done
