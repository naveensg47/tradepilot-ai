# Weekly "what if" report (ADR-0058, Phase 4/5)

## What changed
Every Sunday at 20:00 IST Telegram sends "🔁 What if": the week's AI calls replayed under other
rules, with what stands out ("Conviction 4-5 calls averaged +0.40 R a call, against -0.20 R").
Ask any time with `/whatif`; `/debrief` sends the latest morning report. Reports › What if shows
the full table for 7, 14 or 30 days. The nightly review also reads two weeks of findings, so the
AI's lessons pick up patterns that one day cannot show.

## Flow
```
ScorecardService.lastDays(n)  every call with its tracked result (WIN/LOSS/FLAT/MISSED/LIVE)
JdbcTakenCalls                decision ids behind trades and fired ready trades
  → WhatIfCalculator.compute   (pure)
      finished calls → R = points / planned risk
      scenarios: every / traded / skipped / conviction / instrument / side / session / exit rules
      findings: both sides >= 8 calls and averages differ by >= 0.15 R
  → WhatIfReport
      → GET /api/v1/reports/what-if        Reports page
      → WhatIfText.message                 Sunday alert, /whatif
      → findingsForReview (14 days)        nightly review facts
```

## Concepts
- **R multiple.** Dividing a result by the risk taken makes trades of different size and
  instrument comparable. +2 R means "won twice what was risked".
- **Expectancy** is the average R per call: positive means a rule makes money over many calls.
- **Minimum sample.** Eight calls a side is still small. The threshold stops the report from
  "finding" noise; the review weighs findings, it does not obey them.
- **Counterfactual estimates.** The exit rules use only the highest target reached, so they are
  labelled estimates. A tick replay would need stored ticks.
- **Pure core, thin shell.** All maths is in one class with no database or clock, so the unit
  test checks every number by hand.

## How to explore
- `WhatIfCalculatorTest`: R totals, drawdown, exit estimates, findings, sessions, message text.
- `GET /api/v1/reports/what-if?days=30` in Postman (folder "Reports").
- Send `/whatif` to the bot once Telegram is set up.
