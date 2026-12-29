# ADR-0146: A sideways strategy on trial, with the smallest order and its own brake

**Status:** Accepted (2026-12-26). Since ADR-0173 the trial's trade closes itself when another trade is
ready on its market.

## Context
Naveen often sees Bitcoin and gold move sideways and wants a strategy for it. On 2026-12-26 about
50,000 combinations were tested on past prices (Bitcoin 3 years, gold 2 years): 13 ways to recognise a
sideways market, 9 ways to enter, limit orders at the edges, and 12 ways to exit, with fees, slippage and
the losses when a range breaks. **None made reliable money.** The 10 best on the older months all failed
on the later ones, and on 10 other coins.

Naveen saw that result and still wants to try one on the Delta testnet, and park it after some days if it
does not work. So this is a trial of the least bad rule that trades often enough to be judged, not a
strategy with proven profit. The rule on past prices, after costs, in R (what one trade risks):

| Market | Trades | Won | Average | 90% range |
| --- | --- | --- | --- | --- |
| Bitcoin, 3 years | 270 | 52% | +0.03R | -0.05 to +0.10R |
| Gold on Delta, 8 months | 75 | 53% | +0.08R | -0.06 to +0.18R |
| Both, one trade at a time, 8 months | 103 | 53% | -0.02R | |

It was picked from many versions on these same prices, which flatters it. Expect about break-even.

## Decision
1. **The rule** (`RangeTrialRule`), on 15 minute candles: the range is the high and low of the last 4
   days. The market is sideways when the ADX is below 15. Buy when a candle closes below the lower
   Bollinger band in the lower half of the range, sell when it closes above the upper band in the upper
   half. Stop a quarter of the range beyond its edge, target 80% of the way across.
2. **Closed after 24 hours** at the latest (exit plan `RANGE_TRIAL`), as tested. Time stops stay off for
   every other trade (ADR-0116).
3. **Always one contract**, the smallest order Delta takes, and only when the risk limits allow even that.
   Testnet only, and no paper trades.
4. **Through the same door as every trade**, like the multi-day rule (ADR-0130): discipline gate, kill
   switch, weekend and holiday pauses, exchange backstops, Telegram.
5. **One trial trade at a time**, so one market always stays free.
6. **It must not hold the other strategies back.** Its trades are left out of the losing streak that starts
   a break, of the size after a loss and of sizing by recent results, and the shared risk cap counts the
   little it really risks. Its profit and loss still count toward the daily loss limit and the drawdown
   brake, and its trades toward the trades per day.
7. **What parks it, fixed before it starts:** it switches itself off after losing 3R in total since it was
   last switched on. After 10 closed trades the card asks the trader to decide: keep it only if it made
   money after fees. The switch on the Trades page parks it at any time.

## Alternatives
- **Not building it:** the advice from the study. Naveen chose the trial, and at this size it is cheap.
- **A rule with better past numbers** (a fake breakout that comes back in: 73% won at first, 41% later):
  less than one trade a week, so some days would show nothing.
- **Usual trade size:** a losing trial would then cost real testnet balance and trigger the safety modes.
- **Closing a trial trade when another strategy wants its market:** the cleanest way to share a market, but
  it adds a close-then-open step to the order path. Not worth it for a trial.

## Consequences
- **It can block a market for up to 24 hours.** An adopted strategy, a multi-day breakout or the AI cannot
  start there meanwhile, because an exchange account holds one position per market.
- **A few days prove nothing.** About 3 trades a week are expected. By luck alone, the 3R brake would stop
  such a rule within 10 trades about 1 time in 4, and a good start is just as likely to be luck.
- The money is tiny (a few cents per gold trade), so results are shown as a multiple of the risk.
- One of the trades per day can go to the trial.
- The Java rule gives exactly the study's signals: 301 of 301 on the latest 12,000 candles of each market.
