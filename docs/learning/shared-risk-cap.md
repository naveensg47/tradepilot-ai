# Shared risk cap (ADR-0062)

## What changed
If the autopilot already has a gold buy open and Bitcoin has been moving with gold lately, a new
Bitcoin buy is the same bet. It still trades, but smaller, so both together risk at most 1.5 times
your per-trade risk. When the two markets are not moving together, nothing changes.

## Flow
```
PreTradeGate.check (new trade)
  allowed risk from the discipline rules
  → TradeLedger.openTrades      (side + risk of each open trade)
  → SharedRiskCap.cap
      Comovement.correlation    (CandleComovement: hourly log returns, 72 h, Pearson, cached 15 min)
      SharedRiskRule.apply      (pure)
        |corr| >= 0.5 and same way through the link → same bet
        left = 1.5 x per-trade risk − risk already on that bet
  → allowedRiskPct = min(risk, left); left = 0 → veto SHARED_RISK
```

## Concepts
- **Correlation:** +1 the markets move together, −1 opposite, 0 unrelated. Measured on returns, not
  prices, because two rising prices always look "correlated".
- **Same bet:** a buy on each of two markets that move together, or a buy and a sell on two that
  move opposite, win or lose together.
- **Size down, don't block:** the risk-based sizer turns a lower risk percent into fewer contracts.

## How to explore
- `SharedRiskRuleTest` and `CandleComovementTest` in `modules/risk/src/test/.../shared`.
- `PreTradeGateTest` shows the gate with the cap; `SharedRiskLedgerIT` the database side.
- Watch the log for "Hourly correlation" and "Shared risk cap".
- Tune `tradepilot.discipline.shared-risk.*` in `application.yml`.
