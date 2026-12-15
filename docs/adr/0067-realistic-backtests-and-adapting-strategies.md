# ADR-0067: Realistic strategy backtests, robustness checks and adapting adopted strategies

**Status:** Accepted (2026-12-15; Naveen: "backtesting involves a lot of factors, apply them and
find better strategies", and adapt the selected strategies)

## Context
The strategy lab (ADR-0030, ADR-0032) chose strategies on the older 70% of up to two years of
real-market candles and judged them on the newest 30%. Its replay was already pessimistic about
fills (stop wins when one candle hits both, gaps fill at the open), but it left out several things
a real trade pays or a real trader would check:

- **Costs.** One fee rate for every instrument (Delta lists Tether Gold at 0.01% maker and taker,
  BTC at 0.02% and 0.05%), no bid-ask spread, the same slippage on a stop in a fast market as in a
  quiet one, a target that fills the moment it is touched, and no perpetual funding.
- **Luck.** Thousands of combinations were tried and the best training score won. The best of
  thousands is partly luck: a lone lucky stop and target, an edge earned in one month, or one that
  vanishes if costs rise a little, all looked the same as a real edge.
- **Window.** The common window waited for the 4-hour candles to warm up (600 candles, 100 days),
  which threw away the first 100 days of gold's short history for every candle size.
- **After adoption.** Nothing checked whether an adopted strategy kept working. Markets change; a
  strategy can quietly stop paying.

## Decision
1. **Realistic replay costs** (`CostModel`, `FundingRates`, `FastSimulator`):
   per-instrument maker and taker fees (`tradepilot.research.costs`, Delta's listed rates), 18% GST,
   half the bid-ask spread on every market fill, slippage, extra stop slippage of 5% of the average
   true range, a target fills only when the price trades one tick beyond it, and **real funding**
   loaded from Delta (`FUNDING:<symbol>` history, settled every 8 hours: longs pay a positive rate,
   shorts receive it). Without funding history a flat 0.01% per settlement is charged to both sides.
   Each trade records its cost in R.
2. **Robustness checks**, all shown to the trader as plain sentences (`RobustnessReport`):
   - *Not a lucky setting*: the ranking blends a strategy's training result with its neighbouring
     stop and target settings (a neighbour without enough trades counts as zero).
   - *Steady while chosen*: the training months are cut into 3 parts; the score is scaled by the
     share of parts that made money, and most must.
   - *Made money on new months*, *Steady across quarters*, *Enough trades* (as before).
   - *Still pays with higher costs*: the unseen months are replayed again with every cost 1.5 times
     higher (`stress-factor`); the result must stay positive.
   - *Edge is not luck*: 1,000 bootstrap resamples of the unseen trades; at least 70% must have a
     positive average (`min-edge-confidence-pct`).
   - Reported, not gated: a 1,000-shuffle Monte Carlo "worst likely dip" (95th percentile drawdown).
   "Held up" now means every check passed; "Promising" also needs the higher-cost replay positive.
3. **Window from the earliest warmed-up candle size**: longer candle sizes just start later.
4. **Two new setup families** (`SetupRules`, used live too): `SWEEP_RECLAIM` (a run past the recent
   low or high that closes back inside: a failed stop hunt) and `TREND_DIP` (RSI recovering from a
   shallow dip while price holds above or below a slow EMA).
5. **Daily health check and adaptation** (`StrategyHealthService`, Flyway V36 `strategy_health`,
   07:00 IST): each adopted strategy, or playbook part, is replayed on the last 90 days with the
   same costs and the account's limits, and judged (`HealthJudge`): *quiet* (fewer than 8 trades),
   *healthy*, *weakening* (flat or losing, or a losing month far below the promise) or *broken*
   (losing and either deeper than the worst likely dip or worse than -0.25R a trade). When it is
   weakening or broken, a focused one-year search of that instrument and style runs; a strategy or
   playbook that passed every check and beat the old one's last 90 days by 0.05R a trade is adopted
   in its place. A broken strategy with no replacement is stopped, so the AI reads the market on
   its own again. `auto-adapt: false` turns this into suggestions. A Telegram "Strategy check"
   alert tells the trader. `GET /api/v1/strategy-health`, `POST /api/v1/strategy-health/check`.

## Alternatives considered
- **Full walk-forward re-optimisation (rolling windows, re-chosen every month).** Closer to
  textbook, but it multiplies the search time by the number of windows and still needs the same
  luck checks. The 3-part training check plus the daily health check give most of the benefit.
- **Deflated Sharpe ratio for multiple testing.** Needs a reliable count of independent trials
  and many trades per strategy; with 20-50 unseen trades the bootstrap and cost stress are easier
  to explain and act on.
- **Price-relative (ATR or percent) stops.** BTC fell from about 97,000 to 45,000 over the two
  years, so a fixed 500-point stop means different things at each end. Changing this touches the
  live trade plan and adopted strategy storage; it is the next step, not this one.
- **Swap strategies only by hand.** Naveen wants the autopilot autonomous and learning daily;
  replacement is limited to strategies that passed every check, is logged, alerted and reversible.

## Consequences
- Fewer, better results: on 2 years of real Delta history the search now finds 3 gold strategies
  that pass every check (1 before these changes, with the old costs) and one BTC playbook; scalp
  strategies on gold still fail after costs.
- Searches stored before this ADR have no `robustness`; screens show them as before.
- The daily check runs a search when a strategy weakens, so it can take a minute and is skipped
  while another search runs (retried the next morning).
