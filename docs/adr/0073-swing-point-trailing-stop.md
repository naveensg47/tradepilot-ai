# ADR-0073: Trail the stop under 5 minute swing points after target 1

**Status:** Accepted (2026-12-16; daily idea approved by Naveen)

## Context
After target 1 the trade manager (ADR-0026, ADR-0041) trailed the stop a fixed 2 ATRs behind the
best price at each close of the signal's candle size (15m or 1h). A fixed distance is too tight in
a clean trend with deep pullbacks (the winner is stopped on noise) and too loose when the move
ends (the stop sits 2 ATRs away while the price rolls over). Traders trail under structure
instead: each new higher low in an uptrend is where buyers last defended.

## Decision
1. **Swing stop.** After target 1, at each **5 minute** close the manager computes
   `StopRules.swingStop`: the newest confirmed swing low (a low below the 2 candles on each side;
   ties do not count) minus **0.1 ATR**, rounded to the tick on the loose side. For a short, the
   newest swing high plus the buffer.
2. **Only tightens.** The usual rules hold: the stop never loosens, moves by at least a tick and
   keeps the minimum gap from the price (0.25 ATR), so Delta never triggers it at once.
3. **Fallback.** Until a swing has formed (or with `swing-trail: false`), the old ATR trail is used.
   After target 2 the tighter of the swing stop and the close 1 ATR trail is used, so the profit
   lock of ADR-0041 is never weaker.
4. **Data.** The manager keeps the last 30 5-minute candles per instrument from the candle-close
   events, in memory. After a restart the swing trail needs about 25 minutes of candles; the ATR
   trail covers the gap.
5. **Settings** `tradepilot.trading.manager.swing-trail`, `swing-timeframe` (5m),
   `swing-strength` (2), `swing-buffer-atr` (0.1), `swing-lookback` (30).
6. **Visible.** The trade event says "Stop moved under the last 5m swing low: A to B", so the
   Trades page and the live trade on the chart explain every move.

## Alternatives considered
- **Chandelier / ATR multiple tuning.** Still a fixed distance; does not follow structure.
- **Swings on the signal's candle size (15m/1h).** Too slow for scalps; the trade is often over
  before a 1h swing forms.
- **Strength 1 (one candle each side).** Too twitchy on 5m gold; 2 is the common definition.
- **Read candles from the database each pass.** One query per trade every 2 s; the in-memory buffer
  from events is enough.

## Consequences
- Adopted strategies (ADR-0031) keep their tested fixed exits; only standard AI trades change.
- The backtest replays the old ATR trail (it uses the pre-ADR settings constructor); its numbers are
  slightly conservative for trending days. A follow-up can replay swing trails on 5m history.

## Amendment 1 (2026-12-21, ADR-0114)
A trade planned on a bigger chart than the swing trail's (an intraday trade on 15m, a swing on 1h)
trails under the swings of its own chart; 5 minute swings would take it out on its first pullback.
Scalps and trades on 5 minute candles are unchanged.
