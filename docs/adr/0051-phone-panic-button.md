# ADR-0051: Phone panic button: Telegram /status and /panic, and a phone Panic page

**Status:** Accepted (2026-12-14; Phase 4, builds on ADR-0020 section 3 and ADR-0050)

## Context
The autopilot now trades by itself on the Delta testnet, and Telegram alerts (ADR-0050) tell
Naveen on his phone when something happens. What he cannot do from the phone is act: the kill
switch (ADR-0023) is a button in the web app on his laptop. ADR-0020 planned the phone version:
a Telegram `/panic` with a 60-second confirm button, and a phone-first `/panic` page that shows
the exposure first. A stray tap on a phone must never close real positions, and a stranger who
finds the bot must never be able to.

## Decision
1. **Commands by long poll, not webhook.** `TelegramCommandListener` calls `getUpdates` with a
   25 s long poll (`tradepilot.alerts.commands.poll-wait`) on its own virtual thread. A webhook
   would need a public HTTPS address, which a laptop does not have. The poll is one outgoing
   request, so a command is seen within a second at no cost, and the scheduler (trade manager,
   alert poller) is never blocked by it. The same bot token and chat id as the alerts are used;
   nothing new goes in `.env`.
2. **Three commands.** `/status` (autopilot state, where orders go, today's result and trade
   count, what is open on Delta with points against the entry), `/panic`, and `/help` (also
   `/start`). The command menu is registered with `setMyCommands` at start-up.
3. **Only the trader's private chat.** A message or press is obeyed only when the chat is
   `private`, its id equals `TELEGRAM_CHAT_ID`, and the sender's id equals the chat id (true for
   a private chat). Anything else is ignored with a WARN log and no answer.
4. **Two steps for /panic.** `/panic` answers with the exposure and two buttons: "Yes, close
   everything" and "No, keep trading". The yes-button carries a random one-time code
   (`PanicConfirmations`, 9 random bytes) that works once and for 60 s (`confirm-for`). Codes
   live in memory only, so after a restart every old button has expired. Commands older than
   2 minutes (`max-age`, typed while the app was off) are ignored. Pressing yes runs the same
   `KillSwitch.kill` as the web button (close positions with reduce-only market orders, cancel
   orders, close again, `KILLED` until a resume takes effect at the next reset) and answers with
   what was closed, what was cancelled and anything that failed.
5. **Which account.** The account that trades on Delta; failing that, the only account. With
   several accounts and none on Delta the bot says so instead of guessing (`CommandAccount`).
6. **Phone Panic page.** A phone-first `/panic` route in the web app (signed in): Delta status
   and exposure first (positions with points, waiting orders), then one big round button that
   must be **held for 2 seconds**, which calls the existing `POST /api/v1/autopilot/kill` and
   shows its summary. A web app manifest lets it be added to the home screen, opening straight
   on the Panic page. No new backend endpoint.
7. **One transport.** All Bot API calls (alerts and commands) go through `TelegramBotApi`, which
   keeps the ADR-0050 secret rules in one place: the token is only in the request path, errors
   carry Telegram's `description` or the exception type, never the URL.

## Alternatives considered
- **Webhook.** Needs a public HTTPS URL and a secret header check; reconsider when the app runs on
  AWS (Phase 6). The handler does not change, only the listener.
- **A bot library (TelegramBots, pengrad).** Four Bot API methods do not justify a dependency;
  the JDK `HttpClient` is enough and we already have it.
- **One-tap panic.** Rejected: a phone in a pocket taps by itself. Telegram gets a confirm
  button, the web page a 2-second hold.
- **Store confirm codes in the database.** Not needed: a code lives 60 s, and losing them on a
  restart is the safe direction (the button expires, nothing is closed).
- **Resume from Telegram.** Left out on purpose: resuming is a loosening and takes effect only at
  midnight anyway; it stays in the app where the trader sees the full picture.
- **Native phone app.** Costs a build pipeline and store accounts (ADR-0020); a Telegram command
  and a home-screen web page cost nothing.

## Consequences
- Telegram allows one reader per bot. A second running copy of the app gets HTTP 409, which is
  logged with what to do. Opening `getUpdates` in a browser while the app runs shows nothing new,
  because the app has already read the updates (credentials.md section 7 says to find the chat id
  before starting the app).
- After a panic the trader gets two messages: the summary of the command, and the kill-switch
  alert from the change feed (ADR-0050), if that alert is on.
- Sleep mode (ADR-0020 section 4) can now end its alerts with a "/panic" hint.
