# ADR-0038: Default risk per trade 3%; every limit the trader sets may go up to 50

**Status:** Accepted (2026-12-11; amends the hard caps of ADR-0014 and ADR-0022)

## Context
ADR-0014 hard-capped risk per trade at 1% and leverage at 5x, with a 0.5% default, to protect a new
account. Naveen (2026-12-11): "keep the risk cap to 3% default, and the user can set it to his own
value. Don't restrict manual settings. Give up to 50% on everything." The account trades on the
testnet while the AI learns, and he wants the size and limits to be his choice.

## Decision
- Risk per trade defaults to **3%** (`tradepilot.signal.risk-pct`, `DisciplineSetting.RISK_PCT`).
- The largest value a trader may set is **50** for every limit: risk per trade 50%, daily loss limit
  50%, leverage 50x, trades per day 50, open trades 50, losses in a row 50. Break length, news pauses
  and the minimum signal score keep their own ranges (minutes and a 0-100 score).
- Other defaults are unchanged (daily loss 3%, 4 trades a day, 2 open trades, leverage 5x).
- Flyway V23 moves the database checks to the same outer limits, and moves accounts still on the
  old 0.5% default to 3%. Any other stored value was the trader's choice and stays.
- "Tighten now, loosen at the next daily reset" (ADR-0022) stays: it delays a loosening, it does not
  forbid it.
- After a loss, the next trade still never risks more than the losing one (anti-revenge rule,
  ADR-0014).

## Alternatives considered
- **Keep the 1% hard cap.** Rejected by Naveen: his account, his choice.
- **No upper limit at all.** A typo (500 instead of 5) would size a trade beyond the balance; 50 is
  the line Naveen gave.

## Consequences
- With 3% risk and the default 5x leverage, tight gold stops are often capped by leverage, not by
  risk; raise leverage in Settings > Discipline to let 3% apply in full.
- Bigger losses are possible on a bad day, bounded by the daily loss limit the trader sets.
- Real money stays off (`tradepilot.trading.live-enabled: false`) until the scorecard proves profit.
