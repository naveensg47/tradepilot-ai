# ADR-0206: Trade film, a finished trade played back candle by candle

**Status:** Accepted (2027-01-02; an idea of Claude's, after Naveen asked for ideas that stand out).

## Context
A finished trade shows its result, and "Replay a day" (ADR-0066) shows a whole day of one market. Neither answers the
question after a loss: what did the app see and think at each moment, and when could it have known better? Everything
needed was already stored, in six tables and on four pages.

## Decision
1. **The film is the chart of a finished trade's page.** It opens on the last frame, so the page is as useful as before, and
   "Play it back" starts it. It replaces the day chart and the list of steps there.
2. **It moves candle by candle, not by the clock.** Nights and weekends take no time. It rests 2.5 seconds where something
   was thought or done, long enough to read it.
3. **A candle appears only when it is complete**, so its high and low are never given away.
4. **Only what was stored then is shown:** the AI's plan, its market reads, the second look (ADR-0134), its opinion of a
   rule's trade (ADR-0175), each step on Delta and the review (ADR-0135). No AI call, so a film is free.
5. **More than 12 reads are cut to those where the AI changed its mind.** A three day trade has hundreds that say the same.
6. **The candle grows with the trade**, from 1 minute to 4 hours, for at most about 360 candles.
7. **Testnet trades:** the real market's candles are moved by the gap stored with the trade (ADR-0113), so entry, stop and
   targets lie where they were judged. The page says so.
8. **Nifty and Sensex paper trades get the same film** on a page of their own (`/zerodha/trades/:id`). A rule has less to say
   than the AI: why it opened the trade and why it ended.

## Alternatives considered
- **A new AI text per step, written afterwards.** It costs money and would explain with hindsight, which is the opposite of
  the purpose.
- **Extending the day replay.** It is built around one calendar day; trades cross midnight and last days.
- **Storing candles with each trade.** Needs a migration and space; the history kept is enough for recent trades.

## Consequences
- One minute prices go back about 30 days. Older trades play in longer candles, and the page says so.
- `TradeDayChart` stays in the journal.
- While building this, the day replay was found to draw its candles 5.5 hours late: it moved times to India time and the
  chart did so again since ADR-0172. Fixed here.
