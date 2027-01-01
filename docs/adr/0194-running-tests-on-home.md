# ADR-0194: Running tests on Home, dates and progress only

**Status:** Accepted (2027-01-01).

## Context
Five tests have fixed rules and dates (A6, B2, B5, F6 and K; ADR-0176, 0178, 0182, 0189). Their dates
were only in documents and offline tools. The app has trials of its own: new strategies practising
(ADR-0148), the sideways trial (ADR-0146) and the news trades (ADR-0168), each on another page. Nobody
could see in one place what is being tested and when the answer comes.

## Decision
1. **A card at the bottom of Home, one line per test**: its question, how far it is ("Day 3 of 119",
   "3 of 10 trades closed") and when the answer comes.
2. **Never a result.** The dated tests are read once, at their end; an early look could change what we
   do and spoil them. The app's own trials show only counts here and link to the page with their results.
3. **The dated tests are a small list in the frontend** (`lib/runningTests.ts`). The tools and their
   ADRs decide; a test fails when a date here differs from the tool.
4. **Nothing in a registered test changes**: no rule, date, query or trading setting.

The answer of B2 and B5 is shown from 4 May 2027: ADR-0178 says "after 3 May", their tool opens on 3 May.

## Alternatives considered
- **A table and endpoint in the backend.** Five fixed rows that change a few times a year do not need
  a migration.
- **Showing how many trades each dated test has so far.** That needs a query on the test's own data,
  which is a step towards looking early.
- **A page of its own.** One more page to remember for a few lines.

## Consequences
- A new dated test needs one entry in the list; after its answer is read, the entry is removed.
- The day count follows the calendar. It does not show whether the app was running or whether enough
  trades came in; the tools check that at the end.
