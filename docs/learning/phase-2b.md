# Phase 2b learning guide: rules the app cannot talk itself out of

Phase 2a taught the platform to *think* (a signal or a skip per closed candle). Phase 2b teaches it
to *say no*. Before anything may trade, one gate asks the discipline layer, the latency watchdog,
the checklist score and the event calendar whether this trade is allowed right now, and writes the
answer down with every reason. A kill switch stops everything with one click. Orders still arrive
in Phase 2c, so 2b counts "trades" on paper.

Decisions and their alternatives: [ADR-0014](../adr/0014-autonomous-trading-with-discipline-guardrails.md)
(why a non-overridable layer), [ADR-0020](../adr/0020-checklist-score-latency-panic-sleep-whatif.md)
(checklist score, latency watchdog, kill summary) and
[ADR-0023](../adr/0023-phase-2b-discipline-layer.md) (how 2b is built).

## 1. What got built, in the order to read it

| Step | Where (under `backend/modules/`) | What to look at |
|---|---|---|
| 1 | `context/.../calendar/` + `V7__create_economic_event.sql` | The `EventCalendar` **port** and its JDBC adapter. Manual today, an automatic feed in Phase 3 behind the same interface |
| 2 | `signal/.../checklist/ChecklistScorer.java` + `V8` | Nine weighted yes/no checks become a 0-100 score; "not applicable" items drop out instead of failing |
| 3 | `marketdata/.../health/LatencyWatchdog.java` | p95 feed lag, silence, clock skew and slow order acks become `HEALTHY` or `DEGRADED` |
| 4 | `common/.../domain/Position.java`, `ExchangeGateway.getOpenOrders/getPositions` | What the kill switch needs to see on Delta |
| 5 | `risk/.../discipline/DisciplineSetting.java` | Every limit as one enum constant: default, min, max and "which way is stricter" |
| 6 | `risk/.../discipline/DisciplineEngine.java` + `V9` | The state machine: KILLED > LOCKED_FOR_DAY > PAUSED > BLACKOUT > COOLDOWN > ACTIVE |
| 7 | `risk/.../discipline/PreTradeGate.java` | One method, every veto collected, plus the "no size-up after a loss" risk cap |
| 8 | `risk/.../discipline/DisciplineSettingsService.java` | Tighten now, loosen at the next 00:00 IST reset |
| 9 | `risk/.../discipline/KillSwitch.java` | Mark KILLED, close positions, cancel orders, close again |
| 10 | `execution/.../precheck/` + `V10` | Runs the gate on every new signal for every account and stores the verdict; the paper ledger |
| 11 | `api/.../autopilot/` | `/api/v1/autopilot`, `/api/v1/discipline`, `/api/v1/calendar` |

## 2. One signal through the gate
```
DecisionPipeline  --SignalCreatedEvent-->  PreTradeCheckRunner (execution)
  for each account:
    DisciplineEngine.evaluate(account)      state + meters, computed from the ledger
    PreTradeGate.check(request)
      ├─ state not ACTIVE?                  -> KILLED / LOCKED_FOR_DAY / PAUSED / BLACKOUT / COOLDOWN
      │    (the daily trade cap and loss limit show up here as LOCKED_FOR_DAY)
      ├─ already in this instrument?        -> ALREADY_IN_TRADE
      ├─ open positions >= max?             -> MAX_OPEN_POSITIONS
      ├─ checklist score < minimum?         -> LOW_SCORE
      ├─ decision older than 60 s?          -> STALE_DECISION
      ├─ last tick older than 5 s?          -> NO_LIVE_PRICE
      └─ last trade lost?                   -> risk capped at what that trade risked
    pre_trade_check row (allowed, state, vetoes JSON, allowed_risk_pct)
```
Read `PreTradeGateTest` side by side with the gate: each test is one rule in plain words.

## 3. Concepts and patterns

**Computed state, not stored state.** The engine never keeps "trades today = 3" in a column. It
asks the `TradeLedger` port for today's closed trades and computes the state every time. A restart,
a crash or two app instances cannot make the counter drift. Only things that cannot be computed are
stored: a lockout that must stay until the reset (a `discipline_event`), a pending setting change,
the last logged state (so a change is logged once, with compare-and-set).

**Ports and adapters again.** `TradeLedger` lives in `risk`; the paper ledger that implements it
lives in `execution`. In 2c a real-fills ledger replaces it and the engine does not change. The
same is true for `EventCalendar` (manual now, a provider in Phase 3).

**Enum as a rule table.** `DisciplineSetting` holds each limit's default, bounds and
`higherIsStricter`. Validation, "is this a tightening?" and the database column name all come from
the enum, so adding a limit is one constant plus one column.

**Collect every veto.** The gate does not stop at the first "no". The Autopilot page can show "Score
52 is below 60 *and* you are in cooldown", which teaches the user more than one reason would.

**Asymmetric changes.** Tightening is safe at any time, so it applies now. Loosening is exactly what
a tilted trader wants at 23:00 after three losses, so it waits for the 00:00 IST reset. The API
answers `200` for "applied" and `202 Accepted` for "scheduled".

**Order of the kill switch.** Close positions first, then cancel orders, then close once more. If
you cancel first, a position is left without its stop on the exchange for a moment; the second close
catches a stop or target that filled while orders were being cancelled. Every step is idempotent and
the summary lists what succeeded and what failed.

**Percentile, not average.** The watchdog uses p95 of feed lag over 10 seconds. One slow message
should not pause trading, but a feed that is slow one tick in twenty should.

## 4. How to explore it

**IntelliJ (backend):**
1. Run `DisciplineEngineTest`, `PreTradeGateTest`, `DisciplineSettingsServiceTest`, `KillSwitchTest`,
   `LatencyWatchdogTest` and `ChecklistScorerTest`. They use a fixed clock (`DisciplineFixture.NOW`),
   so set a breakpoint and step through a lockout without waiting a day.
2. Start the app (`TradePilotApplication`, profile `local`), sign in with Postman (`docs/api/`),
   then try the **Autopilot**, **Discipline** and **Calendar** folders.
3. Put `PUT /api/v1/discipline` with a *lower* `maxTradesPerDay` (200, applied) and then a *higher*
   one (202, pending). Look at `pending_setting_change` and `discipline_event` in the database.
4. Set `logging.level.ai.tradepilot.risk=DEBUG` to watch every evaluation.

**VS Code (frontend):** see section 5, then open `src/pages/AutopilotPage.tsx` and
`src/lib/discipline.ts`.

**Try it yourself:** add a "max trades per week" limit. You need one enum constant, one column
(new Flyway migration), one meter and one gate rule, plus their tests.

## 5. Frontend

| File (under `frontend/src/`) | What it shows |
|---|---|
| `api/autopilotApi.ts`, `api/autopilotTypes.ts` | Typed calls; `http.ts` gained PUT/DELETE and reads the server's problem detail |
| `hooks/useAutopilotStatus.ts` | One TanStack Query poll (5 s) shared by the top bar and the page |
| `components/AutopilotStatusPill.tsx`, `KillSwitchButton.tsx` | Always-visible state and the red button with a confirm dialog and a result summary |
| `pages/AutopilotPage.tsx` | "Can it trade right now?", today's meters, the price feed and the last checks |
| `pages/DisciplineSettingsPage.tsx` | Limits form (shows "applies now" or "applies at 00:00") and the Big news calendar |
| `components/ScoreBadge.tsx`, `ChecklistPanel.tsx` | The 0-100 score on AI Insights; its nine checks behind "Details" |
| `lib/discipline.ts` | Every label and tone in one place, so wording stays plain |

Run `npm run check` (lint, types, tests) and `npm run dev` with the backend on :8080.

## 6. What 2b does not do yet

- No order reaches Delta from a signal; that is 2c. The kill switch *does* call Delta (close and
  cancel) with the testnet key from `.env`.
- Paper trades are not closed by the kill switch; they finish on their own in the tracker.
- One shared exchange key; per-user keys come in Phase 4.
- The decision-freshness limit (60 s) is tight because a Claude call can take 20-60 s. Watch the
  `STALE_DECISION` count; it is configurable as `tradepilot.discipline.max-decision-age`.
