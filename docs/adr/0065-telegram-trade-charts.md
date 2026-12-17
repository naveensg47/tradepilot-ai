# ADR-0065: Chart picture with Telegram trade alerts

**Status:** Accepted (2026-12-15; daily idea approved by Naveen)

## Context
"Trade opened" and "Trade closed" alerts (ADR-0050) were text only: entry, stop, final target,
size. On a phone, a trader understands a trade at a glance from a chart, not from four numbers.
Naveen approved a chart image on trade open and close showing entry, stop and TP1-3, plus a
one-line reason.

## Decision
1. **Draw on the server with Java2D.** `TradeChartRenderer` (notification.chart, pure) draws a
   1200×675 PNG in the app's dark chart style: candles, a red risk zone (entry to stop) and a green
   reward zone (entry to the furthest target) from the entry onwards, labelled lines for Entry,
   Stop, TP1-TP3 and Exit, a triangle at the entry and a dot at the exit, a title, the time in IST,
   and "Why: …" at the bottom.
2. **Data from the audit tables.** The alert feed's trade-step query now joins `signal` (targets 1-3)
   and `analysis_run.ai_judgement` (the AI's one-sentence summary, else its reasoning), plus the
   trade's open and close times. No migration.
3. **Candles that fit.** `TradeChartAttacher` reads stored candles: 48 before the entry, then up to
   the exit; 5m candles, or 15m / 1h / 4h when a long trade would need more than 160.
4. **Send as a photo.** `AlertChannel.sendPhoto` (default: text only); `TelegramChannel` uploads it
   with `sendPhoto` as multipart, the alert text as caption (over 1024 characters: first line as
   caption, then the full text as a message).
5. **A picture never costs an alert.** Any drawing problem (no candles, no fonts) logs a warning
   and the text goes out alone; a refused photo is resent as text; only a network problem is
   retried like any alert. The text itself now lists TP1-3 and "Why: …" too.
6. **Settings** `tradepilot.alerts.chart.*` (enabled via `TRADEPILOT_ALERT_CHARTS_ENABLED`,
   bars-before, max-bars, width, height). The Docker image installs DejaVu fonts.

## Alternatives considered
- **Headless browser screenshot of the app's chart (Playwright/Chromium).** Same look as the app,
  but adds ~300 MB and a browser process to the server for one picture per trade.
- **Charting library (JFreeChart, XChart).** Another dependency for a picture with one chart type;
  Java2D is in the JDK and the drawing code is ~300 lines that are easy to read.
- **QuickChart / image API.** Sends trade data to a third party, needs the internet and may cost.

## Consequences
- Two pictures per trade (open, close) of ~40-60 KB each; well inside Telegram's limits.
- Target-hit alerts stay text only (they come often and the picture adds little).
- If fonts are missing on a bare server, alerts silently fall back to text, with a warning in the
  log ("Chart for trade … could not be drawn").

## Amendment 1 (2026-12-16, IR-06/07): bounded captions and per-part delivery

Sprint 00 found two delivery gaps:

- **F04:** a long alert's caption was its first line, uncut. A first line over 1024 characters made
  Telegram refuse the picture. `Captions` now cuts on a user-visible character boundary
  (`BreakIterator` character instance), so an emoji, surrogate pair or accent is never split, and
  marks the cut with "…". The 4000-character message cut uses the same rule.
- **B00-10 / F05:** `TelegramChannel.sendPhoto` sent the picture and then, for a long text, the full
  text itself. When the text failed with a network error the poller retried the whole alert and the
  trader got the chart twice. Each call to the channel is now one acknowledged part.
  `AlertService` sends the parts (picture, then the full text when it did not fit) and records each
  in a `DeliveryReceipt`; `AlertPoller` keeps the receipt for the row while it is retried, so a
  retry sends only what is missing.

Delivery stays **at least once**: receipts live in memory beside the retry counter, so after a
restart a half-delivered alert can be sent once more, and a message whose acknowledgement was
lost can be repeated. Exactly-once remote delivery is not promised. A persisted receipt table was
considered; it needs a migration and was left out while V42 is in flight (see
`docs/development-tracker.md`).
