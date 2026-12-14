# Telegram alerts (ADR-0049, Phase 4)

## What changed
The app now sends short messages to your Telegram: trade opened, target reached, trade closed
(result after fees and points), ready trade waiting or fired, the 06:30 morning report, safety
stops (kill switch, daily limit, cooldown, trading allowed again) and Delta or live-price
problems that last over a minute. Each kind can be switched on or off in Settings › Alerts.
Setup: docs/setup/credentials.md section 7.

## Flow
```
Trading code (unchanged) writes its audit rows as before:
  trade_event + trade | discipline_event | ready_trade | daily_review
                 │
AlertPoller (every 5 s, notification module)
  cursor per source (alert_cursor, V29) ──► JdbcAlertFeed: rows after the cursor, oldest first
  AlertComposer: row ──► plain-language Alert (or nothing)
  AlertService: switch on? (alert_preference, V29) ──► AlertChannel (TelegramChannel)
  sent / switched off / not an alert ──► move the cursor
  failed, may pass  ──► hold, try again next pass (max 5), then skip with an ERROR log

OutageWatcher (every 15 s)
  ExchangeSyncStatus.problem(account) + LatencyWatchdog.health()
  problem for 60 s ──► "New trades paused: ..."   cleared ──► "Back to normal ..."
```

## Concepts
- **Change feed / transactional outbox.** Instead of each piece of trading code calling "send an
  alert", the alert side follows the tables the trading code already writes in its own
  transaction. Nothing is sent for a change that was rolled back, nothing is lost on a crash
  (the cursor is in the database), and trading code stays free of alert logic. This is the same
  idea as the "outbox pattern" in microservices, done inside one database.
- **Cursor (high-water mark).** For each source the poller stores the id of the last row it
  handled. Next pass it asks for `id > cursor`. Ready trades fire long after they are armed, so
  "fired" uses a cursor on `(closed_at, id)`: PostgreSQL compares row values left to right.
- **At-least-once vs at-most-once.** The cursor is saved after each send. A crash between the
  send and the save can repeat one message after a restart; it can never lose one. For a phone
  alert, a rare duplicate is better than a missed stop-loss.
- **Retryable vs permanent errors.** HTTP 429 (too many requests) and 5xx may pass; 400/401/403
  (wrong chat, bad token, blocked bot) will not, so they are skipped at once.
- **Debounce.** A problem must last 60 s before it is reported, so a 10-second reconnect does not
  buzz your phone. "Back to normal" is only sent after a reported problem.
- **Ports and adapters again.** `AlertChannel` is the port; `TelegramChannel` is one adapter. An
  email or phone-push adapter would be another class, nothing else changes.
- **Secrets in URLs.** Telegram puts the token in the URL path, and Java exceptions often print
  the URL. So errors report only the exception type or Telegram's own `description`, and the
  settings record overrides `toString()` to hide the token.
- **Plain text on purpose.** Telegram's Markdown/HTML modes need escaping; a stray `_` from the AI
  would make Telegram refuse the message. Plain text cannot fail that way.

## How to explore
1. Set up the bot (credentials.md section 7), restart, and look for `Telegram alerts set up`.
2. Postman: Alerts > Settings (GET), Alerts > Send test message (POST). Switch "Ready trade
   waiting" on with Alerts > Switch alerts (PUT) to see every armed trade.
3. Set `logging.level.ai.tradepilot.notification: DEBUG` to see each alert decision.
4. In psql: `SELECT * FROM alert_cursor;` shows where each source stands;
   `SELECT * FROM alert_preference;` shows the switches you changed.
5. Read `AlertComposerTest` for every message's exact wording, and `AlertPollerTest` for the
   retry rules.
