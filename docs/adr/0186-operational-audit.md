# 0186 — Audit trading controls without changing trading policy

Proposed against 0ac83021. No migration. Applies to manual discipline limits, admission checks, stored execution facts and management events.

Preserve each unsaved field against the version the trader saw. On refresh, carry only actual edits onto current server values. Continue showing conflicts and checking same-field edits against the latest limits. Never replay an untouched pending limit. Tightening, withdrawal, reset timing and hard caps remain server decisions.

Keep the entry gate and last-moment fence separate. The account, exposure, available price and risk can change before sending. Repeated veto codes across different decisions alone cannot justify bypassing a guard. Keep existing policy, manual overrides and fixed study windows.

Use the recorded TESTNET plan for slippage and the recorded partial quantity for reduced exposure. A PARTIAL_EXIT event may merely announce a target or a refusal. In the UI keep the detail intact and mark reductions only on recognized fill messages. Older unnumbered fills retain the first-target label. No provider or exchange interaction is needed.

[Checks and limits](../validation/section-h/README.md). Account outputs stay local.
