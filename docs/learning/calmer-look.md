# Learning guide: a consistent look with design tokens

Decisions and alternatives: [ADR-0123](../adr/0123-calmer-professional-look.md).

## 1. What to read, in order

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `index.css` | `@theme` and `:root`: the tokens; `@utility surface` |
| 2 | `lib/tradeLadder.ts` (+ test) | Turning prices into 0 to 100 positions, one formula for buys and sells |
| 3 | `components/TradeLadder.tsx`, `workspaces.css` | Drawing those positions with plain HTML and `left: n%` |
| 4 | `components/CandleChart.tsx` | `rangeWithTrade`, `roomForNames` |
| 5 | `lib/dayChange.ts`, `components/MarketTicker.tsx` | The 24-hour change, and saying nothing when history is short |
| 6 | `pages/HomePage.tsx` | The `alerts` list |

## 2. Concepts

**Design tokens.** Screens name a role (`slate-900` is "panel", `--line` is "border") and one file
says what it looks like. Pointing the cyan names at the accent colour changed dozens of places
without touching them.

**Tabular numbers.** Most fonts have two sets of digits. `font-variant-numeric: tabular-nums` picks
the equal-width set, so prices do not jiggle as they tick and columns line up. In Inter it widens
the hyphen too, so words such as "break-even" should not use it.

**A sign instead of two cases.** `sign = LONG ? 1 : -1` turns "above is good" and "below is good"
into one formula. Fewer branches means fewer places for a buy/sell mix-up.

**Derived, not stored.** The Home warnings are worked out from the queries during each render. No
state has to be kept in step, so a warning cannot outlive its cause.

## 3. Try it

1. Change `--color-slate-900` in `index.css` and watch every card follow.
2. In `tradeLadder.test.ts`, add a trade whose stop trailed past target 1. Which steps remain?
3. Set `MAX_STRETCH` to 1 and to 5 with a swing trade open, and compare the candles.
