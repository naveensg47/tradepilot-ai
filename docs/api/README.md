# Postman collection

Two files let you call every backend endpoint from Postman without typing URLs or copying tokens:

| File | What it is |
|------|------------|
| `tradepilot.postman_collection.json` | The requests, grouped into **Auth**, **Market**, **Insights**, **Signals**, **Autopilot**, **Discipline**, **Calendar**, **Backtests**, **Actuator**, **Strategy research** and **Alerts**, each with a description and a small test. |
| `tradepilot-local.postman_environment.json` | Variables for your local backend: `baseUrl`, the login `email`/`password`, the `symbol` to look up, the `decisionId` to open, and empty slots the scripts fill with tokens. |

Format: Postman Collection v2.1, which Postman, Insomnia, Bruno and the `newman` CLI all import.

## Import (once)

1. Start the backend: `docker compose up -d`, then run the app with the `local` profile (see the root README). Check http://localhost:8080/actuator/health says `UP`.
2. In Postman: **Import** (top left) → drag in both JSON files from this folder → **Import**.
3. Top right environment picker: choose **TradePilot local**.
4. Optional: open the environment and change `email` / `password` (password needs 12 to 72 characters). Postman keeps your edits in its *current value*, so they never end up in git.

## First run

1. **Auth → Sign up**: creates the account (201). A 409 means it already exists, which is fine. Sign-up is on by default only with the `local` profile.
2. **Auth → Log in**: the test script saves `accessToken`, `accessTokenExpiresAt` and `refreshToken` into the environment (look at the environment's eye icon to see them).
3. **Auth → Who am I**: works now, because the collection sends `Authorization: Bearer {{accessToken}}` on every request. Run it before logging in to see the 401.
4. **Market**: prices for `BTCUSD` and `XAUTUSD`. Set `symbol` to `XAUTUSD` for gold. Empty lists or 404 right after start-up mean the live feed has not received a tick yet. **Instruments**, **Candles** and **Market context** come from Delta's REST API, so they answer as soon as the app is up. Change the `timeframe` query param on **Candles** to see other chart timeframes. **News for an instrument** (Phase 3b) shows the headlines, Fear and Greed and upcoming events the AI gets; its lists are empty for the first 20 seconds after start.
5. **Insights → Decisions**: the AI's decisions, newest first, with optional `symbol`, `outcome` (SIGNAL or SKIPPED), `from`, `to` and `limit` filters. `from` and `to` are ISO times such as `2026-12-20T18:30:00Z` (midnight in India); Trades, Checks and Scorecard take them too (ADR-0117). Its test saves the newest id as `decisionId`, so **Decision by id** then opens it with the indicators, Claude's judgement, the plan and the paper-trade steps. Needs a token, and the list stays empty until the analysis has run on a closed candle.
6. **Signals → Signal candle sizes**: each instrument's signal candle size (BTC 15m, gold 1h by default) and what a day costs in AI calls and dollars against the $5 cap. **Choose a candle size** changes `{{symbol}}`; **Target check** shows how often past setups reached a point target (default BTC 200, gold 8) before the stop. Needs a token.
7. **Autopilot → Status**: can the autopilot trade right now, and why not. **Discipline → Tighten / Loosen** shows the rule "tighten now (200), loosen at the next 00:00 IST reset (202)". **Calendar → Add event** saves `eventId` for **Delete event**. **Autopilot → Trading mode / Trades / Exchange account** (Phase 2c) show where trades go, the real trades with their audit log, and what Delta shows right now; **Choose paper trades** is safe in a run, switching to `EXCHANGE` sends real testnet orders. Open trades in **Trades** carry a `plan` from the trade manager (stage, stop on Delta now, target 1, contracts left, time-stop deadline). **Close a trade by hand** (needs `tradeId`) really closes that trade on Delta at market, so untick it in a collection run unless you mean it. **Autopilot → Kill switch** really stops the autopilot until the next reset, so untick it in a collection run unless you mean it.
8. **Backtests → Run a backtest** (Phase 3a) replays 90 days of stored candles for `{{symbol}}` through the live rules with fees, and saves `backtestId` for **Backtest by id**. **Backtest with what-if changes** shows that overrides create another strategy version without touching the live settings. No AI calls, so a collection run costs nothing.
9. **Market → Price stream (SSE)**: Postman shows events as they arrive; press **Cancel** to stop. Same thing in a terminal: `curl -N localhost:8080/api/v1/market/stream`.

To run everything at once: right-click the collection → **Run collection**. Untick **Price stream (SSE)** first: a stream never ends, so the runner would wait on it forever.

From a terminal (Node installed): `npx newman run docs/api/tradepilot.postman_collection.json -e docs/api/tradepilot-local.postman_environment.json`, again without the stream request (`--folder Auth --folder Actuator` skips Market).

**Auth** ends with **Log out**, which clears the tokens, so a run that goes on to **Insights** must log in again in between. `--folder` also takes request names and runs them in the order given:

```bash
npx newman run docs/api/tradepilot.postman_collection.json -e docs/api/tradepilot-local.postman_environment.json \
  --folder "Log in" --folder Instruments --folder Candles --folder "Market context" --folder "News for an instrument" --folder Insights
```

## How the token handling works

Worth reading: these are the same ideas the frontend uses.

- **Auth is set once, on the collection** (collection → *Authorization* tab: Bearer `{{accessToken}}`). Every request inherits it. Public requests (login, market, health) override it with *No Auth* so they behave exactly as an anonymous client would.
- **Login and Refresh have a test script** (*Scripts → Post-response*) that reads the JSON response and stores the tokens with `pm.environment.set(...)`. Logout's script clears them.
- **The collection has a pre-request script** that runs before every request. If the access token expires within 30 seconds (they live 15 minutes) it calls `/auth/refresh` with `pm.sendRequest` and stores the new pair, so you never paste a token by hand. Refresh tokens rotate: re-using an old one is treated as theft and revokes the session, so if you see a 401 from refresh, just **Log in** again.
- **Tokens are marked `secret`** in the environment, so Postman masks them on screen.

## Other environments

Duplicate **TradePilot local**, rename it, and change `baseUrl` (for example to a staging URL later). Never commit an environment file that holds real passwords or tokens: export with empty token values, as this one is.

## Keeping it current

Every PR that adds or changes an endpoint updates this collection in the same PR (see Coding standards in the root README). To edit: change requests in Postman, then collection `...` → **Export** → v2.1, and overwrite the file here. Check the diff before committing: exports must not contain tokens.
