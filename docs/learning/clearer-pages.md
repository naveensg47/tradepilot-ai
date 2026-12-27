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

## 2. The standard next to each limit ([ADR-0163](../adr/0163-standard-next-to-each-limit.md))

| Step | Where | What to look at |
|---|---|---|
| 1 | `DisciplineSettingsView.java` | One more field on a record; older screens simply ignore it |
| 2 | `frontend/src/lib/discipline.ts` | `looseness`: one rule for limits that point in opposite directions |
| 3 | `frontend/src/pages/DisciplineSettingsPage.tsx` | The mark follows what is typed, before saving |

**One source of truth.** The default lives in the enum that enforces the limit. Sending it along
costs one field; copying it into the screens would cost a bug on the day it changes.

**Adding a field is safe, removing one is not.** The screen treats `standard` as optional, so a new
screen with an old server still works, and the other way round.

**Try it:** what should `looseness` say for a limit whose standard is 0? Read the test, then the
code, and decide whether you agree.
