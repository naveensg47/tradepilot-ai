# ADR-0159: Every running trade on every main chart

**Status:** Accepted (2026-12-27; Naveen: "the live trades are not visible on the main charts, add that")

## Context
The instrument page draws running trades since ADR-0033 and the side-by-side page since ADR-0126, but
a trader could still open a chart and not see a trade:

1. The chart on the **Markets** page, the first one the menu opens, never drew trades.
2. The other two asked for the **newest 20 trades of any status** and looked for running ones in it. A
   multi-day trade disappeared once 20 newer orders existed, cancelled and refused ones included.
3. The stop and targets of a multi-day trade are often **further away than the candles in view**, so
   its lines were off the chart with nothing to say so.
4. Profit or loss now was only on Home and Trades.

## Decision
Frontend only, from endpoints that exist.

1. **One hook, `useLiveTrades`,** for all three charts: the same trades, the same rule for "could not
   be refreshed, so hidden", the same result now.
2. **Ask only for running trades.** The list endpoint always adds running trades to a date range
   (ADR-0117), so a range that starts in 2100 returns just those, however old they are.
3. **At a glance on the candles:** side, type and result now at the top left; entry (with buy or
   sell), stop and targets as lines; lines out of view named at the bottom left with an arrow.
4. **In words beside the chart:** the same trades with size, prices, next step and links.
5. **The shaded boxes belong to the newest open trade,** before a newer one that still waits: that is
   where money is at risk. Several boxes on top of each other could not be told apart. For
   a trade that began before the candles in view they mark only the right side, not every candle.
6. **Never a made-up result.** Without a fresh price it says "No live price", not zero.

## Alternatives considered
- **A new endpoint for running trades.** Cleaner to read, but it would tie this to a backend release
  and other work is under way there. The date range gives the same rows.
- **Stretch the price scale until every target fits.** A swing target 2% away would flatten a day of
  5-minute candles into a line.
- **Profit or loss in the name of the entry line.** The library redraws all lines when one changes,
  and the price changes several times a second.

## Consequences
- Positions opened by hand on Delta are not drawn: the app has no trade record, stop or targets for them.
- The result is before fees, as on Home and Trades.
- No trading rule, order or AI call changes, and no migration.
