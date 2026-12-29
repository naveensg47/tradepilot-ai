# 0170 · Score ideas on the real market, also across time the app was off

Accepted (2026-12-29). Flyway V82. Amends ADR-0019.

## Context

AI Insights showed a gold sell of 28 December 10:08 IST as a win of 0.46 R. The real price had passed
its stop at 10:26, while the app was off. Two causes, both older than this idea:

1. **Gaps were skipped.** At a start the tracker replayed only candles already stored, but the missing
   ones are downloaded a few seconds *after* a start. While the app kept running through a sleep of the
   Mac or a cut feed there was no replay at all. The first live price then ended the idea at its time
   limit, at whatever the price was by then.
2. **Ideas were scored on testnet prices.** The AI plans on the real market (ADR-0034) and trades are
   judged there since ADR-0113, but the tracker still followed the testnet's own price, which can stay
   several points away. Sells were often recorded as never entered.

All 145 finished ideas were replayed on real 1-minute candles with the tracker's rules: **63 had a
different ending**. Six of them were closed at the first price after a gap; the rest come from testnet
prices.

| | Won | Lost | Never entered |
| --- | --- | --- | --- |
| Recorded | 25 | 64 | 56 |
| On the real market | 42 | 85 | 18 |

## Decision

- **Real-market prices only.** The tracker listens to `RealMarketPriceEvent`. When the testnet stands
  in for a silent real-market feed, its prices are not used; that time counts as a gap.
- **A gap is replayed before live prices go on.** After a start, or when an idea saw no price for 60
  seconds, it waits until the market's 1-minute candles since its last check were replayed. That runs
  every 10 seconds, outside the lock, and is retried until the exchange has the candles. An idea is
  never closed on a guess.
- **Old results are corrected once.** V82 lists every idea so far. `SignalRechecker` scores 20 a minute
  again with the same rules and replaces a result that ends differently or is more than 0.05 R off. The
  first result and its steps stay in `signal_recheck.first_result`.
- The stated paper rules become `paper-v2`.

## Alternatives

- *Wait for the stored 5-minute candles at a start.* Leaves sleep and feed cuts open, and 5 minutes
  hide whether entry or stop came first more often than 1 minute does.
- *Keep testnet prices, fix only the gaps.* 57 of the 63 wrong results would stay possible.
- *Leave old results alone.* The AI's feedback, the nightly review and Naveen all read them.

## Consequences

- The scorecard, the ideas list and the AI's own feedback change once, within about ten minutes of the
  first start. Texts already written by a nightly review are not rewritten.
- Results of real testnet trades are not touched; they come from Delta's fills (ADR-0154).
- Live prices are the mark price, candles are traded prices; the two differ slightly. Within the
  minute a gap starts or ends in, up to 30 seconds may be judged by that minute's open and close only.
- Without a real-market feed (`TRADEPILOT_REAL_MARKET_PRICES=false` on the testnet) ideas are scored
  from candles alone, about a minute late.
- To undo a correction, read `signal_recheck.first_result`.
- Tests: `SignalTrackerTest`, `SignalRecheckerTest`, `JdbcSignalTrackingRepositoryIT`.
