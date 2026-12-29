# ADR-0136: Up to three adopted strategies per market, beside the AI

**Status:** Accepted (2026-12-25; the AI's yes is no longer needed on the testnet, see ADR-0143; changes how ADR-0031 and ADR-0032 run live, builds on ADR-0114 trade types)

## Context
The autopilot chooses the kind of trade (scalp, intraday, swing) for each trade (ADR-0114). The
Strategies page did not follow. It could store one adoption per market and style, but the live
pipeline used only the one for the market's **current** style. The others sat there unused.

The one that did run also **replaced** the AI: on its candle size, the AI no longer read the market
for its own ideas. Filling every place that way would turn the autopilot into a fixed-rule bot, the
opposite of the goal, which is an autopilot that reads the market like an analyst.

## Decision

### 1. Three places per market, all running
Gold and Bitcoin each have a place for one scalp, one intraday and one swing strategy (or playbook).
`AdoptedStrategyRunner` listens to closed candles and checks every filled place on that strategy's
own candle size. `DecisionPipeline` and `TradingStyleService` no longer know about adoption, so the
AI reads the market exactly as it does with nothing adopted.

### 2. One trade per market, first come
Delta nets all orders of a market into one position, so two trades there would share a stop and
could cancel each other. Therefore:

- A signal on a market that already has a trade is **not taken** (`MARKET_TAKEN`). It is checked
  before the AI is asked, which saves the call, and again after it, because the answer takes seconds.
- When strategies signal on the same candle, the longer trade goes first (swing, intraday, scalp),
  because costs weigh least on it.
- The account's own checks (`ALREADY_IN_TRADE`, the entry lock, one live trade per market in the
  database) stay as the last line.

The price of this rule: an open swing trade can hold its market for days, and the AI takes nothing
there meanwhile. The page says so.

### 3. What a strategy's trade looks like
It is traded as it was tested (ADR-0031): same entry rule, fixed stop and target, optional move of
the stop to the entry, time limit in its own candles. The AI must still agree with the direction; no
answer means no trade. The checklist, discipline gate, sizing and kill switch apply as always. The
trade carries its type, so it shows under Scalp, Intraday or Swing.

A candle without a signal stores nothing. A signal is always stored, taken or not, with the reason.
The stored decision's time is the candle's plus one to three milliseconds, one per style, so it never
collides with the AI's own decision for that candle and a repeated event changes nothing.

### 4. The AI is judged on its own calls
Signals of adopted strategies are left out of the AI's scorecard, which is fed back into its reads,
and out of the second try after a stop hunt, which was never part of their tests.

### 5. An empty place is a fine answer
Each empty place says what the newest search found for it, and says "Best left empty" when nothing
made money after costs on months the search had not seen. Strategies that failed those months still
cannot be adopted.

`GET /api/v1/adopted-strategies/live` gives each place's newest check and its real results after
fees. No migration: adoptions were already stored per market and style.

## Alternatives considered
- **Keep replacing the AI's reads.** Simple, but each strategy added would remove the AI's judgement.
- **Trade strategy signals without asking the AI.** Closest to the test. Rejected for now: the AI
  sees news and the order book, which the test did not have. The stored signals, taken and not, allow
  a comparison later.
- **Let a strategy close another's trade.** Pays costs twice and gives results nobody tested.
- **A second Delta sub-account for strategies.** Removes the one-trade limit, but needs its own key,
  balance and combined risk limits. Worth it if `MARKET_TAKEN` turns out to cost good trades.

## Consequences
- Everything adopted earlier runs from now on, not only the one for the current style.
- More AI calls, but only when a strategy signals on a free market.
- "Newest check" is kept in memory and is empty after a restart until the next candle closes.
