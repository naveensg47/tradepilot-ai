# ADR-0134: A second look before entering a waiting trade

**Status:** Accepted (2026-12-25; idea of the same day, Naveen: "cool")

## Context
Each read may leave trades waiting for a price (ADR-0039, ADR-0061). Code entered them the moment the
price came, up to hours later, without asking whether the reason still held. On 2026-12-23 buys were
filled into a fall that had started after they were planned. The study of 2026-12-24 found the AI's
triggered plans reach their first target about as often as chance (53% against 52%).

Two things pull the other way: Naveen does not want rules that block trades, and a price does not wait.

## Decision
1. **One quick AI look at the trigger.** When the price reaches a waiting trade and every code check
   passes, the AI gets the plan, why it was made, what the price did since (5 minute candles, the last
   15 one-minute candles), who is pushing, its own newer read, news since, and the bigger charts. It
   answers one question: is the reason gone? Unsure means enter.
2. **Ten seconds at most** (`tradepilot.signal.second-look.max-wait`), facts included; the AI call
   itself gives up after 8 and is not retried. **No answer means enter as planned**: too slow, offline
   or out of budget never costs a trade.
3. **Entry at the price now.** After the look the plan is checked again at the live price. If that no
   longer passes, or the price ran more than a third of the way to the first target, the order waits
   at the plan's own price, as before. Only a price already past the stop ends the trade.
4. **A skip is a decision**: stored with the reason `REASON_GONE`, shown in AI Insights and "Why no
   trades?", and told on Telegram ("Waiting trade not taken"). That alert now waits for the check, and
   also stops saying "the entry order is on its way" for trades that code refused.
5. **Every look is followed** (table `second_look`, V72) on real-market 1 minute candles to the first
   target or the stop, 24 hours at most, by one rule for entered and skipped trades. The Autopilot page
   compares them in points after costs and says when there are too few to judge.
6. **Not for re-entries** (ADR-0060): code decides those on a candle that just closed.

## Alternatives considered
- **Look when the price comes near, so the answer is ready at the touch.** No wait, but it pays for
  many touches that never come and misses the last move into the level, the part that matters most.
  Worth another try if the measured wait turns out to cost points.
- **Enter first, close again if the AI disagrees.** Pays fees twice for every skip.
- **A code rule** ("skip after three candles against the trade"). Free and instant, but 420 days of
  candles showed no such filter that beats chance (study of 2026-12-24).
- **Skip when the AI does not answer.** Safer on paper, but an outage would stop all waiting trades.
- **Only record the verdict and enter anyway.** The cleanest test, but the skipped trades are followed
  on candles in any case, so the same comparison is possible while bad entries are already avoided.

## Consequences
- Entries come some seconds later. The wait and the price after it are stored for each look.
- Cost: an estimated $0.02 to $0.03 per look inside the daily AI cap; tokens count after a restart too.
  A call that times out reports no tokens, so its cost is missing from the app's total.
- The comparison is a ruler, not the account: real trades take part profit and move their stop.
- Whether skipping helps is not known yet. With fewer than 10 decided skips the page says so.
  `TRADEPILOT_SECOND_LOOK=false` switches it off.
