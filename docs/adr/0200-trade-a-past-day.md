# ADR-0200: Let the strategies and the AI trade a past day

**Status:** Accepted (2027-01-01; asked for by Naveen).

## Context
Naveen wants to see what would have happened: take a recent closed day, let the strategies and the AI trade it
as if it had not started, and watch it on the chart. The day replay (ADR-0066) only shows what the app really
did, and "Test the AI" (ADR-0137) gives a score over many moments, not a day to watch.

The danger is a flattering result. One price from later in the day is enough to make any trader look good.

## Decision
1. **One page for both accounts**, "Trade a past day" under Charts: Nifty and Sensex at `/zerodha/past-day`,
   Bitcoin and gold at `/past-day`. The chart fills as the clock runs; trades, totals and reasons appear only
   when the clock reaches them.
2. **Nothing later is reachable.** Nifty and Sensex run through the live `PaperTrader` on a `ReplayClock` and a
   `PastTape`, which hands out only minutes that were complete at that moment. Bitcoin and gold use the candles
   known at a moment, as in ADR-0137. Tests change the prices after a moment and expect the same question.
3. **The same rules as live.** Limits, sizes, charges and exits are not written a second time.
   `DayReplayer` is the strategy interface; each market family has one implementation.
4. **Strategies are free.** They start at once and need no AI.
5. **The AI costs money, so only a tap starts it.** The page first shows what each choice costs. The most a run can
   cost is stored before sending and counts in the $10 daily limit, after what live reads still need. When there
   is no room, the run waits. Questions go out together at half price, and the same day is never paid for twice
   in the same way.
6. **Only days the model cannot remember**: the `clean-from` date of ADR-0137 applies.
7. **Answers are stored, trades are not** (`past_day_ai`, V88). Trades are worked out from the answers, and never
   enter the paper record, the real record, or the size rules that read them.

## Alternatives considered
- **Ask the AI minute by minute while the user watches.** It looks more alive, but costs twice as much and takes
  hours of waiting over a day. Asking ahead and playing back shows the same, because each question is complete
  by itself.
- **Write the past trades to the paper tables.** Less code, but one mistake would mix invented and real results.
- **Extend "Replay a day".** That page answers "what did the app do"; mixing it with "what would it have done" invites
  reading one as the other.

## Consequences
- One day proves nothing, and the page says so. ADR-0137 found the AI at chance on charts alone.
- The AI sees less than live: no news, order book, funding or option prices. The page names what is missing.
- The index feed keeps minute candles for about 30 days, so Nifty and Sensex days go back no further.
- Strategies chosen with prices that include the day look better than they will be; the page says that too.
- Bitcoin and gold trades close whole at a stop or target and risk $100 each, a simplification of live exits. An
  AI question does not know about its own open trades.
