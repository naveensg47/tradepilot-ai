# 0189 — Forward check of strategy-specific sizing

Registered on 30 December 2026 against 05ef670f before observation. This addresses the sample limitation in ADR 0188. One comparison per market, no variant search. No model calls, deployment or changes to trading.

K1. Use the designated account's TESTNET creations from 1 January through 30 June 2027 UTC. Require checks inside that window too. Allow seven days to settle. First evaluation on or after 8 July 2027 UTC. Do not inspect outcomes early, extend the window or reuse December. This overlaps other studies and is not an independent replication of them.

K2. Reuse J attribution, exclusions, cost model and cold-start default Java sizing comparison unchanged. Reject incomplete links. Keep independent fixed rules outside sizing. Report exclusion counts and settlement coverage. Use only prior results available strictly before each check.

K3. Separate BTCUSD and XAUTUSD. Require 150 eligible trades per market as a planning floor, 30 actual size differences and 12 informative UTC check days. Count changed trades even if their effect is zero. A large cohort alone cannot establish a contrast.

K4. Require positive incremental R after modeled funding, after doubling fees and after omitting the best day. Require both one-sided whole-day sign and within-style random-placement tails at most 0.025 (two markets). Withhold review if more than 5% of closed nonfixed records were excluded or fallback funding settlements exceed 5% of eligible trades. No inference about unfilled orders or profitable absolute performance.

K5. Save only private aggregates. Preserve the first completed evaluation locally, including insufficient samples. A local receipt cannot prevent deliberate deletion or another machine rerunning. Database revisions and full-size carry through partial exits remain limitations. Any passing market warrants independent review only.

K6. Verify with synthetic PostgreSQL and offline tests, including the time lock, boundary cases, sparse samples, adverse costs, repeated evaluation and market isolation. No live promotion.

## Review note

Claude, 30 December 2026, before the window opened. Dates and evidence limits are as registered, except coverage in K4: the first draft allowed no excluded record at all. The app marks an exit price as estimated when the exchange history has a gap, so one such trade in six months would have held even a good rule. The limit is now 5%, and the counts are reported.

On made-up six-month samples, no-skill sizing passed in 0 of 48 runs. With 300 trades in a market, a large difference between strategies passed in 10 of 16 runs and a mild one in 1 of 16. So `HOLD` does not show that sizing by strategy is useless. It can also mean that the difference is too small to see in six months.
