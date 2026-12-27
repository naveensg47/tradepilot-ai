# ADR-0168: Trade gold's first move after big news, 5 seconds after it

**Status:** Accepted (2026-12-28; Naveen chose the gold rule over entering a minute before, so it starts switched on)

## Context
Naveen wants to trade during big news too, with careful risk, entering one minute before the release. Naveen
has often seen the price go the wrong way for about 20 seconds and then come back hard.

That was tested on every Fed decision, CPI and jobs report from 2022 to 2026 (158 releases), second by second,
on Binance prices: bitcoin, and for gold the PAXG token and, in 2026, gold futures. Every entry and stop got the
worst price within its second, plus spread and Delta's fees. Delta's own gold candles match those prices around
the 22 releases since April 2026 (correlation 0.999).

**The fake first move is real, but the smaller part.** The first 20 seconds pointed away from the direction 15
minutes later about 3 times in 10 on bitcoin (4 in 10 on jobs reports) and 2 in 10 on gold.

| Way to trade, net of costs | Bitcoin | Gold |
| --- | --- | --- |
| 1 minute before, guessing the direction | about -0.15% a trade | about -0.05% |
| 1 minute before, an order on each side | -0.05 to -0.12% | about zero |
| After the fake move, when price crosses back | -0.12 to -0.24% | -0.04 to -0.13% |
| 5 seconds after, with a first move of 0.1% or more | -0.10% | **+0.22%**, 36 of 53 won |

Before the news, a near stop is hit by the first jump: with a 0.3% stop, 28% of the bitcoin trades that had the
right direction were stopped out within 20 seconds.

The gold rule was found on 2024 to 2026 and then checked on 2022 and 2023: +0.27% on 18 trades. With the
direction drawn at random, a result this good over all versions tried came up about 1 time in 100. Nearby
settings (3 to 8 seconds, other stops) also made money on the token; on the 2026 futures the gain was gone
after about 8 seconds.

## Decision
1. **The rule** (`NewsMoveRule`): 5 seconds after a Fed decision, CPI or jobs report, compare gold's last trade
   with the last one before the release. If it moved 0.1% or more, go with it. Stop and target 0.8% away, closed
   after 2 hours (exit plan `NEWS_FIRST_MOVE`). Gold only. The Fed's press conference is not traded.
2. **Prices are single trades of the real market with the exchange's time**, not the mark price, which is
   smoothed and follows a jump late. A price more than 3 seconds away from the planned moment is not traded.
3. **A timer thread of its own**, set from the calendar up to 90 seconds ahead. The AI is not asked: its answer
   takes longer than the chance lasts.
4. **Careful risk:** at most 1% of the balance, testnet only, no paper trades. The order may fill at most 0.05%
   beyond the price and is cancelled after a minute.
5. **Only the news pause is lifted, and only for this trade.** Every other check stays: kill switch, daily loss,
   breaks, sync with Delta, one trade per market, holidays. Everything else still waits out the news.
6. **It parks itself** after losing 3R since it was switched on, and asks for a decision after 10 closed trades.
   Each release is stored with what was seen and done, also when nothing was traded.

## Alternatives
- **Entering a minute before**, as asked: lost or broke even in every version. The direction is not known, and
  the first jump takes near stops.
- **Waiting for the fake move:** it cannot be told from a real one in time; when it does turn, most of the way
  back is already gone.
- **Bitcoin as well:** the same rule lost there; fees are five times higher than on gold.

## Consequences
- **53 trades is a small number**, about two a month. It takes months to know whether it holds.
- **It depends on speed.** In a test run the order was filled within a second of reading the price; Delta's real
  speed at a release is unknown, and the testnet cannot fully show it. The stored readings help to judge it.
- The computer must be awake and its clock right to within about 3 seconds.
- A running gold trade blocks the news trade, because Delta holds one position per market.
