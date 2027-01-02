# ADR-0210: What news does on either side of the forecast, and "Trades forming now" on Home

**Status:** Accepted (2027-01-02). Adds to ADR-0167 (past effect of news), ADR-0168 (gold right after news),
ADR-0145 (multi-day trend rule) and ADR-0136 (adopted strategies).

## Context
Naveen asked for an autopilot that trades the news, predicts the market from current and coming news, and, while the
candles build, says which strategy is forming and how far price could go.

The app knew how far prices move after US news, but not which way. The missing piece was the forecast: news moves
prices when the result differs from what people expected. Forecasts of 637 releases (Fed, jobs, core inflation; 2007
to April 2025) were compared with 1-minute prices of gold since 2007 and Bitcoin since August 2017. The tests and
their pass marks were written down before the first run.

**The result tells the direction.** Price 15 minutes after the release against the price just before:

| Result | Gold | Bitcoin |
| --- | --- | --- |
| More jobs than forecast | lower 82 of 115 times, middle -0.24% | no clear direction |
| Fewer jobs than forecast | higher 76 of 103, +0.31% | higher 26 of 36, +0.14% |
| Core inflation above forecast | no clear direction | lower 23 of 31, -0.28% |
| Core inflation below forecast | higher 49 of 72, +0.15% | higher 22 of 29, +0.29% |

**Most of the move comes in the first seconds.** Entering a minute or later in the direction of the surprise earned
nothing steady after costs. Taking a side before the release did not either. The gold trade 5 seconds after the
release (ADR-0168) stays the way to trade it.

## Decision
1. **The AI's read gets both sides.** From 24 hours before a release (was 6) the read lists what a result above and
   below the forecast did to that market, with the instruction to plan both sides and not to enter ahead of the
   release because of it.
2. **Autopilot › News shows the same** under each coming release that was measured: the forecast, last time's number,
   and where price usually goes on either side, in points at today's price. Under 60% one way reads "no clear
   direction".
3. **"Trades forming now" on Home.** For the trend rule and every adopted strategy: side, the candle close that starts
   the trade, its target and its stop, the nearest first. The running candle is closed on paper at prices up to two
   usual candles away, and the strategy's own live rule is asked at each. So the card cannot disagree with the trades.
4. The card only looks. Entries, exits, sizes and safety checks are unchanged.

## Alternatives considered
- **Trading the surprise automatically.** Needs the result within seconds. The free calendar gives forecasts but not
  results, and a minute later the gain is gone.
- **Going with gold for 5 days after a Fed decision.** Good over the whole period (159 cases) but about zero from
  2019 to 2025, and only 8 trades a year. Kept as a lead.
- **A separate formula for "how close is this strategy".** Would drift from the real rule.

## Consequences
- The first read with the new lines is the first one within 24 hours of a jobs or core inflation release.
- The AI's read changes, so this is merged before the exit test starts on 4 January.
- The forecasts themselves are not in the repository, only the counts (`news-surprise.csv`).
- No migration, no extra AI calls.
