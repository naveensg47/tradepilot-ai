# ADR-0023: Phase 2b discipline layer: computed state, one pre-trade gate, paper ledger, kill switch

**Status:** Accepted (2026-12-08; builds the parts of ADR-0014 and ADR-0020 scheduled for 2b)

## Context
ADR-0014 decided *what* the discipline layer must do (daily loss lockout, trade caps, cooldown,
no size-up after a loss, event blackout, kill switch, "tighten now, loosen tomorrow"), and
ADR-0020 added the checklist score, the latency watchdog and decision freshness. Phase 2b builds
them. Three facts shaped *how*:

1. **Nothing is traded yet.** Orders arrive in 2c, but the rules count trades and losses.
2. **A restart must never reset a lockout** (HLD "Restart safety").
3. **Each rule must be unit-testable and reusable in backtests** (Phase 3).

## Decision

### 1. State is computed, never stored as truth
`DisciplineEngine` rebuilds the account state on every call from the stored profile, the trade
ledger, the event calendar and the latency watchdog. The order of strength is
`KILLED > LOCKED_FOR_DAY > PAUSED > BLACKOUT > COOLDOWN > ACTIVE`; every reason that holds is
returned, not only the strongest. Only `last_state` is stored, to log each change exactly once
(compare-and-set). The lockout is sticky: once `LOCKED_FOR_DAY` is logged, it holds until the
reset even if a later paper trade wins.

### 2. One door: `PreTradeGate`
Every trade, autopilot or manual (Phase 4), passes `PreTradeGate.check(user, request)`. It
collects **all** vetoes (state, open trades, one per instrument, minimum score, decision age
≤ 60 s, live price ≤ 5 s old) and caps the risk (account risk, hard cap 1%, never above the last
trade's risk after a loss). It has no override parameter.

### 3. A `TradeLedger` port, implemented over paper trades in 2b
The rules read trades through the `TradeLedger` port. In 2b, `PaperTradeLedger` (module
`execution`) treats each **allowed pre-trade check** as a trade and takes its result from the
signal tracker's paper trade: `pnl = result_r × reference equity × allowed risk %`. So the whole
layer runs end to end on real signals before any order exists. Phase 2c swaps in managed trades
on the exchange; the rules do not change.

### 4. Every signal is checked for every account, at once
`PreTradeCheckRunner` listens to `SignalCreatedEvent` and stores each verdict in
`pre_trade_check` (allowed, state, every veto, allowed risk). This is exactly where 2c places the
bracket order.

### 5. Settings: one enum, tighten now, loosen at reset
`DisciplineSetting` lists every limit with its default, range (hard caps included) and which
direction is stricter. A stricter value applies at once and withdraws a waiting looser one; a
looser value is stored in `pending_setting_change` and applied at the next 00:00 IST reset;
asking for the current value withdraws a waiting change. Due changes and kill resumes are
applied lazily on the next read, plus a 15 s background pass, so no reset job can be missed.

### 6. Kill switch order: mark, close, cancel, re-check
Mark `KILLED` first (nothing new can start), close positions with reduce-only market orders,
then cancel orders (including stops), then close anything an entry filled in between.
Closing before cancelling means a position never sits on the exchange without its stop. Every
failure is reported in the summary instead of throwing. Resume takes effect only at the reset
after the user asks.

### 7. Manual event calendar behind a port
`EventCalendar` (module `context`) with a JDBC adapter; Phase 3 adds a feed behind the same port.
Deleting a high-impact event while its pause runs is refused (it would lift a running blackout).

## Alternatives considered
- *Store the state and move it with events (classic state machine persistence).* Fewer queries,
  but a missed event or a crash between "trade closed" and "state updated" leaves a wrong state,
  and a restart could lose a lockout. Computing from the ledger is always right; the queries are
  tiny (a few rows per day).
- *Spring StateMachine.* Heavy for six states whose transitions are derived from numbers, and
  harder for a learner to read than one `compute()` method.
- *Stop at the first veto.* Simpler, but the user would fix one reason and hit the next. All
  reasons are shown.
- *Wait for 2c to count real trades.* The rules would then be first exercised with orders on the
  line. The paper ledger tests them on real signals now, for free.
- *Cancel orders first, then close positions (the obvious order).* Cancelling first removes the
  exchange stop while the position is still open; a crash in between leaves it unprotected.
- *Store settings as one JSON blob.* Easier to add a field, but the database could no longer
  enforce the hard caps (`CHECK risk_pct <= 1`, `max_leverage <= 5`).

## Consequences
- New tables: `economic_event` (V7), `signal.checklist_score/checklist` (V8),
  `discipline_profile`, `pending_setting_change`, `discipline_event` (V9), `pre_trade_check` (V10).
- `risk` now depends on `marketdata` (watchdog) and `context` (calendar); `execution` exists.
- `ExchangeGateway` gains `getOpenOrders()` and `getPositions()` (Delta: signed `GET /v2/orders`,
  `GET /v2/positions/margined`; to confirm on testnet).
- **Watch decision freshness:** Claude can take 20-60 s and candle polling up to 15 s, so some
  signals may be blocked as `STALE_DECISION`. The limit is `tradepilot.discipline.max-decision-age`;
  if the feed shows many such blocks, raise it with a measured reason (it is a strategy setting).
- Phase 2 has one exchange key, so every account's kill switch acts on that one testnet account.
