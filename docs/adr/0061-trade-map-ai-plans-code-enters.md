# ADR-0061: Trade map: the AI plans ahead, code enters at the level

**Status:** Accepted (2026-12-14, merged as PR 94; changes ADR-0039 ready trades, builds on ADR-0037, ADR-0053)

## Context
Naveen (14 Dec 2026) saw four problems: the AI overthinks and doesn't decide, it identifies trades
but misses the entry, it takes very few trades, and it sometimes enters late after the move.

How the AI was used:
- At each read (every 30 min, every 5 min in the London and New York opens, at once after a big
  candle) the AI answered "is there a trade to enter NOW?". It said no about three times in four.
- A "yes" entered at the close of the 5-minute candle, after the move inside that candle, and a
  big candle triggered a read only after the big move: entries chased.
- It could leave up to two ready trades (enter when price reaches a trigger), but every new read
  replaced them all, so an idea for the next hour lived about 5 minutes in the opens.

## Decision
The AI becomes the planner, code the trigger.
1. **Trade map.** Prompt `setup-judge-v9` asks for up to four ready trades at real levels for the
   next two hours, on both sides when the market could go either way. "Enter right now" stays
   possible but is no longer the main question, so the AI does not have to decide at this candle.
2. **Plans persist.** Earlier ready trades stay armed until they fire or expire. The AI sees its
   map with numbers in every brief and cancels one only when the market proves it wrong
   (`cancelReadyTrades`). A new idea on the same side within 0.3 average ranges of an old
   trigger replaces it; at most four wait per instrument (oldest gives way).
3. **No chasing.** A trigger reached with the price already more than a third of the way to TP1
   (a gap, a restart) is dropped (`ArmedTrade.chasedBy`), status EXPIRED with the reason.
4. **Cadence.** With plans persisting, the AI reads every 15 minutes and every 10 in the opens
   (was 30 and 5): about the same number of calls a day, spread more evenly.

Entries stay touch-triggered on live prices, so they happen at the level within about a second.

## Alternatives considered
- **Several AI agents voting** (trend, entry, risk): more calls per trade, slower entries (each
  call ~8 s), about three times the AI cost within the $5 cap. Rejected for now.
- **Fixed indicator rules for entries**: against Naveen's decision of no fixed strategy
  (2026-12-11); the code only triggers the AI's own levels.
- **Confirmation on a 1-minute close beyond the trigger**: fewer false breaks but later entries,
  which is the problem being fixed. Could be added per setup type later.

## Consequences
- More trades from the same AI cost; entries at levels instead of after candles.
- More waiting ideas means more fills on both sides of a range; the discipline layer (open trades,
  daily loss, cooldown) still limits exposure.
- Old stored decisions read fine: `cancelReadyTrades` defaults to empty.
