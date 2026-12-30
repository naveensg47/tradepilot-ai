# 0178 — Countertrend entries and opportunity quality in shadow

Proposed. No migration. This protocol is frozen before the new runs. ADR 0177 defines the clock, markets, 50-day direction, development dates, fees, actual funding and random controls. Keep its five counted series. Add two rules on two markets, four more tests, for nine counted market series across B. B6 consumes these exact rules and adds no trade variant.

## Rules

- B2. In an uptrend, require the latest complete UTC hour to exceed the prior 24-hour high then close strictly inside that earlier range. Short at the registered time. Mirror for longs in a downtrend. Random controls also trade against the same daily direction, matched by Monday week. No sweep size parameter.
- B5. For each hourly close take the six-hour change signed by the daily direction, subtract a market round trip estimated at that close including spread, slip and taxed taker fees, then divide by the sum of the six absolute hourly changes. Rank against the previous 168 hourly scores for that instrument, excluding the current one. Use midranks for ties. Select the upper quartile (rank at least 75%) and follow the daily trend. Flat paths and missing inputs are unavailable. One threshold, no fitting or bucket search. Compare against random hours in the same trend direction and week.
- B6. Replay existing decision timestamps with the last complete hourly features. Keep signals beside the recorded decision in a private offline report. No joint selection rule, no prompt injection and no production access to the output. Suppress any recommendation. No deployment or claims of improved AI results.

## Evidence boundary

The two historical intervals from ADR 0177 are development and previously exposed replay only. No retuning. Reserve 4 January through 2 May 2027 UTC inclusive (17 complete Monday weeks) for a single prospective measurement after 3 May UTC. Require the first and last candle and hold if more than 1% of the hours lack inputs. Report every missing hour. Never use these dates for development. Keep the existing A6 study unchanged. For a research lead require positive net and excess, eight informative weeks and both registered one-sided probabilities at most 0.05/9. Earlier B verdicts were all negative. Keep failing and indeterminate studies in the ledger. A new rule requires a new window.

## Review change before the window opened

Changed on 30 December 2026, before any final data existed. The first version reserved eight weeks. With eight weeks the week test can only return 1/256 or multiples of it, so the 0.05/9 limit required all eight weeks to beat random. In synthetic runs that resampled development weeks, a Gold B2 rule earning about one point net per trade passed 17 of 100 times over eight weeks and 65 of 100 over 17. Rules and limits are unchanged. No further change to dates, rules or limits after 4 January 2027.

ADR 0177 kept its own studies out of the A6 period. This window overlaps the A6 calendar dates. It reads market prices only and leaves the A6 rules, data and evaluation date unchanged.
