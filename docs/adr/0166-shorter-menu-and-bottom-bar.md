# ADR-0166: Seven menu entries and a bottom bar on the phone

**Status:** Accepted (2026-12-27; last of the five screen changes Naveen picked). Replaces the menu
of ADR-0042.

## Context
Every new page added a menu entry, and there were twelve. Several answered the same question from
two places: the risk center repeated Autopilot, Trades and Settings, and the Review desk held four
pages about four different things. On a phone every change of page took two taps, with the menu
button in the corner that is hardest to reach.

## Decision
1. **Seven areas:** Home, Trades, Charts, Autopilot, Strategies, Results, Settings.
2. **The other pages become tabs of the area they are about:** the trade journal under Trades,
   Replay a day under Charts, AI Insights and missed opportunities under Autopilot, the practice
   record and the strategy lab under Strategies, My own trades under Results.
3. **The risk center is removed.** Its limits are on Autopilot, its open positions and stops on
   Trades, its settings in Settings and its refused ideas on Autopilot, Ideas.
4. **The panic page leaves the menu.** "Stop everything" is on every page and does the same. The
   page keeps its address and its phone icon (ADR-0051), and Settings, Alerts links to it.
5. **A bar at the bottom of a small screen** with Home, Trades, Charts, Autopilot and More. More
   opens the rest and signing out.
6. **Old addresses keep working.** Pages kept theirs; `/review` opens the practice record and
   `/review/risk` opens Autopilot.
7. **One list, `lib/areas.ts`,** feeds the menu, the bottom bar and the tabs.

## Alternatives considered
- **Twelve entries in folding groups.** Nothing moves, but the reader still has to know which of two
  similar pages holds the answer.
- **New addresses that match the areas** (`/trades/journal`). Tidier, but it breaks bookmarks or
  needs a redirect for each page, and gains the trader nothing.
- **All seven in the bottom bar.** The words no longer fit on a phone.

## Consequences
- A new page belongs to an area as a tab; an eighth menu entry needs a good reason.
- Pages now under More, such as Strategies, take two taps on a phone, as before.
