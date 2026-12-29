# ADR-0135: Learn from every closed trade

**Status:** Accepted (2026-12-25; idea by Naveen the same day: "after every trade closed, autopilot
can analyse, tell what went wrong and right, and learn from it")

## Context
The AI already learns once a day: the nightly review (ADR-0043) turns yesterday's calls into lessons,
and each read shows the last 7 days of results (ADR-0037). Both look at *calls and numbers*. Nothing
looks at one real trade: the plan, how the price moved while it was open, what the stop moves did and
what happened after the exit. That is where "stop too close" can be told from "wrong direction".

The danger is learning too much from one trade. The study of 2026-12-24 found the AI's results close
to chance over 64 trades, so a single win or loss says very little.

## Decision
1. **One review per closed trade.** `TradeReviewService` checks once a minute for a closed trade
   without a review and handles at most one, newest first. It reads the database rather than listening
   for the close, so trades closed while the app was off (up to 3 days) are caught up and the trading
   code is unchanged.
2. **Code measures, the AI judges.** Code measures on real-market candles how far the price went for and
   against the trade. The AI gets that with the plan and its reasons, every step, the candles and big
   news, and writes: what went right, what went wrong, one main cause from a fixed list, one lesson.
   "A fair try that lost" is on the list, so a sound plan that lost is not called a mistake.
3. **Four hours later** code adds what the price did after the exit: whether target 1 came after all, and
   how much more room the stop would have needed. No second AI call.
4. **Into the next reads.** `TradeLessons` gives every read the last 4 lessons on that market and what
   *keeps repeating* over 30 days. Something is named only after it happened 3 times, always with "of how
   many". The AI is told that one lesson is a reminder, never the only reason to take or skip a trade.
   The nightly review gets the day's trade reviews too.
5. **No rule blocks a trade** because of a lesson (Naveen, 2026-12-11).
6. **Shown** on the Trades page (a card, and with each finished trade) and sent on Telegram after the
   "Trade closed" message, under the same switch. Late reviews are not sent.
7. **Without the AI** (no money left, offline) the measurements are stored and the AI is asked again every
   hour, up to 26 times and while the trade is at most 3 days old.
8. Only the exchange owner's trades are used (ADR-0071). Multi-day breakouts are reviewed but not shown
   to the reads: a fixed rule made them (ADR-0130). Table `trade_review` (V73); tokens count in the cap.

## Alternatives considered
- **Wait some hours, then review with the full picture.** Better informed, but the next trade is often
  made within the hour, and the trader wants to hear it at the close.
- **Let a lesson change stops or block setups by itself.** Fast, but it would chase luck: with a handful
  of trades almost any rule looks good.
- **Let the AI count its own patterns.** Cheaper to build, but it is poor at counting; code counts.
- **Free-text causes only.** They read well but cannot be counted over many trades.

## Consequences
- About one more AI call per closed trade, estimated at $0.03 to $0.05, inside the daily cap.
- Whether the lessons raise the win rate is not known. Compare results before and after once there are
  about 30 more trades; `TRADEPILOT_TRADE_REVIEW_FEED_LESSONS=false` keeps the reviews but hides them
  from the AI.
- Some stopped trades reach target 1 later by chance. The count is a lead, not proof that stops are wrong.
