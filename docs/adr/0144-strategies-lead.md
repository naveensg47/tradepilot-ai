# ADR-0144: Where a strategy is in use, the AI looks for its own trades less often

**Status:** Accepted (2026-12-26; builds on ADR-0128, ADR-0136 and ADR-0143)

## Context
Naveen's goal is good trades, as many as possible. The past tests of 2026-12-26 (ADR-0137, ADR-0141)
compared the AI's own trades with random entries of the same size:

| The AI saw | Up or down right | Average trade after costs |
| --- | --- | --- |
| The charts | 50% | -0.18R |
| The charts, funding, the dollar, yields and crude | 51% | -0.22R |

Its real testnet trades up to that day agree: 52 scalps came to -$35.18, 11 intraday trades to +$8.82.
The strategies in use made money after costs on months their search had not seen. Both share one place
per market (ADR-0136), so each trade of the AI can keep a strategy from trading.

## Decision
On the testnet, on every market where at least one adopted strategy is in use:

- **The gaps between the AI's own reads are four times longer.** Gold: every hour, every 40 minutes in
  the market opens. Bitcoin: every four hours. A full day needs about 30 scheduled reads instead of 133.
- **A tall candle alone no longer starts a read.** The opening bell and big news still do.
- A market without a strategy keeps the usual pace, and so does the real account, where a strategy
  still needs the AI's yes.

`StrategiesLead` answers which markets those are, freshly before each read, so adopting or stopping a
strategy counts at once. If the lookup fails, the usual pace is kept.
Switch: `TRADEPILOT_STRATEGIES_LEAD=false`.

## What stays the same
Risk limits, position sizes, the $10 daily AI limit and every safety check. The AI still judges code
setups, and its waiting trades still fire.

## Limits of the evidence
- The past tests had no news and no order book, which the AI does see live.
- 11 intraday trades are too few to say that the AI is good at them.
- The strategies' own samples are small (12 to 32 trades each).

## Alternatives considered
- **Switch the AI's own trades off.** Then nothing is learned about its reads with news and order book,
  and quiet strategies leave long gaps without any trade.
- **Close an AI trade when a strategy signals.** Pays costs twice (ADR-0136).
- **Only fewer scalps.** Points the right way, but the past tests did not separate the trade types well
  enough to choose.
- **Lower the AI limit.** Slows reads on markets without a strategy too.

## Consequences
- Fewer of the AI's own trades, and lower AI cost on normal days.
- The total number of trades can fall until more strategies are in use.
