# ADR-0196: One workspace per broker account

**Status:** Proposed (2027-01-01; asked for by Naveen).

## Context
The app was built for one broker. Nifty 50 and Sensex (ADR-0195) arrived as an eighth entry in Delta's
menu, between Strategies and Results, although almost nothing around it applies to them: the live prices,
"Testnet orders", the autopilot's state, the limits, the dollar results and "Stop everything" are all
about Delta. Naveen wants to choose a broker after signing in and then see only that broker's pages, as
if each broker were a client account.

## Decision
1. **After signing in, choose an account** (`/accounts`): one card per broker with what is traded, the
   currency, where orders go and how many trades are open. Someone who was sent to sign in from a page
   also gets a link back to it. The panic page skips the choice.
2. **Each account is a workspace** with its own menu, top bar, settings, phone bar and accent colour.
   Delta keeps the live prices and the kill switch. Zerodha has Home, Results and Settings, and says
   "Paper only". Green, red and amber mean the same in both.
3. **The address says which account it is.** Zerodha lives under `/zerodha`; Delta keeps every address
   it had, so bookmarks and links still work. Nothing is remembered elsewhere, so two
   tabs, a reload or the back button cannot show one account's frame around the other's page.
4. **A switcher next to the logo** on every page names the open account and changes it in two taps.
5. **No total across accounts.** Dollars on a testnet and rupees on paper do not add up to anything.
6. **Signing in, two-step codes and Telegram belong to the person**, not to a broker. Both workspaces
   open the same pages for them, but each lists only its own alerts.
7. **Only pages that exist are in a menu.** Zerodha has no empty chart, autopilot or order page.

In code, `lib/brokers.ts` describes an account, `AppShell` draws any account, and `DeltaShell` and
`ZerodhaShell` fill in what belongs to each. A third broker is one entry, one shell and its routes.

### The next steps, not built here
| Step | What it adds | What it needs |
| --- | --- | --- |
| Kite sign-in and live prices | A `broker_account` table (broker, whose account, state), the Kite key encrypted like Delta's (ADR-0057), the daily sign-in on Zerodha's own page, a Zerodha chart | The Rs 500 plan, and a rule worth following on paper |
| Balance and positions | Read only | The account holder's sign-in each trading day |
| Orders | An `exchange-zerodha` adapter of `ExchangeGateway`, and its own limits, kill switch and trade record | Naveen's explicit yes; a registered address |

The gateway, ledger, limits and kill switch serve one exchange today. They must be kept per account
before a second one may trade, otherwise a loss on one would stop the other, or not stop it.

## Alternatives considered
- **A broker filter on the shared pages.** Less to build, but every page would need two meanings,
  and a missed filter shows the wrong account's money.
- **Keep the open account in the browser's storage.** Two tabs would then disagree with their frames.
- **Move Delta under `/delta`.** More even, but it breaks bookmarks and the phone's Panic icon for no gain.
- **A separate app per broker.** Two sign-ins, two builds, and the same fix made twice.
- **The broker account table now.** Nothing would read it until Kite is connected.

## Consequences
- In Zerodha's pages the Delta kill switch is two taps further away. The account choice shows Delta's
  open trades, and the phone's Panic page is unchanged.
- A new page belongs to one broker's menu. A new alert is Delta's unless `lib/brokers.ts` says otherwise.
