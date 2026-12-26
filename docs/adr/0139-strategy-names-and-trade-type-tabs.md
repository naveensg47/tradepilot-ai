# ADR-0139: Every strategy has its own name; one tab per trade type

**Status:** Accepted (2026-12-26; builds on ADR-0030, ADR-0129 and ADR-0136)

## Context
A search finds several strategies of the same kind. All of them were called "Breakout" or "Trend
turn", so a trade, an alert or a conversation could not say *which* breakout. The Strategies page
also mixed all three trade types on one board and hid the found strategies behind a button.

## Decision

### 1. A name from the fingerprint
Every strategy already has a fingerprint of its rules (ADR-0030). `StrategyNickname` turns it into
two words, for example "Canyon Bison". So:

- The same rules get the same name in every search, and strategies found long ago have one too.
- Nothing is stored and there is no migration.
- The animal shows the trade type: small and quick for scalps, medium for intraday, large for swings.
- The parts of a playbook share the playbook's name, because that is what the trader picked.

The name stands next to the kind, "Canyon Bison · Breakout", on trades, in AI Insights, in Telegram
and in the daily test's messages.

There are 7,680 names per trade type. With 100 strategies of one type, the chance that some two share
a name is just under one half; each particular strategy's chance of a namesake is about 1 in 78. The
market and kind beside the name tell most of those apart.

The word lists must never change, because that would rename every strategy. A test pins three names.

### 2. One tab per trade type
Scalp, Intraday and Swing each show only their own strategies, and searching there looks only for
that type. Each market shows the strategy in use first, then the ones that passed every check.
"Promising" and "lost money on new data" are separate groups, folded unless promising is all there
is. A strategy is one line until opened. The research tools stand apart on the right.

Inside a group the order is still by the older months only, never by the months the search had not
seen (R18, U07).

## Alternatives considered
- **A table with a unique name per strategy.** No shared names, and renaming becomes possible. It
  needs a migration while two others are waiting in open pull requests. Worth it if the trader wants
  to choose names.
- **Names from the rules**, such as "1h breakout 55, stop 35". Exact, but nobody remembers them.
- **Names written by the AI.** Costs money and gives another name each time.
- **A number at the end** ("Canyon Bison 42"). Fewer shared names, harder to remember.

## Consequences
- Alerts and stored notes from before keep their old words; trades get names at once, because their
  label is worked out when read (ADR-0129).
- The tab is in the address (`/strategies?tab=swing`), so a reload stays there.
