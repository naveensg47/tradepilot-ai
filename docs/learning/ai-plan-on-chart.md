# Learning guide: drawing on a chart library

Decisions and alternatives: [ADR-0124](../adr/0124-ai-plan-on-chart.md).

## 1. What to read, in order

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `lib/aiPlan.ts` (+ test) | Turning a level call into corners of a path, without any drawing |
| 2 | `components/planPaths.ts` | The plug-in: prices to pixels, then lines, arrow and label |
| 3 | `components/CandleChart.tsx` | `rightGap` and `rangeWithTrade`: making room for the plan |
| 4 | `hooks/useLevelCalls.ts` | One query shared by the chart and the card |
| 5 | `components/AiPlanLegend.tsx` | The same plan in words |

## 2. Concepts

**Split the maths from the drawing.** Tests cannot see a canvas. `aiPlan.ts` decides which corners a
path has and is fully tested; `planPaths.ts` only paints them and is checked with screenshots.

**Data space and pixel space.** A corner is stored as a price and a share of the plan's width. It
becomes pixels at every redraw, so zooming and scrolling need no extra code.

**Check what a library does at the edges.** `logicalToCoordinate` answers 0 for a place between two
candles instead of failing, so the first version drew paths to the left edge. Only a screenshot
showed it. The plug-in now asks for a whole candle and adds the spacing itself.

**Shared query keys.** TanStack Query makes one request per key. Two components that use the same key
always show the same answer.

## 3. Try it

1. Change `LEVEL_AT` to 0.2 and see how the paths change shape.
2. In `aiPlan.test.ts`, add a support that breaks while price is already below it.
3. Set `PLAN_BARS` to 12. What happens to the labels?
