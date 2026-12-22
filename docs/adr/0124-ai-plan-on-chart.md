# ADR-0124: The AI's plan drawn on the chart

**Status:** Accepted (2026-12-22; Naveen said yes to "the AI's plan drawn on the chart: you see the
price it's waiting for and where it expects the market to go")

## Context
The AI already says what it expects at the next support and resistance (ADR-0122) and keeps trades
waiting for a price (ADR-0061). On the chart only the trigger lines of those trades were visible
(ADR-0040). What it expects at a level, and where price should go next, was text in a card below, so
the trader had to match prices to the chart in their head.

## Decision
Frontend only, from the two endpoints that exist (`level-calls`, `ready-trades`).

1. **Paths.** For the newest open call on each side, a line from the price now to the level, then to
   the target. The first part is grey because it is only an "if"; the expected move is green or red
   with an arrow. A fake breakout is drawn poking past the level first. Once price is at the level the
   line goes straight to the target, and it disappears when price is already past the target.
2. **The next trade.** The waiting trade nearest to the price gets a small box, green to its first
   target and red to its stop. The others keep only their trigger lines. No box while an open trade or
   an "Analyse now" plan already shades the chart.
3. **In words.** The same plan as short sentences under the chart, with how often such calls were
   right. On a phone the chart has no room for names, and a screen reader cannot read a canvas.
4. **Never old.** Calls that could not be refreshed for a minute are hidden, with a note, like
   waiting trades.
5. **One switch**, "AI plan", next to the other chart layers. On by default.

## Alternatives considered
- **A forecast line with times.** The AI gives prices, not times. The path is an order of events; the
  text says so.
- **A box for every waiting trade.** Up to four overlap in the same space and none can be read.
- **A new endpoint that joins both.** Nothing new is computed, so it would only be more code.
- **Lightweight Charts line series for the paths.** They need a time for each point, stretch the time
  scale and cannot carry arrows. A chart plug-in, as for the shaded plan (ADR-0029), avoids that.

## Consequences
- A drawn path looks more certain than it is. That is why the record stands under it; ADR-0122 found
  that levels hold or break about half the time.
- The size of the poke in a fake breakout is a shape, not a forecast: the AI does not give one.
- The chart opens on 90 candles instead of 120 while a plan is drawn, to make room for it.
- No trading rule, order or AI call changes.
