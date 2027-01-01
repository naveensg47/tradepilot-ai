# Learning note: one app, separate workspaces

**The idea in one line:** put "which account am I in?" in the address, and let everything follow from it.

- **Derive, don't store.** `brokerOf(pathname)` works the account out from the address. A second copy of
  that fact, in storage or in state, could disagree with the page; this one cannot.
- **Composition over conditions.** `AppShell` has no `if (broker === ...)`. It draws a frame and takes the
  broker's parts as props ("slots"). `DeltaShell` passes prices and the kill switch; `ZerodhaShell` a badge.
- **Nested routes.** In `App.tsx` each shell is a parent route and its pages render in the `<Outlet />`.
  Leaving Delta unmounts its shell, which also closes its live price stream.
- **Colour through variables.** `[data-broker='zerodha']` changes a few CSS variables, and every button and
  link inside follows. No component knows about it.
- **Name what is missing.** ADR-0196 lists what must become "per account" in the backend before a second
  broker may trade. A separate screen does not yet mean separate limits.

**Explore:** `lib/brokers.ts` and its test, `AppShell`, the two shells, then `AccountsPage`.
**Try it:** open Delta and Zerodha in two tabs and reload both. Then work out what would happen if the
open account were kept in `localStorage`. Decision:
[ADR-0196](../adr/0196-one-workspace-per-broker-account.md).
