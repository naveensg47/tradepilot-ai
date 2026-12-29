# ADR-0053: More trades from the same reads (fix what dropped good trades)

**Status:** Accepted (2026-12-14; builds on ADR-0020, ADR-0022, ADR-0024, ADR-0037, ADR-0039)

## Context
Naveen's goal: several good trades a day, fewer losses, longer winning streaks. The autopilot
mostly took one trade a day or none. A read-only look at his database (10-14 Dec 2026) showed
that the limits he can see (4 trades a day, minimum score, cooldown) never blocked a trade. The
trades were lost in plumbing:

| What happened (10-11 Dec) | Count | Cause |
|---|---|---|
| Ready trades dropped "stopped out first" within a second of arming | 19 of 27 | A breakout's stop sits between the price now and the trigger (sell below 3654, stop 3664, armed at 3673); the price was "past" the stop before anything happened |
| Orders rejected "Could not read your Delta balance" | 4 of 8 | One failed balance read just before the order skipped the trade |
| Order refused by Delta, `insufficient_margin` | 1 of 8 | Sized to the full 5x leverage of the whole balance while a Bitcoin trade already held margin |
| Signals blocked by a 30-60 s price-lag pause | 8 of 17 | Delta's mark price is stamped about once a second, so a healthy feed measures ~1000 ms; the limit was 1000 ms, which flapped all day |
| Bitcoin skipped LOW_REWARD_TO_RISK | 43 | Only gold got the AI's own read; Bitcoin depended on code setups that rarely clear a 200-point target |
| AI budget | ~$2 by 07:00 UTC | Quiet-hour reads could spend the $5 before the New York open |

Also, an entry that expired or was cancelled unfilled counted as one of the day's trades.

## Decision
No trading rule is loosened; each fix removes a way a trade the AI already chose was lost.

1. **Ready trades** (`ArmedTrade.stoppedBy`): the "stopped out first" check runs only when the
   price started on the safe side of the stop. Otherwise the idea waits for its trigger, a newer
   read, or the end of its time.
2. **Balance read** (`WalletEquity.forSizing`): three tries with a short pause, then a balance read
   in the last 15 minutes (`tradepilot.trading.balance-fallback-for`).
3. **Free margin** (`BracketOrderPlacer.freeMargin`, `PositionSizer.size(..., freeMargin)`): risk is
   still a share of the whole balance, but the leverage cap applies to `margin-use` (90%) of the
   balance minus the margin the user's other live trades hold.
4. **Price-lag pause** at 2500 ms p95 (`tradepilot.marketdata.health.max-lag-p95`).
5. **Trades per day** count only entries that may fill or did fill (EXPIRED/CANCELLED with nothing
   filled are left out; paper signals that never reached their entry too).
6. **Bitcoin** gets the AI's own read hourly (`ai-led.every-by-symbol`), outside the fast windows.
7. **Budget pacing** (replaced by ADR-0128): reads outside the fast windows keep `ai-led.open-reserve-dollars` ($1) back
   for each window still ahead on the UTC budget day. Big candles are still read at once.

## Alternatives considered
- **Raise trades per day / lower the score / shorten the cooldown**: rejected for now. The data
  shows they never blocked a trade; loosening them would not add trades and weakens the
  discipline layer.
- **Drop the "stopped out first" check entirely**: rejected; for a pullback idea (buy lower, stop
  below) a gap through the stop really does mean the idea was wrong.
- **Market orders when the balance read fails**: no; the size still needs a balance.
- **Turn the lag pause off**: rejected; a lagging feed is a real danger with tight stops. 2.5 s
  keeps the guard for real outages.
- **Prompt caching to save AI money**: the fixed system prompt is ~2,300 of ~8,000 input tokens
  and reads are 30 minutes apart outside the opens, so a 5-minute cache would rarely hit. Left as
  a later option (1-hour cache) if the budget still runs out.

## Consequences
- Breakout ideas can now fire; more trades per day from the same AI calls.
- Bitcoin reads add about $1-1.5 a day; the opens reserve protects gold's New York window.
- The lag guard reacts later (2.5 s instead of 1 s) to a slow feed.
- Watch in the log: "Ready trade #… FIRED", "Using the balance read at …", "margin held by open
  trades", "kept for the … market open(s) still ahead".

## Amendment 1 (2026-12-27): the day opens again too

Point 5 gave the trade back, but the day stayed closed. When the last trade of the day was only an
entry waiting for its price, the app wrote "All 4 trades for today are used" and kept the day locked
until midnight, even after that entry ended without filling. A run against a stand-in for Delta showed
it with an order that never reached the exchange.

- **A day locked for its trades follows the count.** When an entry ends without filling, the next trade
  may use its place. There are never more real trades than the limit.
- **A reached loss limit and a protected good day still hold until midnight**, whatever happens later.
  The loss limit now also looks at the lowest point of the day, so it holds when it was reached while
  the day was already locked for its trades.
