# ADR-0060: Stop-hunt-proof stops and one re-entry after a wick stop-out

**Status:** Accepted (2026-12-14; first of the "end of development" ideas, picked by Naveen)

## Context
The AI writes its own stop for each trade (ADR-0036). Stops often land where everyone else's are:
just under a recent swing low, just under a round number like 3650 or 96,000, or closer than the
market's normal wick. Large players push the price through those places, fill against the stops
and let it snap back, so a right idea loses a full R and then the move happens without us.

## Decision
1. **Stop guard (no schema change).** A `StopPlacement` port is applied in
   `SetupEvaluator.evaluateAiPlan`, so both a fresh read and a fired ready trade get it.
   `CandleStopPlacement` reads the last 24 entry-chart candles and `StopGuard` (pure) moves the
   stop:
   - buffer = larger of half the average wick against the trade and 0.1 average ranges;
   - a recent swing low (buy) or high (sell) within one buffer of the stop: stop goes one buffer
     past the furthest such level;
   - a round number (BTCUSD every 500, XAUTUSD every 10) within one buffer: stop goes one buffer
     past it;
   - it moves at most one average range, and only ever further from the entry.
   The moved stop is used only when the trade still passes the style's widest stop, the minimum
   reward-to-risk and fits one contract. Otherwise the AI's stop stays: the guard never turns a
   trade away. Position size follows the wider stop, so the money at risk is unchanged.
2. **One re-entry after a wick stop-out (Flyway V34).** `ReEntryWatcher` runs at each close of the
   AI's entry-chart candle. For a trade closed at its original stop (`exit_reason = STOP_LOSS`)
   within the last 30 minutes, `ReEntryRule` (pure) re-enters when:
   - the wick went at most one average range past the stop (deeper is a real break);
   - the candle closed back at least 0.1 average ranges past the stop;
   - Target 1 has not traded and is still ahead.
   The re-entry keeps the original targets with a stop 0.2 average ranges beyond the wick. It is
   stored as a ready trade that fired at once, with `ready_trade.re_entry_of_trade` (unique) naming
   the stopped trade, then goes through `ReadyTradeFirer`: the same price checks, sizing, pre-trade
   check and discipline layer (cooldown, loss streak, daily loss) decide whether it trades. A
   re-entry that is stopped again is never re-entered.
3. **Settings** `tradepilot.signal.stop-guard.*` and `tradepilot.signal.re-entry.*`; both on by
   default and can be switched off.

## Alternatives considered
- **Ask the AI to place stops further:** it already reads the chart; a code rule is consistent,
  testable and costs no tokens.
- **A fixed extra buffer on every stop:** simpler, but wastes risk where no level is near; a
  buffer from the market's own wicks fits quiet and busy days.
- **Mental stops (no stop order until a candle closes past it):** removes wick stop-outs entirely
  but leaves a trade unprotected in a real crash; unacceptable while unattended.
- **Unlimited re-entries:** turns one idea into a revenge loop; one re-entry, still behind the
  discipline layer, keeps the emotional-trading guard (ADR-0014) intact.
- **Re-entry from the trade manager in execution:** would need execution to build signals; reading
  the closed trade from the signal module (like `JdbcTakenCalls`) keeps module directions as they
  are.

## Consequences
- Fewer stop-outs by noise, at the cost of a slightly smaller size when the stop moves.
- With Naveen's 15-minute cooldown after a loss, a re-entry within that time is refused by the
  discipline layer; the 30-minute window leaves room after it.
- The stop guard and re-entries are logged ("Stop guard …", "RE-ENTRY #…"); re-entries show as
  ready trades whose reason starts with "Re-entry:".
- The backtest does not model either rule yet.

## Amendment 1 (2026-12-16, IR-10): a re-entry is private to its account

A re-entry comes from one account's own stopped trade, but the decision it fired was published
like a market read, so the pre-trade check ran it for **every** account (Sprint 00 S00-N03 / F07),
and the day replay showed every account's re-entry plans to everyone. Now:

- `DecisionAudience` (execution) says which account a decision is for; `JdbcDecisionAudience`
  reads `ready_trade.fired_decision_id` → `re_entry_of_trade` → `trade.user_id`. The firer links
  the decision before publishing it, so the answer is there when the check runs.
  `PreTradeCheckRunner` checks a re-entry only for that account; market reads still go to all.
- `DayReplaySource.plans` takes the viewing account and leaves out other accounts' re-entries;
  shared plans stay shared.

No migration; re-entry rules, limits and the one-per-stopped-trade rule are unchanged.

## Amendment 2 (2026-12-29): the stop is compared in the real market's prices

A testnet trade stores its stop in the testnet's prices, several points from the real market
(`trade.price_shift`, ADR-0113). `ReEntryRule` compared that stop with **real-market** candles, so
both the depth of the wick and the close back past the stop were wrong by the shift: some good second
tries were refused and some bad ones allowed. `JdbcStopOuts` now takes the shift off, as the trade
reviews already did (ADR-0135). Trades on the real account have no shift and do not change.

Measured on 2026-12-29: testnet gold trades a steady 4.4 points under the real market, while a 5 minute
gold candle spans about 2.8. A replay of the 11 stopped trades that have a shift gave 4 second tries as
stored (the same 4 the app made) and 8 when corrected. All 4 new ones are gold sells, which could
hardly ever qualify before.

The rule and its limits are unchanged; no migration. The price checks and the discipline layer still
decide whether a second try trades.
