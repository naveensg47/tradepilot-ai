# ADR-0015: Market regime switch, tilt detector, daily AI debrief and shadow mode

**Status:** Accepted (product direction, 2026-12-07; builds on ADR-0014)

## Context
ADR-0014 made the product an autopilot behind a discipline layer. Naveen then approved four more
features that serve the same goal, which is to trade with discipline and learn from it:

1. **Market regime switch:** recognise whether the market is trending, ranging or chaotic, then use
   the strategy that fits or stay out.
2. **Tilt detector:** notice revenge trading in the user's *manual* trades and pause them.
3. **Daily AI debrief:** each evening, a short note on what the autopilot did, why, and what it learned.
4. **Shadow mode:** the AI paper-trades alongside the user's own trades, so the two can be compared.

Each needs a decision on *how* it is built and *when*, because each depends on parts of the roadmap.

## Decision

1. **Regime switch: classified by code, confirmed by the AI, proven by backtests.**
   - `analysis` gets a `RegimeClassifier` that labels each candle close as `TRENDING_UP`,
     `TRENDING_DOWN`, `RANGING` or `CHAOTIC` from indicators that ta4j already computes: ADX for
     trend strength, the slope of EMA 50, Bollinger band width, and ATR as a percentile of its last
     90 days for volatility shocks. The label and its inputs are stored with each analysis run and
     passed to Claude as context.
   - **Phase 2a:** a `CHAOTIC` market means no new trades (a skip with the reason "regime: chaotic").
     Other regimes use the one Phase 2 strategy.
   - **Phase 3:** a **playbook per regime** (trend-following for trending markets, mean reversion
     for ranging ones, stay out when chaotic). Each playbook is part of a strategy version and has
     to pass the backtest for its regime before it may trade.
   - The regime picks the playbook; it never loosens a discipline limit.

2. **Tilt detector: a discipline rule for manual trades (Phase 4, with the Trade page).**
   - It lives in `risk.discipline` and scores tilt signals over a rolling window: an entry soon
     after a losing trade (default within 15 minutes), larger size after a loss, rising trade
     frequency, a stop that was widened or removed, and trading outside the user's usual hours.
   - When the score passes a threshold, manual trading pauses for a cooling-off period (default
     30 minutes) with a calm message that says which behaviour triggered it. Ending the pause early
     is a loosening, so it waits for the next daily reset, as in ADR-0014.
   - Each trigger is stored as a `discipline_event` of type `TILT`. The autopilot is not affected,
     because it cannot tilt.
   - Before Phase 4 there are no manual trades in the app, so there is nothing to detect.

3. **Daily debrief: one AI summary a day, over stored facts (Phase 3, Telegram delivery Phase 4).**
   - A scheduled job at a time the user picks (default 21:00 IST) gathers the day's decisions,
     trades, skips, vetoes, regime labels and discipline events from the database, then makes **one**
     Claude call to write the debrief. The output is checked against a JSON schema, with sections
     for what happened, why, and observations, and every number in it comes from code.
   - **"What it learned" never changes the strategy.** Observations are written as *proposals*
     (for example "skips in RANGING markets would have won 4 of 6"). A proposal becomes a change
     only as a new strategy version that passes backtest and paper trading. A system that rewrites
     its own rules overnight is not disciplined.
   - Stored in `daily_debrief`. Shown in the app from Phase 3 and sent on Telegram from Phase 4.

4. **Shadow mode: a simulated twin of the AI next to the user's trades (Phase 5).**
   - The AI decides as usual, but its orders go to a **simulated broker** (the fill and fee model
     built for backtests in Phase 3) using live prices, never to the exchange. The user keeps
     trading manually or on another account.
   - Comparing the two needs the user's own trades, which arrive in Phase 4, and the journal and
     reports of Phase 5. Stored in `shadow_trade`, linked to the decision that made it.
   - Shadow mode is also a safe way to start on a live account: the AI's record builds up next to
     the user's before they let it place real orders.

## Alternatives considered
- *Regime decided by the AI alone:* flexible, but not repeatable and impossible to backtest cheaply.
  Code classifies and the AI adds nuance. *Regime from a trained ML model (for example a hidden
  Markov model):* possible later, but it needs labelled data and tuning. Simple indicator rules are
  explainable and good enough to start with.
- *Tilt detector for the autopilot too:* the autopilot already runs under fixed rules, so tilt is a
  human failure. Its own losing streaks are covered by the cooldown and daily loss limit.
- *Tilt as a warning only:* a warning is exactly what a person on tilt ignores. The pause is short
  and cannot be ended early, which matches the rest of the discipline layer.
- *Debrief that updates prompts or parameters automatically ("self-learning"):* this sounds good
  but silently changes a strategy that was proven, which breaks the go-live gate. Rejected:
  observations become proposals instead.
- *Debrief written per decision instead of per day:* this costs more and is noisy. The per-decision
  reasoning already exists on AI Insights.
- *Shadow mode using the testnet:* the testnet runs on separate accounts and prices, so a comparison
  with live manual trades would not be fair. A simulated broker on the same live prices is.

## Consequences
- `analysis` gains `RegimeClassifier` (Phase 2a), plus regime playbooks in strategy versions
  (Phase 3). `risk.discipline` gains the tilt detector (Phase 4). `journal` gains the debrief job
  (Phase 3) and the shadow comparison (Phase 5). `backtest` exposes its simulated broker for shadow
  mode.
- New tables (planned): `daily_debrief`, `shadow_trade`. Columns: `analysis_run.regime`, and
  `discipline_event.type` gains the value `TILT`.
- Extra AI cost: one call per day for the debrief. The regime switch adds no calls.
- New UI: a regime label on Instrument detail, AI Insights and the decision feed; a **Daily debrief**
  page under Autopilot; a cooling-off panel on Trade; a **You vs AI** tab on Portfolio / Reports.
