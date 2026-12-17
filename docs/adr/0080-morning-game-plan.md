# ADR-0080: Morning game plan (the AI's plan for the day, on Home and Telegram)

**Status:** Accepted (2026-12-17; daily idea approved by Naveen)

## Context
The morning report (ADR-0043) looks back at yesterday. Nothing tells the trader, before trading
starts, how the autopilot sees today: which way it leans, the prices that matter, when big news
lands and which open to watch. Pros write that plan every morning; it also makes the AI's later
trades easier to follow.

## Decision
1. **When.** Daily at **07:00 Europe/London** (one hour before the London open, where the day's
   trading starts; 12:30 IST in winter). `GamePlanJob` checks every 5 minutes and at start-up,
   so the plan time lives in one setting (`tradepilot.signal.game-plan.at`) and a restart after
   it catches up.
2. **Facts code knows.** Today's high-impact news times (calendar) and the market opens still to
   come (the opening-bell sessions). Markets closed today (gold at the weekend, `MarketHours`)
   are left out and listed.
3. **One AI call** (`ClaudeGamePlanWriter`, prompt `game-plan-v1`, inside the daily budget). For
   each open market it gets the 4h/1h/15m reads with their levels (`MultiFrameView`), the latest
   real-market price, live market inputs, buyers vs sellers (ADR-0079) and fenced headlines. It
   writes, per market, a lean (UP / DOWN / WAIT), one plain sentence why, 2-5 key prices taken
   from the given levels, and what it will look for if price rises or falls; plus one or two
   sentences on what matters most today. Structured output, so the answer always parses.
4. **Storage.** In memory (`GamePlanService`): a plan only matters for its day, and V43 is still
   open in another PR (Flyway runs in order), so no migration now. A table can come later if
   plans are to be scored against the day.
5. **Ask again.** `POST /api/v1/game-plan/refresh` makes a new plan at most every **30 minutes**
   (each is one AI call). `GET /api/v1/game-plan` feeds the Home card.
6. **Telegram.** The morning plan goes out as the new alert type `gamePlan` ("Morning game
   plan", on by default), with times in the trader's zone. Plans asked for in the app are not
   sent. Sleep mode holds it for the wake-up summary like other non-urgent alerts.
7. **Information only.** The plan never places, blocks or changes a trade; the copy says "a
   plan, not a promise" (ADR-0014 copy rule).

## Alternatives considered
- **Feed the plan into every market read.** Could anchor the AI to a stale morning view; the
  reads already see fresher facts. Left for later, once plans are measured.
- **Code-only plan (levels and times, no AI).** Free, but no lean or scenarios, which are the
  point.
- **IST morning (08:00 IST).** Five and a half hours before the London open; levels change by
  then. The plan time is a setting if Naveen prefers it.
- **A database table now.** Needs V44 while V43 waits in another PR.

## Consequences
- About one AI call a day (more when asked), well inside the $5/day cap.
- A restart after 07:00 makes the plan again (one more call).
