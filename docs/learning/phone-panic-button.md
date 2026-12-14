# Phone panic button (ADR-0051, Phase 4)

## What changed
From your phone you can now ask the Telegram bot `/status` (is the autopilot on, today's result,
what is open) and `/panic` (close everything and stop the autopilot, after a "Yes, close
everything" button that works once, for 60 seconds). The web app also has a phone-first **Panic**
page: what is open first, then one big button you hold for 2 seconds. Add it to your home screen
and it opens straight on that page. Both use the same kill switch as the web button.

## Flow
```
Your phone (Telegram)                      Backend (notification module)
  /panic  ───────────────────────────────► TelegramCommandListener (long poll, own thread)
                                             TelegramUpdates.read(json) ──► Incoming.Command
                                             CommandHandler.handle
                                               private chat + your chat id? else ignore
                                               sent in the last 2 min?    else ignore
                                               PanicConfirmations.issue() ──► one-time code
  ◄── exposure + [Yes, close everything]     (AccountReport.exposure)
      [No, keep trading]
  press Yes ─────────────────────────────► Incoming.ButtonPress("panic:<code>")
                                               code known and < 60 s old? (used up either way)
                                               KillSwitch.kill(account) (risk module, unchanged)
  ◄── "Everything stopped … Closed … Cancelled … Problems"
```

## Concepts
- **Long polling.** The app asks Telegram "anything new after update N?" and Telegram holds the
  request open for up to 25 s until something arrives. It feels instant, needs no public address
  (unlike a webhook), and is just one outgoing HTTPS call. The `offset` tells Telegram which
  updates we have seen; asking with a higher offset makes Telegram forget the older ones.
- **Port and adapter again.** `CommandHandler` holds the rules and talks to a `BotReplies` port.
  `TelegramCommandListener` is the adapter that turns those calls into Bot API requests. Tests
  give the handler a `FakeReplies` and never touch HTTP. A WhatsApp or SMS adapter would be a
  second implementation of the same port.
- **Sealed interfaces and pattern matching.** `Incoming` is `sealed`: it can only be a `Command`
  or a `ButtonPress`. `switch (incoming) { case Incoming.Command c -> …; case
  Incoming.ButtonPress p -> …; }` needs no `default`, and the compiler complains if a third kind
  is added and not handled.
- **One-time tokens (nonces).** The yes-button carries a random code from `SecureRandom`. It
  works once and expires, so an old message, a double tap or a guessed code cannot close
  anything. Keeping them only in memory means a restart expires them all: the safe direction.
- **Authorisation without a login.** The bot cannot see who holds the phone, but Telegram tells
  us the chat and the sender. Only your private chat with the bot, whose id is in `.env`, is
  obeyed; strangers get silence, so they learn nothing.
- **Friction on purpose.** Two steps on Telegram, a 2-second hold on the web page. Destructive
  actions should be hard to do by accident and easy to do on purpose.
- **Virtual threads.** The listener runs on `Thread.ofVirtual()`. A blocked HTTP call on a
  virtual thread costs almost nothing, and it never takes a scheduler thread from the trade
  manager. `SmartLifecycle` starts and stops it with the Spring context.

## How to explore
- Read `CommandHandlerTest`: each test is one rule (strangers ignored, button works once, expired
  button closes nothing, old command ignored).
- `TelegramCommandListenerTest` runs a fake Bot API with the JDK's `HttpServer`; look at the JSON
  of a real `getUpdates` answer there.
- Set up the bot (docs/setup/credentials.md section 7), restart, and look for
  `Telegram phone commands listening` in the log. Send `/status`, then `/panic` and press
  **No, keep trading**. Try `/panic` on testnet with a tiny position and press Yes.
- Try the Panic page in your phone browser at `http://<your laptop's LAN address>:5173/panic`
  while the dev server runs with `--host`.
