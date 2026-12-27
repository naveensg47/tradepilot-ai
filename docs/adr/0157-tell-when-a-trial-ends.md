# ADR-0157: Tell the trader when a strategy's trial ends or goes on

**Status:** Accepted (2026-12-27; completes ADR-0148, uses the alerts of ADR-0050)

## Context
A new strategy practises for three days and then starts trading by itself (ADR-0148). Only the
Strategies page showed that. The trader should hear when a strategy begins to place orders, and when
it does not because practice went badly.

## Decision
- **"Trial over"** names the strategy, its market and trade type, how its practice trades did, and where
  its orders go from now on. That is looked up when the message is written: testnet, real account (where
  the AI must also agree, ADR-0143), or practice only.
- **"Trial goes on"** is sent once per trial, not at every hourly check. When it passes later, "Trial over"
  follows.
- **No message when the trader pressed "Start trading now"**: they know.
- **No new switch.** Both use "Strategy check" in Settings › Alerts, which already covers strategies being
  replaced or stopped. In sleep mode they are counted in the wake-up summary, like other alerts.
- **Read from the database, like the other alerts.** `AlertPoller` reads `strategy_trial`, so nothing is
  lost or repeated by a restart, and a failed message is tried again.

## Two ways to remember what was told
Ended trials are read in the order they ended, so one cursor is enough. Extended trials are not found in
a fixed order: one whose prices could not be loaded may be found hours after a trial with a later end,
and a single cursor would skip it. Each gets its own row in `alert_cursor`, `TRIALS_EXTENDED:<id>`.

A trial counts as extended when it was checked after its planned end and still runs a minute later. The
loss limit stays in one place, `StrategyTrialService`. For that, the service now replays all parts of a
playbook before it stores any result.

## Alternatives considered
- **Publish an event from the trial service.** Lost when the app stops before the message is sent.
- **A "told" column in `strategy_trial`.** Clear, but needs a migration and makes the alert module write
  to another module's table.
- **A switch of its own.** One more setting for a message that comes a few times a month.

## Consequences
- No migration. A few small rows stay in `alert_cursor`.
- With "Strategy check" off, a trial that ends is not told later when the switch is turned on again.
