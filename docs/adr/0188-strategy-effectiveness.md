# 0188 — Strategy records and a private sizing comparison

Proposed against f87c4cf7. No migration or trading policy changes. This is an exposed historical sample, 11–29 December 2026 UTC. Do not access prospective windows or ask a model. No ranking or live promotion from this study.

## Before inspection

J1–J2. Require the trade owner to match the adopted strategy owner when adding up earlier uses of the same strategy. Keep the existing selection of market, style, candidate, playbook, regime and venue. Test isolation with synthetic records. Do not change trial, sizing or order decisions.

J3. On the designated owner's TESTNET creation cohort report lifecycle counts and settled gross, fees, net, downside and concentration in original risk units by market, source, strategy and recorded style. Use the playbook fingerprint where available, else the candidate fingerprint for an adoption. Preserve the three independent fixed rules. Separate unlinked records and unknown styles. Never treat the AI opinion written after entry as a decision. Reject ambiguous joins and report missing or provisional outcomes.

J4. One challenger only. Replay the existing ADR 0138 rule with default thresholds on the most recent 60 eligible market results. Keep its style fallback. When at least eight of those outcomes have the same source, strategy and recorded style as the next trade, use only those outcomes instead. Otherwise copy the baseline share. Exclude independent fixed rules from both sizing histories. Use only results closed and available strictly before the pre-trade check. No future corrections or later strategy state. Start both histories empty. Compare on identical completed trades with the same observed risk denominator. This isolates the size multiplier, without assuming actual historical configuration, rounding to contracts, safety overlays or capital reinvestment.

J5. Compare net R including modeled funding, doubled recorded fees as stress, and random placement of the same number of half weights within market and style. Run 9,999 draws with seed 188. Show changes, best-day sensitivity and whole UTC check-day paired effects. Use two market comparisons. Require 30 changed trades and 12 informative days before interpreting any difference. Historical results remain descriptive even then. J6 covers synthetic adversarial checks, offline reproduction and coverage. Keep outputs private.

## Review note

Claude, 2026-12-30, checked on made-up trades only. The registered interval cannot answer J5. A strategy needs eight closed results of its own before the challenger can differ, so about 35 trades in a market changed less than one size on average, against the 30 required. About 150 trades a market is where the limit starts to be reached. The rules and limits stay as registered. Do not run the sizing comparison on the December trades: it can only answer `insufficient`. A later sample needs its own interval, fixed before its results are seen.
