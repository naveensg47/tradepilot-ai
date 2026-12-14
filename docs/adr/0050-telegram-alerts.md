# ADR-0050: Telegram alerts from a change feed over the audit tables

**Status:** Accepted (2026-12-14; starts Phase 4)

## Context
Naveen does not watch the app all day. He wants a push message on his phone when something
happens: a trade opens, a target is reached, a trade closes, a ready trade is armed or fires, the
06:30 morning report is written, a safety stop triggers (kill switch, daily limit, cooldown), or
new trades pause because Delta or live prices have a problem. It must be free, short, in plain
words, safe with secrets, and he must be able to switch each kind on or off.

## Decision
1. **Telegram Bot API, free, no SDK.** One HTTPS `POST /bot<token>/sendMessage` per alert with
   the JDK `HttpClient`. Plain text only (no `parse_mode`), so text from the AI or the exchange
   can never break formatting or inject links. Link previews off.
2. **One bot, one chat, from `.env`.** `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID`
   (`tradepilot.alerts.telegram.*`). Setup steps: docs/setup/credentials.md section 7. With
   either missing the app runs as before and simply sends nothing.
3. **Change feed, not calls from the trading code.** A new `notification` module reads, never
   writes, the append-only tables other modules already keep: `trade_event` (with `trade`),
   `discipline_event`, `ready_trade`, `daily_review`. `AlertPoller` checks them every 5 s, turns
   new rows into alerts (`AlertComposer`) and stores how far it got per source in
   `alert_cursor` (Flyway V29). Trading code has no alert call at all, so a slow or failing
   Telegram can never delay or break a trade.
4. **Delivery rules.** The cursor moves past a row once its alert is sent, switched off or not
   needed. A failure that may pass (network, HTTP 429, 5xx) holds that source and is retried next
   pass, up to 5 tries; a permanent one (wrong chat, bad token) is logged as an error and
   skipped, so one bad message never blocks the rest. The very first start begins at the present:
   old events are never replayed.
5. **Outages are watched, not read.** Delta sync problems (reconciliation) and the latency
   watchdog's price pause are in-memory states. `OutageWatcher` checks them every 15 s and only
   reports a problem that lasts 60 s (`outage-min-duration`), then "back to normal" when it
   clears.
6. **Per-type switches in Settings.** Eight types (`AlertType`), stored in `alert_preference`
   (V29); no row means the type's default. "Ready trade waiting" is off by default because the AI
   can arm several an hour; all others are on. API: `GET/PUT /api/v1/alerts/settings`,
   `POST /api/v1/alerts/test` (sends a test message whatever the switches say).
7. **Secret safety.** The token is only part of the request path. Error messages carry Telegram's
   own `description` or the exception type, never the URL. `AlertSettings.Telegram.toString()`
   hides the token. The log says "Telegram alerts set up" or "not set up".
8. **What is an alert.** First fill only ("Trade opened"); target hits are the trade manager's
   "Target N (price) reached at price." notes; every close with its result after fees and points;
   kill switch; `LOCKED_FOR_DAY`, `COOLDOWN`, and `ACTIVE` after one of those or `KILLED`. Routine
   news blackouts and short price pauses are not alerts.

## Alternatives considered
- **Spring events published by the trading code.** Rejected: every call site (trade manager,
  reconciler, order placer, discipline engine, ready-trade firer) would change, an event published
  in a rolled-back transaction can still be sent, and an event is lost on a crash unless an
  outbox table is added anyway.
- **An outbox table written by each module.** Correct, but the audit tables already are an
  outbox: append-only, ordered by id, written in the same transaction as the change. Reading them
  needs no change to trading code.
- **Telegram webhooks / a bot library.** Not needed: the bot only sends. Polling `getUpdates` or a
  webhook would only matter for commands from the phone (a later idea).
- **Email or web push.** Email is slow and lands in spam; web push needs a service worker and a
  browser kept signed in. Telegram is free, instant and already on his phone.
- **Per-user chats linked with a /start code.** Deferred: the app has one trader. When more join,
  a "Connect Telegram" button can store each user's chat id instead of the `.env` value.

## Consequences
- Alerts arrive about 5 s after the event (the poll), which is fine for a phone message.
- The notification module knows the column names of four audit tables. They are stable, have
  Flyway history and integration tests (`AlertFlowIT`); a column change there must update
  `JdbcAlertFeed`.
- Target-hit alerts depend on the trade manager's note wording. `AlertComposerTest` pins the
  format; if the wording changes, the alert is not sent (never a wrong alert).
- All users' trades go to the one configured chat. Fine for one trader; per-user chats come with
  multi-user.
