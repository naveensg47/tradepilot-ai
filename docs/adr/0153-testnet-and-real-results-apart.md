# 0153 · Testnet and real results apart

Accepted (2026-12-27). No migration.

## Context

The app can trade on the Delta testnet or on the real account (ADR-0109), and each trade stores which
one it was on (`trade.venue`). The daily limits already looked at one account only, but Reports did
not. A check of every query that reads trades found these mixing the two:

| Where | What went wrong |
| --- | --- |
| Drawdown brake (ADR-0110) | A testnet losing run could halve real trades, and testnet gains could hide a real one |
| Second try after a stop-out (ADR-0060) | A testnet stop-out just before a switch could lead to a real-money trade |
| Go-live check (ADR-0055) | Real-money trades counted as testnet proof |
| Reports: results, order quality, funnel | Demo and real dollars in one sum |
| Trades page totals, win rate per strategy, "Real trades" of a strategy in use | The same |
| Evidence: how orders ended | The same |

## Decision

- **One account at a time.** Every sum, win rate or limit takes one account. There is no "both".
- **Reports, Trades and Strategies have a Testnet / Real money choice.** It starts on the account in
  use and is kept in the page address. The API takes `venue=TESTNET|LIVE`; left out, reports and
  strategy records use the account in use.
- **The go-live check always reads the testnet**, whichever account is in use.
- **The drawdown brake, the second try and the results of a strategy in use follow the account in use.**
- **Running trades always show** on the Trades page, whichever account is picked, so a filter can never
  hide an open position. If the app cannot tell which account is in use, it shows no totals.
- **Single trades are marked, not split.** Home, the trade journal and the trade reviews show a "Real
  money" badge.

## What still counts both, on purpose

- **Ideas blocked by the rules and safety stops** are not stored per account. The page says "both
  accounts". They decide nothing.
- **A stop for the day, or a protected good day, holds until midnight across a switch.** It only makes
  trading more careful. Forgetting it on a switch would let someone lift a real stop by switching away
  and back. Storing the account on each event would need a migration; not worth it for one day.
- **The AI's lessons from closed trades** (ADR-0135). They are about how the market behaved, on
  real-market prices, and do not set size or limits.

## Alternatives

- *Follow the account in use everywhere, with no choice.* Rejected: after going live the testnet record
  would vanish from the screens.
- *A "both" view.* Rejected: adding demo and real money is the mistake this fixes.

## Consequences

- Right after going live, Reports and the win rates start empty for real money. That is correct.
- Tests: `SeparateAccountsIT`, `ReportsPage.test.tsx`, `PositionsPage.test.tsx`.
- Rollback: revert the PR; nothing stored changes.
