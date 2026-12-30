# ADR-0036: Prediction scorecard: every call and how it turned out

**Status:** Accepted (2026-12-11)

## Context
Naveen (2026-12-11): "I am more interested in your trades, how well they do, how your prediction
goes. That's the core." He accepts a 65-70% win rate in exchange for many more trades
(ADR-0035), so he needs a plain record of calls against outcomes to judge it.

The signal tracker (ADR-0019) already follows every signal on live prices: whether the entry came,
the best target reached, the result in R. Testnet fills do not matter for this question: a call
that the testnet could not fill was still a prediction.

## Decision
- `ScorecardService` (module `signal`) reads the signal decisions of the last 1-90 days and turns
  each into a **call**: direction, entry, stop, TP1/TP2/TP3, TP1 and stop distance in points, and
  a result: WAITING, LIVE, MISSED (entry never came), WIN, LOSS or FLAT, with the points kept
  (tracker result in R times the risk in points, so partial exits count).
- Totals per instrument and for all: calls, wins, losses, win rate (wins out of wins plus
  losses; missed and open calls are not counted), TP1/TP2/TP3 hits, points won, lost and net.
- `GET /api/v1/insights/scorecard?days=7` (signed-in). No new table: computed from `signal` rows.

## Alternatives considered
- **Score real exchange trades only.** Testnet fills are patchy and would hide most predictions.
  The trade journal still shows real fills.
- **A stored daily summary table.** Not needed at this volume (at most 500 calls read); add one if
  the page gets slow.

## Consequences
- The win rate and the points are the tracker's paper results: before fees and without
  slippage. The page says so.

## Amendment 1 (2026-12-17): the whole period, or a visible cut (R09)

**Problem.** The scorecard read the newest 500 signals and then kept those inside the period. A
busy period of more than 500 signals lost its oldest calls without a word, and the totals, the
nightly review, the what-if report and the AI's "recent calls" all read the same short list.

**Decision.** `DecisionRepository.findSince(outcome, since, limit)` filters the period in SQL
(newest candle first, ties by newest id). The scorecard asks for 5,001 rows and keeps 5,000, far
more than 90 days of signals. If the period still holds more, the scorecard sets
`truncated = true` and logs a warning. It also carries `assumptionsVersion` and `assumptions`, the
paper rules from ADR-0019 amendment 1, so the page can say what the numbers mean.

Evidence: `ScorecardServiceTest` (`aPeriodWithMoreCallsThanTheCapIsMarkedPartialNotSilentlyCut`,
`aCompleteCardSaysSoAndStatesItsPaperRules`, `pointsKeepTheRPrecision`) and
`JdbcDecisionRepositoryIT.findSinceReadsTheWholePeriodInSqlNewestFirstWithIdTieBreak`.

## Amendment 2 (2026-12-31): an idea given twice counts once on the page

**Problem.** When the 15m and the 5m candle close at the same moment, the AI can give the same trade
twice. In the 30 days to 31 December there were five such pairs among 177 calls, all since 29
December: three won twice, one lost twice and one missed its entry twice.

**Decision.** `GET /api/v1/insights/scorecard` returns `Scorecard.countingRepeatsOnce()`: calls on the
same market and side, at the same entry price and made within a minute, are one idea. The call made
first stays, whatever the results, so the choice cannot flatter the score. `repeats` says how many
were left out and the page shows it.

**Left as it is.** The AI's recent calls (`RecentCalls`), the nightly review and the what-if report
read the service directly and still count every call. Changing what the AI reads would change its
decisions in the middle of running tests, so that is a separate choice.

**Alternative.** Not asking the AI twice. That would also save a call, but it changes which trades are
found, so it is not part of a display fix.
