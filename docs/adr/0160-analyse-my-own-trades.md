# ADR-0160: Analyse the trader's own trades from Delta's files

**Status:** Accepted (2026-12-27)

## Context
The trader also trades by hand on a real Delta account and wants the app to show which habits cost
money. The app only knows the autopilot's trades.

## Decision
- **A page of its own, "My own trades" (`/my-trades`).** The trader uploads Fill History, Order History
  and Asset History as Delta exports them. Fill History is always needed; the other two add stops,
  balance, funding and liquidation fees.
- **Whole trades are rebuilt from fills.** A trade runs from the first fill until the position is back
  at zero; a fill that turns the position ends one trade and starts the next.
- **The result is checked against the account.** Asset History has the money Delta booked. When it
  differs from the rebuilt result by a dollar or more, the page says not to rely on the numbers.
- **Nine habits, fixed rules, no AI:** fees, losses bigger than wins, forced closes, no stop, back in
  within 15 minutes of a loss, 25% bigger after a loss, adding to a loser, going on after 3 losses in a
  day, more than 5 trades in a day.
- **A habit must earn the word "costly".** Its trades lost money together *and* averaged at least 25%
  worse than the others, with at least 5 trades on each side. If the gap is under two standard errors
  the page adds that it could be chance. Habits that did no harm are listed as such.
- **The files are stored as uploaded** (`own_trade_file`, V80), one per kind and account, and analysed
  again at each visit. A better check then also works on old uploads. "Delete my files" removes them.

## Privacy and safety
- Every query names the signed-in user. File names are not sent, because Delta puts the account number
  in them. Logs hold counts only, and a refused row is named by its line, not its content.
- Nothing outside `journal.owntrades` reads the table, so it cannot change sizes, limits, results or
  the go-live check.

## Alternatives considered
- **Read the account with an API key.** No upload, but it needs a key of the real account in the app,
  and the files hold the same facts.
- **Put them in the `trade` table.** Reuses Reports, but would mix hand trades into the autopilot's
  record, its limits and the go-live check.
- **Analyse in the browser, store nothing.** Most private, but the report is gone after a reload and
  the rules would live outside the tested backend.
- **Let the AI judge the trades.** Costs credit and cannot be checked; counting is what is needed here.

## Consequences
- Only the rows in the file count: a trade still open at its end is left out, and one that began
  before it is noticed through the account check only if Asset History is there.
- Order History shows the last price of a stop, not its moves. Any trigger order on the closing side
  counts as a stop, so "no stop" is never claimed wrongly for a stop moved into profit.
- Results are in dollars for futures. Coin purchases such as `BTC_INR` are left out and named.
