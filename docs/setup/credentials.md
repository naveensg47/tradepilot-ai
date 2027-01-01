# Credentials and keys: where to get them and where they go

Rule for the whole project: **real keys live only in `.env` on your machine (or in AWS Secrets
Manager when deployed). Never in Git, never pasted into chat.** `.env` is git-ignored; start from
`.env.example`. This file grows with each phase that needs a new credential.

**Where `.env` goes: the repository root** (next to `docker-compose.yml` and `.env.example`),
not `backend/`. One file serves Docker Compose and the backend. The backend loads it by itself
(`spring.config.import` in `application.yml`) whether you start it from IntelliJ, from `backend/`
or with `./gradlew :app:bootRun`, so no EnvFile plugin or run-configuration variables are needed.
A variable set in the real environment (or in IntelliJ's run configuration) overrides `.env`.

## Summary

| Needed from | Credential | Required? | `.env` variables |
|---|---|---|---|
| Security | JWT signing secret (you generate it, no sign-up) | Yes, except with the `local` profile | `TRADEPILOT_JWT_SECRET` |
| Phase 0 | Local Postgres | Yes (defaults work) | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` |
| Phase 0 | Delta India **demo/testnet** API key | Only for placing orders and the testnet smoke test. Market data works without it | `DELTA_BASE_URL`, `DELTA_API_KEY`, `DELTA_API_SECRET` |
| Phase 1 | Local Redis (live price cache) | Yes (defaults work, no password) | `REDIS_HOST`, `REDIS_PORT` |
| Phase 1 | Delta live price WebSocket | **No key needed**: tickers are public. Only the URL is configurable | `DELTA_WS_URL` |
| Phase 2a | Claude API key (the AI setup judge) | No: without it every setup is skipped as `AI_DISABLED`, the rest runs | `ANTHROPIC_API_KEY` (optional `TRADEPILOT_AI_MODEL`) |
| Phase 3b | financecalendar.com free key (automatic economic calendar) | No: without it only events you type in start a blackout. News and Fear and Greed need **no key** | `FINANCECALENDAR_API_KEY` |
| Phase 3c | Delta India real-market candle history (strategy search) | **No key needed**: history is public and nothing is traded through it. Only the URL is configurable | `DELTA_HISTORY_BASE_URL` (default `https://api.india.delta.exchange`) |
| Phase 4 | Telegram bot token and your chat id (push alerts) | No: without them no alerts are sent, the rest runs | `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID` |
| Phase 4 | Encryption key for stored secrets (you generate it, no sign-up) | No: without it two-step sign-in and saving the Delta key in Settings are off, the rest runs | `TRADEPILOT_ENCRYPTION_KEY` (old name `TRADEPILOT_2FA_KEY` still works) |
| Sprint 01 | Exchange owner: your own app account id (no sign-up) | Yes, to send exchange orders or close them with the panic button. Without it everything stays paper | `TRADEPILOT_TRADING_EXCHANGE_OWNER_ID` |
| ADR-0109 | Delta India **real account** API key (real money) | Only to trade your real account. Saved in Settings › Exchange › Real account, or in `.env` | `DELTA_LIVE_API_KEY`, `DELTA_LIVE_API_SECRET` (optional `TRADEPILOT_TRADING_LIVE_ENABLED=false` to forbid real money on a server) |
| ADR-0195 | Zerodha Kite Connect key (Rs 500 a month) | **Not yet**: Nifty and Sensex suggestions run on free prices. Nothing reads it today | `KITE_API_KEY`, `KITE_API_SECRET` (later) |

## 1. Local database (Phase 0)
Nothing to sign up for. `docker compose up -d` creates database `tradepilot` with user and password
`tradepilot`, matching the defaults in `.env.example`. Change them in both `docker-compose.yml` and
`.env` if you want different values. Never reuse these values in a deployed environment.

### Troubleshooting: `password authentication failed for user "tradepilot"`
The app and `docker-compose.yml` both use user `tradepilot`, password `tradepilot`, so this error
means the app reached a *different* database on port 5432:
1. **Another Postgres on your machine** (for example installed with the Windows installer). Check
   with `netstat -ano | findstr :5432` (Windows) or `lsof -i :5432` (macOS/Linux). Stop that
   service, or move Docker's Postgres: set `DB_PORT=5433` and
   `DB_URL=jdbc:postgresql://localhost:5433/tradepilot` in the root `.env`, then
   `docker compose up -d`.
2. **An old Docker volume** created with another password. Postgres sets the password only when
   the volume is first created. `docker compose down -v && docker compose up -d` recreates it
   (local data only: candles are re-downloaded, accounts must sign up again).
3. **A `DB_PASSWORD` set in IntelliJ's run configuration** that differs from the compose file.

## 2. Delta Exchange India demo (testnet) API key (Phase 0)

### a. Create a demo account
1. Open https://demo.delta.exchange/app/login (web only; there is no demo mobile app).
2. Sign up. **Your normal Delta India login does not work here; demo is a separate account.**
3. Your demo wallet is credited with virtual funds. They cannot be withdrawn.

### b. Find your public IP
Delta requires a whitelisted IP for any key with Trading permission, and **only IPs located in India
can be whitelisted**. On the machine that will run the app, open https://api.ipify.org (or search
"what is my IP"). Note: most home connections get a new IP now and then; if orders start failing
with `ip_not_whitelisted_for_api_key`, update the whitelist. A static IP (VPS) comes later.

### c. Create the key
1. Logged into the **demo** site, click the profile icon in the header and choose **API Keys**.
2. Enter a name, for example `tradepilot-local`.
3. Paste your public IP into the **whitelisted IP** field (several IPs are allowed).
4. Permissions: tick **Read Data** and **Trading**. Never enable anything that can move funds out.
5. Click **Create New Key** and complete the OTP/2FA prompt. (Five wrong codes block key creation for 30 minutes.)
6. **Copy the API key and the secret immediately. The secret is shown only once.** If you lose it, delete the key and create a new one.

### d. Put it in the app (Settings › Exchange) or in `.env`
**Easiest (needs the encryption key from section 8):** open Settings › Exchange, paste the key and
the secret, and press **Save and check**. The app asks Delta for your wallet balance straight
away: "Delta accepted the key" means it works; if Delta refuses it, nothing changes and the old
key stays. The key is stored encrypted, takes effect without a restart, and wins over `.env`.
Remove it there to go back to `.env`.

**Or in `.env`** (the app falls back to this when no key is saved in Settings):
```bash
cp .env.example .env   # first time only
```
```
DELTA_BASE_URL=https://cdn-ind.testnet.deltaex.org
DELTA_API_KEY=<your demo key>
DELTA_API_SECRET=<your demo secret>
```
Demo keys work **only** with the testnet URL above. Production keys (later, from the real Delta
India account) work only with `https://api.india.delta.exchange`.

The backend reads `.env` from the repository root on its own, in IntelliJ too. Only the testnet
smoke test below reads real environment variables, hence the `source .env` line.

### e. Check it works
```bash
set -a; source .env; set +a
cd backend
./gradlew :modules:exchange-delta:testnetSmoke
```
This reads BTCUSD data, places a buy limit order 30% below the market (it cannot fill) and cancels it.

### Troubleshooting
| Error | Meaning |
|---|---|
| `invalid_api_key` | Wrong key, or a production key used against testnet |
| `ip_not_whitelisted_for_api_key` | Your public IP changed or is not in the whitelist |
| `Signature Mismatch` | Wrong secret, or extra spaces copied into `.env` |
| `SignatureExpired` | Your computer clock is off by more than 5 seconds: enable automatic time sync |
| HTTP 403 `Request blocked by CDN` | Missing User-Agent (the app always sends one) |

## 3. JWT signing secret (security baseline)
The backend signs login tokens with a secret key. Nobody issues it: you generate it yourself.

1. Generate 48 random bytes, Base64 encoded:
   - macOS / Linux / Git Bash: `openssl rand -base64 48`
   - PowerShell 7: `[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(48))`
   - Do not use a password you made up or `Get-Random`: the key must come from a secure random generator.
2. Put it in the root `.env`: `TRADEPILOT_JWT_SECRET=<the value>`. The backend picks it up on the
   next start, including from IntelliJ.

Rules: use a different secret per environment; never commit it. Changing it logs everyone out
(existing tokens stop verifying), which is also how to react if it ever leaks.

With `--spring.profiles.active=local` you can skip this: the app logs a WARN and uses a random key
for that run, so logins reset on every restart. Without the `local` profile the app refuses to
start without a secret, on purpose.

Optional: `TRADEPILOT_SIGNUP_ENABLED=true` allows `POST /api/v1/auth/signup` outside the `local`
profile. Leave it off on anything reachable from the internet once your account exists.

## 4. Claude API key (Phase 2a, AI setup judge)
The backend asks Claude to judge each setup once per instrument per candle close. The key is a
paid API key from the **Claude Console**, which is separate from a claude.ai subscription.

1. Open https://console.anthropic.com and sign in (or create an account; it can use the same
   email as claude.ai, but billing is separate).
2. **Add credits:** Settings › Billing › add a small prepaid amount (for example 10 USD). Calls
   fail with a billing error until there is credit.
3. **Cap the spend:** Settings › Limits › set a monthly spend limit. The app may use up to
   10 USD a day, so about 220 USD a month with 22 trading days; a lower limit here stops the AI when
   it is reached. This is a second guard next to the app's own daily cap.
4. **Create the key:** Settings › API Keys › Create Key, name it `tradepilot-local`. Copy it now:
   it is shown only once. It starts with `sk-ant-`.
5. Put it in the root `.env`:
   ```
   ANTHROPIC_API_KEY=sk-ant-...
   # Optional: a cheaper model, e.g. claude-sonnet-5-5 (about half the cost). Default claude-opus-5-5.
   # TRADEPILOT_AI_MODEL=claude-opus-5-5
   ```
6. Restart the backend. The log shows `AI setup judge ready: ClaudeSettings[model=..., key=set]`
   instead of the `ANTHROPIC_API_KEY is not set` warning. After the next hourly candle close,
   `GET /api/v1/insights/decisions` shows decisions with `judgement` filled in.

**What it costs (default settings):** about 5 cents for an ordinary market read with Claude Opus 5.5
and more for one by the stronger model at key moments. A full day with the computer awake costs
about 9 to 11 USD without a cap; the app stops at 10 USD a day and spaces its reads out to last
until 00:00 UTC (ADR-0128). For another limit put `TRADEPILOT_AI_DOLLARS_PER_DAY=8` (or any number)
in the root `.env` and restart. Check usage under Console › Usage.

**Troubleshooting:** `AI_AUTH_FAILED` = wrong or revoked key; `AI_ERROR ... 400` with a billing
message = no credit; `AI_RATE_LIMITED` = new accounts have low rate limits, it recovers by
itself; `AI_BUDGET_EXHAUSTED` = the app's daily cap was reached (resets at 00:00 UTC). Every case
is shown as a skipped decision with that reason on AI Insights. If the key ever leaks, delete it
in the Console (API Keys) and create a new one.

## 5. Clock sync and the kill switch key (Phase 2b)

**No new key is needed for Phase 2b.** Two things on your machine matter:

**Clock sync.** The latency watchdog pauses new trades when Delta's timestamps are more than
500 ms *ahead* of your computer's clock (tradepilot.marketdata.health.max-clock-ahead), because a
wrong clock makes "how old is this price?" meaningless. Keep automatic time sync on:
- **Windows:** Settings › Time & language › Date & time › turn on *Set time automatically*, then
  click *Sync now*. Check with `w32tm /stripchart /computer:time.windows.com /samples:3` in a terminal.
- **macOS:** System Settings › General › Date & Time › turn on *Set time and date automatically*.
  Check with `sntp time.apple.com`.
- **Linux:** `timedatectl set-ntp true`, check with `timedatectl` ("System clock synchronized: yes").

If the Autopilot page shows "Paused: computer clock is off", sync the clock; trading resumes by
itself after 30 seconds of healthy data.

**Kill switch.** The kill switch closes positions and cancels orders on Delta with the same demo
key from section 2 (`DELTA_API_KEY` / `DELTA_API_SECRET` in `.env`, with **Trading** permission
and your IP whitelisted). Without a key it still locks the autopilot, and its summary lists
"no exchange key" as a failure for the exchange steps.

**Real orders on the testnet (Phase 2c).** The autopilot sends bracket orders with the same demo key
once you choose **Real orders on Delta** on the Autopilot page with the **Delta account** card on
the testnet. No new key is needed. Keep `DELTA_BASE_URL` on the testnet host; your real account
has its own settings (section 10). Test steps: [testnet-trading.md](testnet-trading.md).

## 6. Economic calendar key (optional)

**Not needed since ADR-0167.** This week's US news comes from Forex Factory without a key, and the pause
around big news works by itself. A key switches to financecalendar.com instead, which also knows next
week's news from Friday on, but pauses for everything it marks high.

News headlines (public RSS feeds) and the crypto Fear and Greed Index (alternative.me) need **no
key**. To use financecalendar.com for the calendar instead:

1. Go to https://www.financecalendar.com, open its **API** page and request a **Free** key (approval
   can take a day). The free plan allows 10 calls a day and 100 a month and is for personal use,
   which is what this app is until Phase 6.
2. Put it in the repo-root `.env`:
   ```
   FINANCECALENDAR_API_KEY=your-key
   ```
3. Restart the backend. About 30 seconds after start you should see
   `Calendar feed: N events read, N stored or updated`, and the events appear on
   Autopilot › Event calendar marked "Automatic". The app syncs at most every 12 hours (about 85
   calls a month) and remembers the last sync in the database, so restarts do not use calls.

Without the key the log says nothing at INFO level (DEBUG: "Calendar feed off") and Forex Factory's
week is used.

**If the log says `HTTP 401` or `HTTP 403`:** the key is wrong or not approved yet. **`HTTP 429`:**
the daily or monthly allowance is used up; the next sync after it resets fills the gap.

## 7. Telegram bot for alerts (Phase 4)

Free, no card needed. The app sends short messages to your own Telegram chat: trade opened,
target reached, trade closed, ready trades, the 06:30 morning report, safety stops (kill switch,
daily limit, cooldown) and Delta or price problems. You choose which ones in **Settings › Alerts**.

### a. Create the bot (2 minutes, on your phone or Telegram Desktop)
1. In Telegram, search for **@BotFather** (blue tick) and open it. Press **Start**.
2. Send `/newbot`.
3. Give it a display name, for example `TradePilot Alerts`.
4. Give it a username ending in `bot`, for example `naveen_tradepilot_bot` (must be unique).
5. BotFather answers with a **token** like `1234567890:AAH...`. This is a password for the bot:
   anyone with it can send messages as your bot. Never paste it in chat, Git or a screenshot.
6. Open your new bot (BotFather gives a `t.me/...` link) and press **Start**. A bot can only write
   to someone who started it first.

### b. Find your chat id
1. After pressing Start in your bot, send it any message, for example `hi`.
2. In a browser on your own machine open (put your token in place of `<TOKEN>`):
   `https://api.telegram.org/bot<TOKEN>/getUpdates`
3. Find `"chat":{"id":` in the answer. The number after it (for example `987654321`) is your chat
   id. If the answer is `{"ok":true,"result":[]}`, send the bot another message and reload.

### c. Put both in the repo-root `.env` and restart
```
TELEGRAM_BOT_TOKEN=1234567890:AAH...
TELEGRAM_CHAT_ID=987654321
```
Restart the backend. The log shows `Telegram alerts set up` (it never prints the token). Then open
**Settings › Alerts** and press **Send test message**: it should arrive within a few seconds.

**If the test says `Unauthorized`:** the token is wrong (copy it again from BotFather; `/token`
there shows it). **`chat not found`:** the chat id is wrong, or you have not pressed Start in your
bot. **`Forbidden: bot was blocked by the user`:** unblock the bot in Telegram.

If the token ever leaks, send `/revoke` to @BotFather, pick the bot, and put the new token in
`.env`.

### d. Phone commands: /status and /panic (ADR-0051)
Nothing extra to set up: the same bot listens for your commands. The log shows
`Telegram phone commands listening`. In your chat with the bot, tap the menu button (or type `/`):
- `/status`: is the autopilot on, today's result, what is open on Delta.
- `/panic`: shows what is open and a **Yes, close everything** button that works once, for 60
  seconds. Yes closes every open trade at market, cancels every order and keeps trading off until
  you resume in the app (it restarts at midnight). **No, keep trading** changes nothing.

Only your own private chat with the bot (the chat id above) is obeyed; anyone else gets no
answer. Two things to know:
- **Find your chat id (step b) before starting the backend.** Once the app runs it reads the
  bot's messages itself, so `getUpdates` in the browser shows an empty list.
- **Run one copy of the backend at a time.** Telegram lets only one program read a bot; a second
  one logs `HTTP 409 ... Another copy of the app is reading this bot`.

To switch commands off but keep alerts: `TRADEPILOT_TELEGRAM_COMMANDS_ENABLED=false` in `.env`.

## 8. Encryption key for stored secrets (Phase 4)
Two things are stored encrypted with a key that only you hold:
- the authenticator secret for two-step sign-in (Settings › Security), which the server must read
  back to check codes, and
- the Delta API key and secret saved in Settings › Exchange (section 2d).

Nobody issues the key: you generate it yourself.

1. Generate exactly 32 random bytes, Base64 encoded:
   - macOS / Linux / Git Bash: `openssl rand -base64 32`
   - PowerShell 7: `[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))`
2. Put it in the root `.env`: `TRADEPILOT_ENCRYPTION_KEY=<the value>` and restart the backend. A
   value that is not Base64 of 32 bytes stops the app at start-up with a clear message. If you
   already set `TRADEPILOT_2FA_KEY`, it keeps working; rename it when convenient (same value).
3. Install any authenticator app on your phone: Google Authenticator, Microsoft Authenticator,
   2FAS, Aegis or 1Password all work. Then open Settings › Security and follow the steps.

Rules: never commit the key and **do not change it** once it is in use. With a different key the
stored secrets cannot be read: app codes stop working (sign in with a recovery code and set it up
again) and the exchange owner's saved Delta key cannot be read, so exchange orders stop until you
switch to paper, remove it and save it again in Settings (ADR-0068). Keep the recovery codes
somewhere safe and offline.

## 9. Exchange owner (Sprint 01, ADR-0068)
Only one app account may act on the Delta key: send and manage orders, see the wallet, change the
saved key and close everything with the panic button. You name it with your account id.

1. Find your id: in psql (or IntelliJ's database tool) run `SELECT id, email FROM app_user;`.
2. Put it in the root `.env`: `TRADEPILOT_TRADING_EXCHANGE_OWNER_ID=<that id>` and restart the
   backend.
3. Before the first start with this setting, look at Delta (testnet) yourself: open positions and
   open orders. New exchange orders only start after the app's first clean check of Delta
   (about 10-30 seconds after start-up); untracked orders or positions keep new orders paused.

The app refuses to start, with this section in the message, when an account in exchange mode or an
account with live trades is not the owner (otherwise those trades would be left unmanaged and the
panic button could not close them). Keep the `.env` Delta key (if any) on the same Delta account as
the key saved in Settings. Do not change the owner while trades are open.

## 10. Your real Delta account (ADR-0109)
The app can trade your real Delta India account instead of the testnet. You choose which one on the
**Autopilot** page, in the **Delta account** card. Your real account needs its own key: a demo key
does not work there.

### a. Create the key on Delta (real account)
1. Sign in at <https://www.delta.exchange/app> (Delta Exchange **India**), then open your profile
   menu › **API Keys** › **Create New API Key**.
2. Name it `TradePilot`. Permissions: **Read Data** and **Trading** only. **Never** tick
   withdrawals.
3. Whitelist the public IP of the machine that runs the backend (same as section 2b). Delta refuses
   trading calls from any other IP.
4. Copy the **API key** and **API secret**. The secret is shown once.

### b. Put it in the app
- **Settings › Exchange › Real Delta account key**: paste both, press **Save and check**. Delta is
  asked for your balance at once; a refused key is not kept. Stored encrypted (needs section 8).
- Or in the root `.env`: `DELTA_LIVE_API_KEY=…` and `DELTA_LIVE_API_SECRET=…`, then restart. A key
  saved in Settings wins over `.env`.

### c. Switch to it
1. Wait until no autopilot trade is open (the card tells you if one is).
2. On **Autopilot › Delta account**, pick **My real Delta account**, read the confirmation, tick
   the box and type your TradePilot password. The app reads your real balance first and shows it.
3. "Where trades go" still decides practice or real orders. With **Real orders on Delta** chosen,
   the next trade the autopilot takes is real money. The top bar then says **REAL MONEY**.

Before you switch:
- Check **Settings › Discipline**: risk per trade and daily loss apply to real money as set.
- Use this Delta account only for the autopilot (or a Delta sub-account). Positions you open by
  hand pause new autopilot orders, and the panic button closes them too.
- Back to the testnet is one click on the same card (again only with no trade open).

To forbid real money on a server whatever is chosen, set `TRADEPILOT_TRADING_LIVE_ENABLED=false`.
Defaults for the real hosts: `DELTA_LIVE_BASE_URL=https://api.india.delta.exchange`,
`DELTA_LIVE_WS_URL=wss://socket.india.delta.exchange`. Keep `DELTA_BASE_URL` on the testnet host.

## 11. Zerodha Kite Connect (not needed yet, ADR-0195)
The Nifty and Sensex paper trades use free index prices and place no orders, so **do not buy this yet**.
It would add real option prices, where the app now works out estimates (Rs 500 a month, ADR-0198), and
later orders. Nothing in the app reads these keys today. When the time comes:

1. The account holder signs up at https://developers.kite.trade/signup with their own email.
2. They choose the paid **Connect** plan (the free Personal plan has no prices), then **My Apps >
   Create New App**, and enter their Zerodha Client ID and the redirect URL `http://127.0.0.1:8080/`
   (the final address comes with the app's Kite sign-in).
3. Kite shows an **API key** and an **API secret**. They go into `.env` on your Mac as `KITE_API_KEY` and
   `KITE_API_SECRET`, never into chat or Git.
4. Access ends every morning. **The account holder signs in themselves on Zerodha's own page** each
   trading day. Their password, PIN and one-time codes never go into the app, chat or `.env`.
5. Orders (not prices) also need a fixed internet address registered with Zerodha. It may be shared
   only with a spouse, dependent children and dependent parents, so a brother, sister or a parent who is
   not dependent is not covered. See
   https://support.zerodha.com/category/trading-and-markets/general-kite/kite-api/articles/static-ip.

## Coming in later phases (details added when needed)
- **AWS** credentials, KMS key and Secrets Manager (deployment and user key encryption).
- **Google OAuth client** (sign-in).
