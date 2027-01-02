# ADR-0207: Multi-day Bitcoin trades may start at weekends and on holidays

**Status:** Accepted (2027-01-02; chosen by Naveen on a card). Changes ADR-0145; a narrow exception to ADR-0048 and ADR-0119.

## Context
On the evening of 1 January 2027 Bitcoin fell from about 49,000 to 46,378 on news of strikes on Iran. No new trade could
start: the New Year's Day guard ran straight into the weekend pause. Naveen asked whether the autopilot would have caught it.

It would not have, pause or no pause: the multi-day rule gave its sell 35 minutes after the low. But the check showed that
**the rule was tested with trades starting at any hour, while the app pauses it at weekends and on holidays.** The app was
not running the rule that was chosen. The same rule on Bitcoin, hourly Binance prices from 2020 to 2026, after costs
(1R is the amount risked):

| | Trades | Average | Total |
| --- | --- | --- | --- |
| Paused at weekends and on holidays | 273 | +0.18R | +49R |
| **Any hour, as tested** | **290** | **+0.23R** | **+67R** |
| Only the trades that started in a pause | 43 | +0.36R (give or take 0.23) | |

2020 to 2023 came out even; all of the gain is from 2024 on.

## Decision
1. `tradepilot.multi-day.starts-in-pauses` lists the markets whose multi-day trades may start during the weekend pause and
   the holiday guard. Default: Bitcoin.
2. Only this rule reads the list. The AI, adopted strategies, ready trades, the sideways trial and news trades stay paused.
3. Every other check stays: testnet only, one trade per market, daily loss, breaks, kill switch, order checks. On thin
   holidays and in sleep mode the size is still halved.
4. Gold is not on the list: its real market is shut then, and Delta's price drifts.
5. The Trades page and Settings > Quiet markets say so. "Trade a past day" follows the same list.

## Alternatives considered
- **Lift the pause for everything.** Nothing supports it. In the fall itself the three gold intraday strategies would have
  bought and lost.
- **A rule for sudden news moves.** 36 versions tested on Bitcoin, 2020 to 2026: following the move lost in nearly all of
  them, and luck alone explains the best one 28% of the time.
- **Keep the pause.** Safe, but then the live results cannot be compared with the test.

## Consequences
- About six starts a year fall in a pause, so it takes long to judge. The gain is likely, not proven.
- Weekend books are thinner. The test charged normal costs; with costs about 70% higher the order stayed the same
  (+59R against +41R).
- These trades are kept apart from the sizing test (ADR-0189). The exit test (ADR-0182) counts them, so this is merged before
  it starts on 4 January.
- An empty `TRADEPILOT_MULTI_DAY_IN_PAUSES` brings the pause back.
