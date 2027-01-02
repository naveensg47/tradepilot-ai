# ADR-0208: The trend rule joins moves it missed, and Home shows what earns first

**Status:** Accepted (2027-01-02). Adds to ADR-0145 and ADR-0207.

## Context
Naveen asked to put the effort into what works in the market. Two rules made money in long tests: the
multi-day trend rule (ADR-0145) and gold right after big news (ADR-0168). What could the trend rule still be
losing? Hourly prices, Bitcoin from August 2017 and gold (a gold token) from August 2020 to November 2026,
after costs; 1R is the amount risked. The tests and their pass marks were written down before the first run.

**1. The app being off.** It is the largest loss. A breakout is only noticed while the app runs.

| App is on | Total, never joined late | Total, joined up to 24 hours late |
| --- | --- | --- |
| Always | +147R | |
| All day except 1 to 8 AM IST | +117R | +118R |
| 7 days in 10 | +107R | +117R |
| 8 hours a day, at changing times | +74R | +86R |

The late trades themselves made +0.12R to +0.28R each, a little less than those in time. With only the nights off,
Bitcoin alone did slightly worse with late joins (+66R against +71R) and gold better (+53R against +46R). A window
of 72 hours gave about the same.

**2. The entry order not being filled.** The app waits an hour with a limit at the breakout price. On Bitcoin
1-minute prices since 2020, 23 of 313 starts were never filled. Those would have done well, but buying at the
market instead made less in 2020 to 2023 (+30R against +35R) and more since (+31R against +20R). It had to gain in
both, so the order stays.

## Decision
1. When an hour closes without a new breakout, the rule looks back 24 hours (`join-hours`) for the newest
   breakout that started no trade. It joins when that trade's stop and target were not touched since and the
   price is at most half a stop from the breakout price. Stop and target are measured from the new entry.
2. A breakout that was sent to the safety checks, or that came before the last trend trade ended, is never
   joined. So a refused or closed trade is not tried again.
3. Every check stays as it is: testnet only, one trade per market, pauses, limits, size.
4. **"What earns" on Home**, right under the numbers: the two rules with what they wait for now, what their own
   trades made, and their past test; then up to three other strategies that are up after fees.

## Alternatives considered
- **Larger size for the two rules.** Not while the exit test (from 4 January) and the size test (from 1 January) run.
- **Looser starts or nearer targets for more trades.** Tested before (about 140 versions), none was clearly better.
- **Only showing winners on Home.** The two rules keep their line when their own trades lose; hiding that would
  make the card useless.

## Consequences
- The gain is small when the app is rarely off. Leaving it running all day is worth far more than joining late.
- After a start of the app, a missed move is joined at the next full hour.
- A breakout that was held back by a pause or another trade can also be joined when that ends within a day.
- The exit test counts these trades, so this is merged before it starts on 4 January.
- `TRADEPILOT_MULTI_DAY_JOIN_HOURS=0` switches late joins off. No migration.
