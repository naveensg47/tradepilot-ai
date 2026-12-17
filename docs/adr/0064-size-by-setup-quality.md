# ADR-0064: Size by setup quality (A+ full size, weaker setups half)

**Status:** Accepted (2026-12-15; daily idea approved by Naveen)

## Context
Every allowed trade risked the same share of the balance (3% by default, ADR-0038). A trade the AI
is very sure of, with a strong checklist and the bigger trend behind it, risked exactly as much as
a marginal one. Professional traders size up their best setups and size down the rest; that keeps
more trades on (Naveen: rules must not block trades) while the weaker ones cost less when they
fail. Naveen approved: A+ setups risk the full per-trade risk, weaker setups half, never above his
cap or the shared BTC/gold cap.

## Decision
1. **Grade, don't gate.** `SetupQualityRule` (risk module, pure core) grades each signal:
   - **A+** when the AI's conviction is at least 4 of 5, the checklist score is at least 75, and
     the 1h and 4h trends point the trade's way (`BigPicture.agrees`, ADR-0033);
   - **Standard** (weaker) otherwise. Unknown facts (no score, no trend read) count as not met,
     so missing data never sizes a trade up.
   The grade never blocks a trade.
2. **Share of the full risk.** `PreTradeRequest` carries the grade and its share (1 for A+, 0.5 for
   weaker). `DisciplineRules.allowedRisk` multiplies the full risk (setting, hard cap, request) by
   the share **before** the after-loss cap, so a weaker setup after a half-size loss stays at half
   instead of shrinking to a quarter, a quarter of that, and so on.
3. **Caps still hold.** The share is at most 1 and is applied inside the pre-trade gate, before the
   shared BTC/gold cap (ADR-0062). So no trade ever risks more than before this ADR.
4. **Recorded.** `pre_trade_check.setup_grade` (Flyway V35) stores the grade; the Autopilot feed
   and the Trades page show "A+ setup · full size" or "Weaker setup · half size". The log line
   "Decision … sizing: …" gives the reasons.
5. **Settings** `tradepilot.discipline.setup-quality.*` (enabled, min-conviction, min-score,
   need-big-picture, weaker-share); a share outside (0, 1] falls back to 0.5.

## Alternatives considered
- **Let the AI choose the size.** Rejected by ADR-0014: the AI never sets size. Conviction is only
  one of three inputs here, and code applies a fixed rule.
- **Continuous sizing (risk × score / 100).** Harder to read and to check by eye; two tiers are easy
  to explain and to measure later (Reports can split results by grade).
- **Size A+ above the setting (for example 1.5×).** Would break "never exceed the user's cap".
- **Block weaker setups.** Too strict; Naveen wants trades taken.

## Consequences
- With the default 3% risk, A+ trades risk 3% and weaker ones 1.5%.
- A losing streak of weaker trades costs half as much; the after-loss rule still caps the next
  trade at what the losing trade risked, so an A+ right after a half-size loss is also half size.
- The backtest and the map replay report R multiples, so they are not affected; they do not model
  the grade.

## Amendment 1 (2026-12-16, IR-08): truthful grade

Sprint 00 found two ways the grade over-claimed (S00-N01, S00-N02):

- With grading switched off, every check was stored and shown as **A+**, although nothing was
  graded. Grading off now carries `SetupGrade.UNGRADED`. It is stored as `NULL`, which fits the
  V35 check constraint without a new migration and already means "no grade to show"; the pages
  show no badge. Trade-off: "graded before V35" and "grading off" both read as no grade. A later
  migration can widen the constraint if that difference is ever needed.
- The badge said **half size** for every weaker setup, but `weaker-share` is configurable. The
  badge now shows the grade with the risk the trade actually used (`riskPct`, already on both
  views), for example "Weaker setup · 1.5% risk". The grade never implies a size.

Sizing itself is unchanged: same rule, same shares, same caps.
