# ADR-0020: Plain language first on AI Insights, technical detail on demand

**Status:** Accepted (Phase 2a, 2026-12-07)

## Context
Naveen reviewed AI Insights and found it too technical for an ordinary trader. A card said
things like "Conviction 4/5 · R:R 2.4 · Pullback to EMA 20 in an uptrend, ADX 31". The detail
panel opened with regime labels, indicator values and R multiples. A beginner cannot tell from
that what the AI did, at which price, or whether it made money.

The technical record still matters: Naveen is learning how the system thinks, and audits need
the exact inputs.

## Decision
- **Two layers on every decision.**
  - Shown first: what the AI did (Buy, Sell or No trade), the three prices that matter (get in,
    stop-loss, take profit), one plain sentence of why, and the result in money.
  - Behind a "Details for learning" fold: everything that was there before, unchanged.
- **The AI writes the plain sentence.** The Claude verdict gains a `summary` field: at most 25
  words, no indicator names, no R, no regime labels, no prices, starting with "Buying:",
  "Selling:" or "Staying out:". The prompt becomes `setup-judge-v2`. Claude writes `summary`
  last, after `reasoning` and `keyFactors`, so it summarises reasoning that already exists. The
  technical `reasoning` stays as it was.
- **Code writes everything else.** The headline ("Buy Bitcoin at 67,000. Stop-loss 66,500. Take
  profit 67,500 to 68,500.") and the skip reasons in everyday words are built by the UI from
  stored fields. Prices never come from the AI (ADR-0014).
- **Money instead of R.** The API adds `resultUsd` = result in R × money at risk on the reference
  account. The UI says "Stop-loss hit · lost $49.80". R stays in Details, because it is still
  the right unit for comparing BTC and gold (ADR-0019).
- **No migration.** `summary` lives inside the existing `ai_judgement` JSONB column. Decisions
  made before v2 have no summary, and the UI then shows only the code-built headline.

## Alternatives considered
- **A second, cheaper AI call to rewrite the reasoning.** Doubles calls and latency for one
  sentence the first call can write in about 30 extra output tokens.
- **Build the sentence in code from indicator values.** Predictable, but it reads like a
  template, and it cannot say why the AI judged the way it did.
- **Remove the technical panel.** Simpler, but it throws away what Naveen needs to learn and what
  an audit needs.

## Consequences
- Changing the prompt is a strategy change (ADR-0014), so decisions carry `setup-judge-v2` and
  can be compared with v1.
- Each call costs roughly 30 more output tokens.
- The model can still slip a technical word into `summary`. The prompt forbids it and gives an
  example. A code-side word filter can be added later if it happens in practice.

## Amendment 1 (2026-12-29): the closing price, and whose trade it was

AI Insights showed how an idea ended but never at what price, and it did not say that the result was
the idea followed on paper. Now:

- `DecisionSummaryView` carries `paperExit` (where the paper trade ended) and `trade` (the signed-in
  account's own order: entry, closing price, reason, result after fees). A decision has at most one
  trade per account, so it is looked up by decision id and is found however old it is.
- The list shows one ending. Your own trade wins once its entry filled ("Your trade: in at ...,
  closed at ..."); otherwise it is the paper one ("On paper: closed at ...").
- The open idea shows both, apart: your trade under "Your account", the paper one under the plan.
- *Rejected: matching the newest 200 trades in the browser.* That is what "Your account" did, and it
  had to say "not known" for older ideas.
- Testnet fills can differ from the idea's real-market prices, and the page says so.

## Amendment 2 (2026-12-31): why an idea was not traded

"On paper" did not say that an idea never became an order, or why. Naveen took such rows for trades
the autopilot had made in practice mode. Now:

- `DecisionSummaryView` carries `check`: what the safety checks said for the signed-in account, as
  codes. The screen turns them into words, as it does everywhere else.
- The list and the opened idea say it: "Not traded: already in a gold trade". Every reason is named
  when there are several. An order that was not placed, not filled or cancelled says so too.
- The paper result stays, one line below. Without a stored check nothing is claimed.
- *Rejected: reading the checks from `/autopilot/checks` in the browser.* It returns only the newest
  ones, so older ideas would have no reason.
