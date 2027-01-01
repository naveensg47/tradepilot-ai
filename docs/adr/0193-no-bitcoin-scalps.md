# 0193 — Bitcoin takes no scalps

Proposed. No migration. Asked for by Naveen on 31 December 2026.

## Context

Fees and slippage on Bitcoin are about the same number of points for every trade, so they weigh most on the trades with the nearest stop. The question was whether Bitcoin scalps still make money after them.

Tested on Delta's 1 minute Bitcoin prices from the end of 2023 to the end of 2026, with real fees, tax, spread, stop slippage and funding: 182,609 entries (breakouts, fake breaks, dips, big candles, price triggers and random ones, on 5 and 15 minute candles). Each entry was traded as a scalp, as an intraday trade and as a swing, with the app's own stop limits. The rules for the decision were written down first. No AI was asked and no testnet trade was used.

Average result per $100 risked, half closed at the first target:

| Trade | Cost | To end 2025 | 2026 | Side must be right to break even |
|---|---|---|---|---|
| Scalp, nearest stop | $28 | -$28 | -$26 | 67 to 68% |
| Intraday, nearest stop | $28 | -$28 | -$26 | 64% |
| Intraday, middle of its stop range | $21 | -$21 | -$17 | 61% |
| Swing, nearest stop | $20 | -$21 | -$16 | 60% |
| Swing, middle of its stop range | $10 | -$11 | -$4 | 54 to 55% |

Scalps with the search's fixed stops of 150 to 300 points lost $28 to $73 per $100 risked.

- Scalps clearly lost in both periods, with both stop sizes and both ways of closing.
- The same entries did clearly better as swings, and as intraday trades with a normal stop.
- An intraday trade with the nearest stop is the same trade as a scalp and lost as much. Since ADR-0118 the closest stop is set by costs and the 15 minute chart for both.

So the written rule was met for scalps losing. It was met only in part for switching: better with a normal stop, equal with the nearest one. No trade type made money from these simple entries.

This does not measure the AI's own choice of scalps. It shows how good that choice must be: the right side about two times in three.

## Decision

1. `tradepilot.signal.trade-types.allowed-by-symbol` gives a market its own list of trade types. Bitcoin: INTRADAY, SWING. Gold is unchanged.
2. The AI is not offered scalps on Bitcoin, and its brief says not to plan the same tight trade under another name. A scalp it plans anyway is checked with the intraday limits.
3. A code setup the AI agrees with, but gives no plan of its own for, is not traded on Bitcoin: its stop and targets are a scalp's.
4. A Bitcoin scalp strategy cannot be adopted, and one adopted earlier no longer signals.
5. "Analyse now" plans Bitcoin as intraday. Settings > Signals says that scalps are off.
6. Bitcoin is still read at the same times, so AI costs do not change. Trades already open are managed as before.

Back on: `TRADEPILOT_BTC_TRADE_TYPES=SCALP,INTRADAY,SWING`.

## Alternatives considered

- **Change Bitcoin's trading style to Intraday.** Then the 15 minute read and the 5 minute read would both ask the AI on the hour, which costs more.
- **Only widen the closest Bitcoin stop.** It attacks the cause and would also stop tight intraday trades, but it changes the sizes of all Bitcoin trades. Left for later, once trades show whether the AI plans tight intraday stops.
- **Wait for January's testnet trades.** Costs are known already, and the wait would cost the same losses.

## Consequences

- Fewer Bitcoin trades, and longer ones. "Scalp to swing" (ADR-0121) no longer applies to Bitcoin.
- The forward tests compare trades inside the same period, so none needs a new rule. With fewer Bitcoin trades, the sizing test (ADR-0189, from 1 January, 150 trades per market needed) and the exit test (ADR-0182, from 4 January) may have too few for a Bitcoin answer. The entry test (ADR-0176) began on 31 December, so it spans the change. The price-only tests (ADR-0177, ADR-0178) are not affected.
- Merged on 1 January 2027, after the sizing test's period began at 00:00 UTC. Bitcoin scalps opened between then and the app's next restart still count in that test. The exit test starts on 4 January, after the merge; it stays clear of the change if the app is restarted before then.
