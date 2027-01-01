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

## 3. One win rate ([ADR-0164](../adr/0164-one-win-rate.md))

| Step | Where | What to look at |
|---|---|---|
| 1 | `frontend/src/lib/money.ts` | `wonShare`, `wonCount`: small, but the only place that divides |
| 2 | `frontend/src/pages/HomePage.tsx` | The week query: same range and account as Trades |
| 3 | `PerformanceService.Period` (+ `PerformancePeriodTest`) | Whole days in India instead of hours |

**A number needs its question.** 31% and 50% were both correct. A percentage without "of what, and
since when" invites a wrong comparison, so the count and the period travel with it.

**Hours or days?** "7 days" as 168 hours moves its start every second; as calendar days it moves at
midnight. Both are fine, mixing them is not. The test checks the minute where India and UTC are on
different dates, because that is where such code breaks.

**Try it:** in `PerformancePeriodTest`, change `INDIA` to UTC in the code and see which lines fail.

## 4. The Autopilot page in three parts ([ADR-0165](../adr/0165-autopilot-in-three-parts.md))

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `App.tsx` | `autopilot/:part?`: one route with an optional part |
| 2 | `components/PageTabs.tsx` | Tabs that are links; `end` on the first one |
| 3 | `pages/AutopilotPage.tsx` | Only the open part is rendered, so only its data is asked for |

**State in the address.** What a page shows is state. Kept in the address it survives a reload and
can be shared; kept in `useState` it is gone. Filters and tabs usually belong in the address,
half-typed text does not.

**`role="tab"` or a link?** Tabs that swap content in place are buttons with `role="tab"`. If each
one has an address it is navigation: links, with `aria-current="page"` on the open one.

**Try it:** remove `end` from `PageTabs` and open Ideas. Why are two tabs lit?

## 5. A shorter menu ([ADR-0166](../adr/0166-shorter-menu-and-bottom-bar.md))

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `lib/areas.ts` | The areas, their tabs, and `areaOf`: which entry is lit for an address |
| 2 | `lib/areas.test.ts` | "lists every page once": the rule that keeps one entry lit |
| 3 | `components/AppShell.tsx` | The same list drawn twice: sidebar and bottom bar |
| 4 | `pages/ReviewPage.tsx` | A table of views instead of a chain of names; redirects for old addresses |

**One source of truth.** The menu, the bottom bar and the tabs show the same pages. With three lists
one of them is soon wrong. With one list, a new page is one line.

**Why not `NavLink` here?** It lights up when the address starts with its own link. The journal is
at `/review/journal` but belongs to Trades, so the area has to be looked up.

**Moving a page without breaking a link.** An address is a promise: it sits in bookmarks and old
messages. Change where a page is shown, keep where it lives, and redirect what is gone.

**Try it:** add a tab to two areas at once and run the tests. Which one fails, and why is that good?

## 6. Open a trade by clicking it ([ADR-0171](../adr/0171-a-page-for-every-trade.md))

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `App.tsx` | `positions/:tradeId`: the part after the colon becomes a parameter |
| 2 | `pages/TradePage.tsx` | One request by number; polling only while the trade runs |
| 3 | `hooks/useOpenOnClick.ts` | One rule for every clickable row |
| 4 | `components/RunningTradeCard.tsx` | The same card in the list and alone on the page |

**Event bubbling.** A click on a button inside a row also reaches the row. The hook asks where the
click started (`closest('a, button, …')`) and leaves those alone, so "Close trade" never opens a page.

**Why also a real link?** A row with only `onClick` cannot be reached with the Tab key and is not
announced as something to open.

**Try it:** remove `button` from `OWN_CLICK` and run `useOpenOnClick.test.tsx`.

## 7. India time on the charts ([ADR-0172](../adr/0172-india-time-on-the-charts.md))

`lib/chartTime.ts` holds the whole idea: the chart library writes every time as UTC, so it is given
times moved ahead by 5 hours 30 minutes, and times it reports are moved back.

**Convert at the edge.** The rest of the app keeps real times. Only the line that hands a time to the
library, or takes one from it, converts. A shifted time that leaks further is a bug that looks right.

**Try it:** drop `fromChartTime` from `onMove` in `CandleChart.tsx`. Which hover text disappears?

## 8. Which tests are running ([ADR-0194](../adr/0194-running-tests-on-home.md))

| Step | Where (under `frontend/src/`) | What to look at |
|---|---|---|
| 1 | `lib/runningTests.ts` | `datedLine`: four states worked out from three dates and the clock |
| 2 | `lib/runningTests.test.ts` | The tools' own files are read as text to check the dates |
| 3 | `components/RunningTestsCard.tsx` | One part fails to load, the rest still shows |

**Why no results so far?** If you look at a running test every day, you will one day see a good number
by luck and stop there. Fixing the rules and the date first, then looking once, prevents that.

**A copy needs a guard.** The dates exist twice, in the tools and here. The test fails as soon as the
two differ, so the copy cannot quietly become wrong.

**Try it:** change one day in `DATED_TESTS` and run `runningTests.test.ts`. Which test notices?
