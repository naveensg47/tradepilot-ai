# Testing real orders on the Delta testnet (Phase 2c)

The cloud build machine cannot reach Delta's order endpoints, so these checks run on your computer.
They use **test money only** (demo.delta.exchange). Do them in this order: A, B and C can run any
time; D turns on the kill switch, which keeps trading off until the next midnight (IST) after you
ask to resume, so do D last.

## Before you start
1. `.env` in the repo root has your **demo** key with **Read Data** and **Trading** ticked and your
   current IP whitelisted ([credentials.md](credentials.md), section 2). `DELTA_BASE_URL` is
   `https://cdn-ind.testnet.deltaex.org` (the default). The app refuses to send orders anywhere else.
2. Your demo wallet has USD: log in to https://demo.delta.exchange and look at the wallet.
3. Postgres and Redis are running: `docker compose up -d postgres redis` from the repo root.
4. Pull master after the Phase 2c PRs are merged, then start the backend (IntelliJ, profile `local`)
   and the frontend (`npm run dev` in `frontend/`).

## A. Bracket smoke test (2 minutes, about $200 of test BTC)
Confirms that Delta answers the way the autopilot expects. From `backend/`:

```bash
./gradlew :modules:exchange-delta:bracketSmoke      # Windows: gradlew.bat :modules:exchange-delta:bracketSmoke
```

It reads your wallet, sets 5x leverage, buys 2 BTCUSD contracts (0.002 BTC) with a stop-loss 2% below
and a take-profit 2% above, checks the stop-loss leg on Delta, sells 1 contract back (the trade
manager's partial exit), moves the stop-loss up to 1% below the price (the trade manager's
break-even and trailing move), then always closes the position and cancels the legs. Expected lines, all starting `[bracket-smoke]`:

| Step | What should be there |
| --- | --- |
| 1 | a USD balance (not an error "No USD balance") |
| 4 | the entry with `state=FILLED` and an `averageFillPrice` |
| 5 | two orders with `stopKind=STOP_LOSS` and `stopKind=TAKE_PROFIT` |
| 6b, 6c | a position of size 1, and the `STOP_LOSS` leg still there after the partial exit |
| 6d | `Stop moved to ...` with no error (Delta accepted the new stop price) |
| 8 | the entry and the exit with `averageFillPrice` and `commission` filled in |
| end | `Bracket smoke test passed.` |

**Please paste all `[bracket-smoke]` lines into the project chat**, pass or fail: they confirm the
field names the app reads (ADR-0024, "Consequences"). If step 5 shows no `STOP_LOSS` leg, set
`TRADEPILOT_TRADING_REQUIRE_EXCHANGE_STOP=false` in `.env` until it is fixed, or the autopilot will
pause after every fill.

## B. Let the autopilot trade (runs until a setup appears)
1. Open the **Autopilot** page. Under **Where trades go**, choose **Delta testnet**. If the choice is
   greyed out, the line under it says why (no key, not a testnet, ...).
2. Leave the app running. A trade needs a qualifying setup at an hourly candle close, which can take
   hours or days. Nothing about the rules changes in this mode.
3. When a setup is allowed, the backend logs, within seconds of the candle close:
   ```
   Decision 123 BTCUSD TAKEN for user ... at 0.5% risk: sending the bracket order
   Trade 1 BTCUSD LONG x37 placed: order 456789 WAITING_FOR_ENTRY
   ```
   The **Positions & Orders** page shows it under "Trades by the autopilot" and, from Delta itself,
   the entry order (and the stop-loss and take-profit once it fills). Compare with
   demo.delta.exchange › Orders: the same order, the same stop and target.
4. Within about 20 s of the entry filling, the trade shows **Open**; within 20 s of the stop or
   target filling it shows **Closed** with the result after fees. An entry that does not fill within
   one candle is cancelled and shown as **Not filled**.
5. If you see `Decision ... BLOCKED ... STALE_DECISION`, the AI answer took longer than 60 s after
   the candle close; tell me and we will look at the timing.

## C. Watch the trade manager on a trade (Phase 2c part 2)
Once a trade from B is **Open**, the **Positions & Orders** page shows its plan: "Waiting for
target 1", then "Stop at break-even" and "Trailing stop" with the stop on Delta now. The backend
logs each step:
```
Trade 7 BTCUSD: managing 4 contracts, target 1 97000, stop 95000, time stop at ...
Trade 7 BTCUSD: target 1 97000 reached at 97010
Trade 7 BTCUSD: partial exit 2 contracts at 97010
Trade 7 BTCUSD: Stop moved to break-even 95000 -> 96096
```
Compare the stop with demo.delta.exchange › Orders. **Close** on the page closes the rest at market;
within about 20 s the trade shows **Closed** with the reason "Closed by you". To switch the manager
off (trades then end only at their stop or target), set `TRADEPILOT_TRADING_MANAGER_ENABLED=false`.

## D. Kill switch on a tiny testnet position (do this last)
This also checks that reconciliation spots a position the app did not open.
1. Keep the app running with **Delta testnet** chosen (step B.1).
2. On demo.delta.exchange, open **1 contract of BTCUSD** by hand (market buy). Optionally add a
   stop order so there is an open order to cancel too.
3. Within about 20 s the Autopilot page shows **Paused: Delta shows a BTCUSD position the app did
   not open.** That is reconciliation working: new trades wait while Delta and the app disagree.
4. Press the **kill switch** and confirm. The summary should list `BTCUSD long 1 contracts` under
   closed and any order you added under cancelled, with no failures.
5. Check demo.delta.exchange: no BTCUSD position, no open orders. Within 20 s the pause message goes
   away (the state stays **Stopped** because of the kill switch).
6. Press **Ask to resume**: the page says trading restarts at midnight IST. That is by design.

Please send the kill switch summary (or a screenshot) to the project chat.

## If something fails
| Message | Meaning / fix |
| --- | --- |
| `ip_not_whitelisted_for_api_key` | Your IP changed: update the key's whitelist on the demo site |
| `insufficient_margin` | Not enough test USD for the size; check the demo wallet |
| `No USD balance in the Delta wallet` | Delta names the asset differently; paste the step 1 output |
| Trade stays **Sending** or **Checking** | Delta's answer was lost; reconciliation looks it up within 30 s and gives up after 2 min |
| **Paused: ... has no stop-loss on Delta** | The stop is missing. The app puts it back within about 40 seconds and tells you (ADR-0155). If the message stays, it also says why: check Delta's open orders, use the kill switch if in doubt |
