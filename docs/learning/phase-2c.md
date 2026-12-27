# Phase 2c learning guide: from "allowed" to a real order, and keeping score honestly

Phase 2b taught the app to say no. Phase 2c lets it say yes for real: an allowed signal becomes a
**bracket order on the Delta testnet** in the same breath, and a background job keeps the app's
records in line with what Delta actually did. The trade manager (section 7) then runs each open
trade to its exit: partial exit and break-even at target 1, a trailing stop, a time stop, an early
exit and a Close button.

Decisions and alternatives: [ADR-0024](../adr/0024-phase-2c-bracket-orders.md),
[ADR-0026](../adr/0026-phase-2c-trade-manager.md). Test it on your
machine: [testnet-trading.md](../setup/testnet-trading.md).

## 1. What got built, in the order to read it

| Step | Where (under `backend/`) | What to look at |
|---|---|---|
| 1 | `modules/common/.../exchange/ExchangeGateway.java` | Four new port methods: `findOrder`, `getOrderHistory`, `getBalance`, `setLeverage` (+ `isTestnet`, `tradingConfigured`) |
| 2 | `modules/exchange-delta/.../DeltaExchangeGateway.java` | How each maps to a signed Delta call; why only plain digits go in a signed query string |
| 3 | `app/.../db/migration/V11__create_trade_tables.sql` | `trading_account`, `trade`, `trade_event`; the partial unique index that allows one exchange account |
| 4 | `modules/execution/.../trade/ManagedTrade.java` | An immutable record with "withers": every change returns a new copy |
| 5 | `modules/execution/.../autopilot/BracketOrderPlacer.java` | Save first, then send; last checks; sizing from the wallet; four possible answers |
| 6 | `modules/execution/.../precheck/PreTradeCheckRunner.java` | The one place where "allowed" turns into an order |
| 7 | `modules/execution/.../ledger/AutopilotTradeLedger.java` | Composite pattern: paper + real trades, so switching modes resets nothing |
| 8 | `modules/reconciliation/.../TradeReconciler.java` | The 20-second pass: lost answers, fills, expiries, closes with fees, mismatches |
| 9 | `modules/risk/.../discipline/ExchangeSyncStatus.java` | A port owned by `risk` and implemented by `reconciliation`: dependency inversion |
| 10 | `modules/api/.../autopilot/TradesController.java` | `/mode`, `/trades`, `/trades/{id}`, `/exchange` |

## 2. One trade, end to end

```
candle closes ─► decision + signal ─► SignalCreatedEvent
   └─► PreTradeCheckRunner: gate.check()  ── vetoed ─► stored as BLOCKED
          │ allowed, mode = EXCHANGE
          ▼
   BracketOrderPlacer
     1 INSERT trade (PLACING, client id tp-<check id>)      ← unique: can never be sent twice
     2 last checks: key? testnet? price not past stop/target?
     3 size = wallet × risk% ÷ (|entry − stop| × contract value), capped by leverage
     4 POST /v2/orders  limit entry + bracket stop-loss + take-profit
     5 WAITING_FOR_ENTRY | OPEN | REJECTED | UNCONFIRMED
          ▼
   TradeReconciler every 20 s (Delta is the source of truth)
     UNCONFIRMED ─ GET /v2/orders/client_order_id/tp-.. ─► found / given up after 2 min
     WAITING     ─ filled? ─► OPEN       not filled after 1 candle? ─► cancel ─► EXPIRED
     OPEN        ─ position flat? ─► read /v2/orders/history ─► exit price, fees, reason ─► CLOSED
     compare     ─ unknown position / wrong size / no stop on Delta ─► PAUSED (new trades wait)
```

## 3. Concepts worth understanding

**Idempotency.** A network call can fail *after* the server did the work. If we simply retried, we
could open two positions. So the order carries a key we choose (`client_order_id`), derived from
something unique (the discipline check), and we write our record before sending. If the answer is
lost we never resend; we *ask* Delta whether it knows that key.

**Write-ahead.** "Save, then act" means a crash leaves evidence (`PLACING`) instead of an unknown
order. Databases use the same idea (the write-ahead log).

**Source of truth.** The app's table is a *view* of Delta, not the other way round. Reconciliation
repairs the view; it never edits Delta to match the table (except cancelling an expired entry,
which is our own rule).

**Bracket orders.** One request, three orders: the entry, and two reduce-only legs (stop-loss and
take-profit) that Delta arms when the entry fills and cancels when either one fills. The stop lives
on the exchange, so it works even when this app is down.

**Composite pattern.** `AutopilotTradeLedger` implements the same `TradeLedger` interface as its
parts and adds their answers up. The discipline engine never knows there are two sources.

**Dependency inversion.** `risk` must not depend on trading modules (ADR-0014), yet it needs to know
about mismatches. So `risk` defines the interface (`ExchangeSyncStatus`) and `reconciliation`
implements it. The arrow of dependency points *into* the rules, never out of them.

**Polling vs pushing.** Delta also offers private WebSocket channels for fills. Polling every 20 s
is simpler, catches anything a socket would miss after a disconnect, and is fast enough for hourly
trades. The trade manager may add the socket later for faster stop moves.

## 4. How to explore
- Run the unit tests of the new parts:
  `./gradlew :modules:execution:test :modules:reconciliation:test :modules:exchange-delta:test`.
  Read `BracketOrderPlacerTest` and `TradeReconcilerTest` first: each test name is a rule.
- In Postman (`docs/api/`), try **Autopilot › Trading mode** and **Autopilot › Exchange account**.
- Follow one trade in the database:
  ```sql
  SELECT id, symbol, status, contracts, entry_price, exit_price, fees, pnl, exit_reason FROM trade;
  SELECT * FROM trade_event WHERE trade_id = 1 ORDER BY at;
  ```
- Break it on purpose (testnet): open a position by hand on demo.delta.exchange and watch the
  Autopilot page pause within 20 s; close it and watch the pause clear.

## 5. Try this
1. Why is the client order id `tp-<check id>` and not a random UUID? What would go wrong after a
   timeout with a random one?
2. `ExchangeTradeLedger.entriesSince` counts `EXPIRED` and `CANCELLED` trades. Why should an order
   that never filled still use one of today's trades?
3. What happens if the app is stopped for an hour while a trade is open and its stop fills? Walk
   through the first reconciliation pass after restart.

## 6. Candle size, the target check and the AI budget (ADR-0025)
Naveen's targets (BTC at least 200 points, gold 8-10) did not fit 1 hour candles, where the code's
BTC stop is often 400-700 points away. Three small pieces answer that:

- **Several candle sizes side by side.** `CandleCloseWatcher` now loops over symbols *and*
  timeframes (15m, 1h, 4h). The decision pipeline asks `SignalTimeframeService` which size an
  instrument uses and ignores the rest. Notice that almost nothing else had to change: the
  decision, the tracker, the pre-trade check and the bracket order all carry their own
  `timeframe`, so "how long is one candle" was never hard-coded. That is the payoff of passing the
  value along instead of reading a global setting.
- **A replay instead of a backtest.** `TargetCheck` labels every past candle with the regime in one
  pass (`RegimeClassifier.classifyEach`, which only looks backwards), builds the code's stop for a
  trade in the trend's direction, and walks 15 minute candles forward in `CandleReplay` (a pure
  function, easy to test). When one candle touches both stop and target, it counts the stop:
  candles hide the order of prices inside them, so the check errs on the careful side.
- **A budget in dollars, not calls.** `DailyAiBudget` prices each answer's tokens and keeps a
  running total per UTC day. It *reserves* the expected cost before a call and *settles* the real
  one after, the same pattern a payment system uses so two parallel purchases cannot both spend the
  last dollar. After a restart it reads today's tokens from `analysis_run`, so the cap is not
  reset by restarting.

Try it:
- Postman **Signals › Target check** with `points=200`, then `points=400`: how do the hit rate and
  the average result move on 15m versus 1h? Why can a higher hit rate still give a lower average?
- `SELECT timeframe, count(*) FROM candle GROUP BY 1;` shows the three sizes being stored.
- Read `DailyAiBudgetTest`: which test proves a restart keeps the day's spend?

## 7. The trade manager (ADR-0026)
Until now a trade could only end at its stop, its target or the kill switch. The trade manager adds
the steps a careful trader takes by hand, without the emotions: take some profit at target 1, make
the rest risk-free, let a winner run behind a trailing stop, give up on a trade that goes nowhere.

Read it in this order:

1. **`StopRules`**: five pure functions (reached, better, break-even, trailing, tightens). Each
   works for longs and shorts through one number, the direction's sign (+1 or -1). There is no
   `if (long) ... else ...` anywhere; the tests run both directions through the same lines.
2. **`TradeManagement`**: the state per open trade, a small state machine:
   `INITIAL -> BREAK_EVEN -> TRAILING`, and `EXITING` from any of them. It lives in its own table on
   purpose: reconciliation writes every column of `trade`, so sharing a row would let one
   overwrite the other.
3. **`TradeManager`**: one loop every 2 seconds. Listeners for candle closes and new signals only
   *note* what happened; the loop does every exchange call. That keeps the price thread fast and
   puts every order in one place.

Concepts worth noticing:

- **Save, then send, then look up.** Every manager order is stored as pending *before* it goes to
  Delta, with a client order id. If the answer is lost, the next pass asks Delta for that id
  instead of sending again. The smoke run on the fake exchange caught a real bug here: the first
  version cleared a filled close straight away, so the next pass, still seeing the trade open,
  sent another close. Now a close stays pending until reconciliation records the trade closed.
- **One lock, two writers.** Reconciliation reads Delta's position, then compares it with the
  trade. If the manager took contracts off in between, it would see a "mismatch" that is not real.
  `TradeLock` makes the two take turns. A lock is the simplest tool that works on one instance;
  Phase 6 (several instances) would need a database lock instead.
- **Edit, do not replace.** Moving the stop edits the existing stop order (`PUT /v2/orders`). The
  alternative, cancel and place a new one, would leave a moment with no stop on the exchange.
- **Ratchet.** A stop only moves if it tightens by at least one tick, and only if it stays 0.25 ATR
  from the price. Rounding is always to the loose side, so rounding never pulls a stop closer than
  intended.

Try this:

- In `TradeManagerTest`, change `trailAtrMultiple` in a copy of the defaults to 1.0 and see which
  assertion fails and why.
- Run the app against the fake exchange (see the PR) and watch `trade_event` fill up as you change
  the price file: target 1, partial exit, stop moved, closed by hand.

## Putting a missing stop back (ADR-0155)
Repairing something on another system is harder than noticing that it is broken. `StopRestorer` shows
the usual questions:

- **Is it really missing?** One look is not enough, because a stop that just fired is missing too.
  Look twice, then once more right before acting, and read the orders *before* the positions.
- **What if my answer gets lost?** Choose the order's id before sending and look that id up first.
  Doing it twice then has the same effect as doing it once (*idempotency*).
- **What if I am wrong?** Pick an action that is harmless when wrong: a reduce-only order cannot open
  a position.
- **Who cleans up?** Whatever the app adds, it also removes, or the leftover stop closes the next trade.

Read `StopRestorerTest`: each test name is one of these cases.
