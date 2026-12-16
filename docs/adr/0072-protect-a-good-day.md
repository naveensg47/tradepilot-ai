# ADR-0072: Protect a good day (half size or stop once the day is up)

**Status:** Accepted (2026-12-16; daily idea approved by Naveen)

## Context
A green day often turns red the same way: after a good win the next trades keep the same size,
the market turns choppy, and two or three ordinary losses give the gain back. Naveen's standing
goal is to extend winning streaks and minimise losses, without rules that stop trades for no good
reason. Professional desks handle this with a "profit lock": once the day is up a set amount, the
rest of the day is traded smaller, or not at all.

ADR-0014 forbids promising profit. This rule promises nothing: it only changes what the autopilot
does *after* a gain has already been banked.

## Decision
1. **Two new discipline settings** (per account, `discipline_profile`, Flyway V41):
   - `goodDayPct` (default **2**, range 0-50, **0 = off**): today's realised profit, in percent of
     the balance at the 00:00 IST reset, at which the day is protected.
   - `goodDayStop` (default **0**): 0 = keep trading at **half size**, 1 = **stop new trades until
     midnight**.
2. **Half size** is an overlay like sleep mode (ADR-0052): `DisciplineRules.halfSize` halves the
   risk per trade (never below 0.1%) in the settings the gate and the sizer read. It is applied
   after the sleep overlay, so asleep on a good day is a quarter of the trader's risk.
3. **It holds until midnight.** The first time a day reaches the level in half-size mode, a
   `GOOD_DAY_PROTECTED` row is written to `discipline_event`; while it exists for today, half size
   stays even if a later trade gives part of the gain back. In stop mode the day enters
   `LOCKED_FOR_DAY` with the reason "Good day protected: …", which already holds until the reset.
4. **Tighten now, loosen tomorrow** still applies. For `goodDayPct`, 0 is the loosest value
   (`DisciplineSetting.offAtZero`): turning it on, or lowering the level, applies at once; turning
   it off or raising the level waits for midnight. Switching to "stop" applies at once.
5. **Shown** on the Autopilot page (`AutopilotStatusView.goodDay`) and in Settings › Discipline.

## Alternatives considered
- **Lock in a share of the peak (trailing day stop).** Needs open-trade P&L in the discipline
  engine, which only counts realised trades; more complex to explain. Can come later.
- **Stop by default.** Too strict for Naveen ("rules must not block trades"); half size keeps the
  autopilot trading while cutting what a bad afternoon can cost.
- **Count open trades' profit.** Unrealised profit can vanish; the rule acts only on banked profit.

## Consequences
- With 3% risk and the 2% default, one good win usually switches the day to 1.5% per trade.
- The backtest and the strategy lab do not model it yet (they report R multiples per trade).
- Telegram already sends lockout alerts, so stop mode is announced; half size is shown on the page.
