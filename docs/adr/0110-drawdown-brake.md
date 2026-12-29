# ADR-0110: Drawdown brake (Recovery mode at half size after a fall from the best balance)

**Status:** Accepted (2026-12-21; daily idea approved by Naveen)

## Context
The daily loss limit (ADR-0014) and the cooldown stop a bad *day*. They do not see a bad *week*:
three ordinary losing days in a row each stay under the daily limit, the next morning starts at full
size again, and the account keeps digging at the same pace. Professional desks scale down after a
drawdown and scale back up once part of it is recovered. Naveen's standing goal is to minimise losses
and extend winning streaks without rules that block trades, so the brake must change *size*, never
*whether* the autopilot trades.

## Decision
1. **New discipline setting** `drawdownBrakePct` (per account, `discipline_profile.drawdown_brake_pct`,
   Flyway V63): default **5**, range 0-50, **0 = off** (`offAtZero`, like the good day, so turning
   it on or lowering it applies at once, turning it off or raising it waits for midnight).
2. **The rule** (`risk/discipline/DrawdownBrake`, a pure function):
   - Walk the current mode's closed trades of the last **90 days** in close order and keep a
     running realised balance. The best balance so far is the **peak**.
   - When the balance is `drawdownBrakePct` % below the peak, **Recovery mode** starts.
   - It ends when the balance climbs back **halfway** from the lowest point to the peak.
   - After it ends, that balance becomes the new peak, so it starts again only on a fresh fall.
3. **Half size** is an overlay (`DisciplineRules.halfSize`, never below 0.1 %), applied after the
   sleep overlay and before the good-day half. They stack: asleep, recovering and on a good day is
   one eighth of the trader's risk. Recovery mode is not a `DisciplineState`; trading stays ACTIVE.
4. **Balances come from realised trades only**, anchored on today's balance (wallet on Delta, paper
   equity on paper): the balance after a trade is today's balance minus every later trade's profit.
   A deposit or withdrawal moves every point equally, so it never starts or ends the brake.
5. **Per mode** like the daily loss limit (IR-17, ADR-0076): paper results never brake real trading.
6. **Logged once each way** as `RECOVERY_MODE_ON` / `RECOVERY_MODE_OFF` in `discipline_event`
   (`appendSwitch`: an advisory lock and "only if the newest of the pair differs"). The alert poller
   turns them into the "Safety stops" Telegram alert.
7. **Shown** in `GET /api/v1/autopilot/status` as `recovery {on, brakePct, recovering, peak, balance,
   fallPct, recoverAt, riskPct}` and on Home as a "Recovery mode" card.

## Alternatives considered
- **Store the peak in a column.** Simpler to read, but it needs a job to keep it right, breaks on
  deposits, and a restart or a bug could lose the state. Rebuilding from the ledger is deterministic
  and testable, and costs one indexed query every 15 s.
- **Stop trading after a drawdown.** Rejected: Naveen wants the autopilot to keep taking trades
  (2026-12-11), and a pause also stops the trades that would win the loss back.
- **Unrealised P&L in the balance.** Rejected: open trades swing; the brake would flicker. The
  daily rules use realised profit too.
- **Release at full recovery.** Too slow: at half size, climbing all the way back takes twice as
  many winners. Halfway is the common desk rule and gives full size back once the run has turned.

## Consequences
- After a 5 % fall the next trades risk half as much until half the fall is back. Naveen can change
  the share or set 0 to turn it off in Settings › Discipline.
- The backtest and strategy search do not model the brake yet (policy parity, ADR-0083): it is a
  live-only discipline overlay, like sleep mode.
- The 90-day window means a peak older than three months no longer counts.

## Amendment (2026-12-29): no switch from a balance that was not read

Right after a start, before Delta answered, the balance fell back to the paper equity of $10,000. On
29 December that ended Recovery mode for about two minutes on an account of about $173 (new trades were
paused). Now the balance recorded with the newest trade, plus what closed since, stands in until the
wallet is read. Recovery mode and the good day are switched only once it was read. A deposit or
withdrawal made while the app was off is seen at that moment.
