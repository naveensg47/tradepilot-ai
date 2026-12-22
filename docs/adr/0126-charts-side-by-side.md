# ADR-0126: Bitcoin and gold charts side by side

**Status:** Accepted (2026-12-22; Naveen said yes to "Bitcoin and gold charts side by side on one
screen")

## Context
The app trades two markets, but a chart page shows one. To see whether gold and Bitcoin move together,
or what the AI plans on both, the trader had to switch pages and remember the first chart.

## Decision
Frontend only, from endpoints that exist.

1. **Its own page**, `/markets/side-by-side`, opened from Markets and from each instrument's chart.
   Each half has the live price, the candles, the open trade, key levels, waiting trades and the AI's
   plan, drawn and in words. It stacks on screens narrower than 1280 px.
2. **One candle size and one set of layer buttons** for both. Two sizes would put different times next
   to each other.
3. **The charts move together.** Scroll, zoom or point at a candle on one, and the other shows the same
   time. Only the chart being used leads; a chart that moves on its own (a new candle, room made for
   the plan) does not push the other.
4. **Counted from the newest candle**, so the charts line up even if one has fewer candles loaded.
5. **Every followed instrument** gets a chart, so a third one needs no code here.
6. **Never old.** As on the instrument page, trades and plans that could not be refreshed are hidden
   and the page says so.

## Alternatives considered
- **A split view inside the instrument page.** That page has one instrument in its address, title and
  side panel; two would make every part of it ask "which one?".
- **Both markets as lines on one chart.** Good for comparing percent moves, but entries, stops and the
  AI's plan are prices and need their own scale.
- **Lining the charts up by clock time.** When one market's new candle arrives a second before the
  other's, that leaves one chart shifted by a candle.
- **Moving the instrument page to the new `useChartOverlays` hook now.** Right in the end, but another
  change to that page is under way, so it waits.

## Consequences
- The rules for what is drawn exist in two places (the hook and the instrument page) until the
  instrument page uses the hook too.
- If the exchange has a gap in one market's candles, older parts of the charts can be off by that gap;
  the crosshair still points at the same time.
- "Analyse now", drawing your own levels, EMAs and the side panel stay on the full chart.
- No trading rule, order or AI call changes.
