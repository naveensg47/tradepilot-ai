# ADR-0149: A small loss of the AI no longer shrinks the next trend trade

**Status:** Accepted when merged (2026-12-27; changes the "no size increase after a loss" rule of ADR-0023
for fixed rules only)

## Context
The multi-day trend rule (ADR-0145) has the best evidence so far. Two questions were studied on
2026-12-27: what holds it back, and whether it can earn more. 1R is the amount a trade risks.

**1. What holds it back**

| What | How often | Cost |
| --- | --- | --- |
| Another trade holds the market | Bitcoin 3 to 11 times a year, gold 2 to 15, of about 70 breakouts | About nothing: the price usually still breaks out in a later hour and the trade starts then |
| The size is cut after a loss of any other trade | The last closed trade was a loss at half size or less 26 of 57 times (14 to 24 December) | About a quarter of the rule's profit |

The size rule says that after a loss the next trade risks no more than the losing one did. The AI's trades
usually risk half (ADR-0064), so one small AI loss also halved the next trend trade. The two have
nothing to do with each other: how a short AI trade ended does not tell how a five-day breakout will go.

**2. Whether it can earn more:** about 140 versions were tried on Bitcoin from 2017 and gold from 2020
(a gold token until August 2024, then futures and Delta), with July 2021 to December 2023 (Bitcoin) and
July 2022 to August 2024 (gold) kept shut until the end, and 15 other coins as a cross-check.

| Tried | Result |
| --- | --- |
| Breakouts of half a day to 20 days, other trend lengths | 5 to 20 days about equal, shorter ones worse |
| Entering on pullbacks, or waiting for a better price after the break | Worse. It first looked much better because of a mistake in the test, which knew in advance which orders would fill |
| Adding to winners | More profit only by risking more; lost on gold in the shut years |
| Trailing stop, or letting half run | Fewer trades; the gain came from a handful of trades in 2017 to 2020 |

The rule itself held up on years it had never seen, but more weakly: +0.24R over 194 trades (Bitcoin 2017 to
2021, gold 2020 to 2022) and +0.08R over 150 trades in the shut years (90% range -0.11 to +0.26). Over all
542 trades it made +0.20R (90% range +0.08 to +0.31) with 43% winners.

## Decision
1. **A fixed rule's trade is held to the last closed trend trade**, not to the AI's or a strategy's last
   trade (`TradeLedger.lastTrendTrade`). After a losing trend trade the next one still risks no more than
   that one did.
2. **Everything else stays:** the risk per trade setting, the shared Bitcoin and gold cap, half size in the
   safety modes, the daily loss limit, the break after a losing streak and the kill switch.
3. **The rule's numbers stay as they are.** None of the versions was clearly better.
4. **No first place for the trend rule.** Closing or holding back other trades for it did not gain enough
   to touch the order path.

## Alternatives
- **Leave it:** the trend rule then trades at half size about half the time, by chance.
- **Drop the after-loss rule for trend trades:** simpler, but the rule is there to stop sizing up after a
  loss, and nothing here argues against it within one strategy.
- **The same for adopted strategies:** not studied, so not changed.

## Consequences
- Trend trades are up to twice as large as before after a small AI loss. That also makes their losses
  larger. The rule does not get better, it only gets the size it was meant to have.
- A sideways trial trade is also held to the last trend trade. It is one contract either way.
- On past prices the rule lost up to 18R in a row of trades from its best point. At 3% risk a trade that is
  close to half the account; at 5% about three quarters.
