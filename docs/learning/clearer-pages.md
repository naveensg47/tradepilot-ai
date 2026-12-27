# Learning guide: pages that answer a question first

Five changes to how the app shows what it knows. Each has its own decision record.

## 1. One answer on Home ([ADR-0162](../adr/0162-one-answer-on-home.md))

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `lib/rightNow.ts` (+ test) | `headline`: the order of the checks is the decision |
| 2 | `hooks/useMarketHours.ts` | Two sources (closures, instruments) joined into one answer |
| 3 | `components/RightNow.tsx` | A component that gets facts and only draws them |
| 4 | `components/AutopilotStatusPill.tsx` | The same functions reused in the top bar |

**Two truths, one sentence.** "May it trade?" and "is the market open?" are answered by different
parts of the backend. Neither is wrong, but showing one alone misleads. The page joins them, in one
tested function, so Home and the top bar cannot disagree.

**Loading is a state of its own.** An empty list while loading looks the same as "nothing closed".
`useMarketHours` therefore also returns `loading`; without it the top bar flashes "Ready to trade"
on a Sunday.

**Try it:** in `rightNow.test.ts`, write the case "gold closed, one trade running" before looking at
what the code answers.
