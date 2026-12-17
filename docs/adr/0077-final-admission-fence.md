# ADR-0077: Final admission fence and positive risk

**Status:** Accepted (2026-12-16; IR-14 and IR-05, builds on ADR-0075)

## Context
ADR-0075 runs one account's check, record and order under one entry lock, so two entries can no
longer both pass on the same open trades. Two gaps remained (Development Requirements IR-14, IR-05):

- **Stale approvals.** Between `PreTradeGate.check` and the exchange call the placer reads the
  instrument, the wallet and the free margin, and sets leverage, over the network. A trade closing
  in that window can lock the day or switch a good day to half size (ADR-0072); sleep mode can
  start (ADR-0052); a setting can be tightened at once (ADR-0014); the signal can pass its age
  limit. The order then went out under limits that no longer held. The kill switch was already
  covered by `EntryGuard` (ADR-0069).
- **Zero risk.** Setup shares (ADR-0064), overlays and the shared cap (ADR-0062) round down at
  4 decimals. A tiny share could round the allowed risk to 0. The gate allowed it and the insert
  then failed on `pre_trade_check_risk_ck`, logged as an error, with no stored reason.

## Decision
1. **Fence.** `PreTradeGate.fence(user, request, approvedRisk)` runs again right before sizing and
   sending (`BracketOrderPlacer`, via an `EntryFence` the pre-trade runner supplies). It refuses
   when the account is no longer active, when the signal is now too old or dated in the future,
   or when the risk the account would allow now (same rule, same share, shared cap over the
   *other* markets) is lower than the approved risk. It never raises risk and never resizes up.
   A refused trade is stored as REJECTED with the reason in plain words.
2. **Capacity is not re-checked by the fence.** The entry lock and the trade's own `PLACING` row
   hold it; re-running the position checks would count the row against itself.
3. **Fail closed.** If the fence throws, the order is not sent.
4. **Positive risk.** When the allowed risk is zero after every cap, the gate vetoes with
   `RISK_TOO_SMALL`. The check row keeps the trader's per-trade setting as its (positive) figure,
   like the shared-cap veto keeps its uncapped figure.
5. **Overlay floor kept.** Sleep mode and the good day halve risk but not below the 0.1% setting
   minimum (ADR-0052, ADR-0072). This is a deliberate policy, never above the trader's own
   setting, not a rounding defect, so it is unchanged.

## Alternatives considered
- *Resize the order to the new limit instead of skipping.* Fewer lost trades, but the stored
  check, the alerts and the reports would show a size nobody approved. Skipping keeps one
  approval per order; the next 15-minute read is checked under the new limits.
- *Re-run the whole gate.* Its open-trade checks would veto on the trade's own row.
- *Move the network reads before the check.* The window would shrink but not close, and the
  wallet read belongs to sizing.

## Consequences
- Rarely, a trade approved a moment before a good day, a lock or sleep starts is skipped with a
  plain reason. That is the intent: the newer limit wins.
- Paper mode is unchanged: its check is recorded in the same locked step and sends nothing.
- `RISK_TOO_SMALL` appears in the Why-no-trades counts; the frontend shows the code until a label
  is added.
