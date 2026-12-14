# ADR-0049: Modern Autopilot page and "how this call played out"

- Status: Accepted
- Date: 2026-12-14

## Context

Naveen's review of the screenshots (2026-12-13):

1. The AI Insights detail showed a chart for every read, including "No trade" reads. It always showed
   the newest 150 candles, so it said nothing about the decision itself and an older call's candle
   was often off-screen. "What's the point of showing this static chart here."
2. The Autopilot page "needs modernization": a status box with empty space under it, four plain
   bar meters, cards with mixed borders and header sizes.

## Decision

- **Call replay instead of a static chart.** Only buy/sell calls get a chart, titled "How this call
  played out". It is cut to the call's own story (`lib/callReplay.ts`): 30 candles before the
  decision candle, through the final tracker step (stop, last target, expiry, time limit) plus 8,
  or to the newest candle while the call runs. Entry, stop and targets are drawn; each tracker step
  is a small marker whose text shows in the legend on hover (new marker kind `step`). A "No trade"
  read gets no chart, the market chart is one link away. If the call is older than the 500 loaded
  candles, a line says so instead of a misleading chart.
- **One card look.** A Tailwind `surface` utility (rounded-2xl, faint gradient, shadow) and a shared
  `SectionHeader` (icon tile, title, one-line subtitle, right-side controls) on every Autopilot card.
- **Status hero.** Status, reasons, where orders go and price delay sit in one tinted panel beside
  today's four limits drawn as ring gauges (still `role="meter"`).
- **Morning report** shows yesterday as four number tiles with a won/lost bar, and the lessons in
  their own highlighted box with check marks.

## Alternatives

- Keep the chart but centre it on the decision time: still a chart for "No trade" reads, which add
  nothing over the market page.
- A component library (shadcn/ui, Tremor): new dependencies for what a utility class and one header
  component cover.

## Consequences

- Other pages can adopt `surface` and `SectionHeader` as they are touched.
