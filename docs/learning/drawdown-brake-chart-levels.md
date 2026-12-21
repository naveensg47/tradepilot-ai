# Drawdown brake and your own chart levels (ADR-0110, 0111)

Two daily ideas from 2026-12-21. One lives in the discipline layer (how big may a trade be), the
other spans market data, the AI read and alerts. Reading them side by side shows two ways to keep
state: **rebuild it from a log every time**, and **keep a small copy in memory for speed**.

| Idea | Layer | Module / package | Changes |
| --- | --- | --- | --- |
| Drawdown brake | Discipline | `risk/discipline` (`DrawdownBrake`, `DisciplineEngine`) | how much a trade risks |
| Your chart levels | Market data → AI read → alerts | `signal/mylevels`, `api/levels`, `notification` | what the AI is told, what pings you |

## 1. Drawdown brake (Recovery mode)
```
DisciplineEngine.compute (every 15 s and before each trade)
  ledger.closedPnlsSince(now - 90d)   ← current mode only (paper or Delta)
  ledger.equityAt(now)                ← today's balance
  DrawdownBrake.evaluate(pnls, balance, drawdownBrakePct)
      walk trades oldest → newest:
        normal:     peak = max(peak, balance); fall ≥ 5 % → recovering, low = balance
        recovering: low = min(low, balance); balance ≥ low + (peak − low) / 2 → normal, peak = balance
  recovering → settings in force = DisciplineRules.halfSize(settings)
DisciplineEngine.evaluate → noteRecovery → appendSwitch(RECOVERY_MODE_ON / OFF)
AlertPoller → AlertComposer.discipline → "🧯 Recovery mode on …"
```
**Concepts.**
*State as a pure function of history.* Nothing about Recovery mode is stored except the on/off log
for alerts. Every evaluation replays the trades, so a restart, a crash or two app instances always
agree. This is the same idea as event sourcing: the ledger is the truth, the state is derived.
*Hysteresis.* Starting at −5 % but ending only halfway back (and moving the peak after it ends)
stops the rule flipping on and off around one number. Thermostats do the same.
*Anchoring on "now".* Each past balance is "today's balance minus everything that happened since".
A deposit shifts every point equally, so it cannot fake a recovery.
*Decorator-style overlays.* Sleep mode, Recovery mode and the good day each wrap the settings in
force with a safer copy (`halfSize`); none of them mutates what the trader saved.
*Idempotent writes under concurrency.* `appendSwitch` takes a Postgres advisory lock and writes
"on" only when the newest of the pair is not already "on", so the scheduler and a pre-trade check
racing each other still log it once.

**Explore.** `DrawdownBrakeTest` walks small hand-made trade lists (try your own numbers);
`RecoveryModeTest` shows the overlays stacking (`0.75 %` = 3 % halved twice).

## 2. Your chart levels
```
Chart (frontend) ──POST/PUT/DELETE /api/v1/levels──▶ UserLevelController (owner only)
                                                      └▶ UserLevelService → user_level table
                                                                          └▶ UserLevelBook.replace (memory)
Delta ticker ─TickerUpdatedEvent─▶ UserLevelWatcher ─▶ UserLevelBook.onPrice (cross? quiet 30 min?)
                                            └─publish UserLevelReachedEvent─┬▶ UserLevelAlert → Telegram 📍
                                                                            └▶ UserLevelService.onReached → last_reached_at
AI read ─▶ MarketInputs ─▶ UserLevelInput.lines ─▶ "- Your level at 2650.5 (…): 10.5 above the price"
```
**Concepts.**
*Read model in memory.* The price feed fires many times a second; a database query per tick would
be far too slow. The table is the source of truth; `UserLevelBook` is a cache refreshed on every
change (write-through) and at start-up (`ApplicationReadyEvent`).
*Crossing, not equality.* Prices jump between ticks, so "price == level" would miss most touches.
Comparing the previous and the new price catches every cross.
*Debounce.* The 30-minute quiet period turns a burst of touches into one alert.
*Observer / in-process events.* The watcher does not know about Telegram or the database; it only
publishes an event. Listeners with `@Async` do the slow work on other threads, so the price feed is
never blocked.
*Strategy pattern for AI inputs.* `MarketInput` is an interface; adding a new kind of input (here,
your levels) is one new bean, and the prompt builder does not change.
*Authorisation by role, not by row.* Only the exchange owner's account may draw levels, because they
steer the AI that trades the owner's key (ADR-0071).

**Explore.** Draw a level a few points from the price on the Markets page, watch the log line
`Your level XAUTUSD … reached` and the Telegram ping, then open AI Insights and find the
"Your level at" line in the next read's inputs.
