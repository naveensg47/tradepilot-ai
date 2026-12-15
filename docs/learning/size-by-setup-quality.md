# Size by setup quality (ADR-0064)

## What changed
The autopilot now risks the full per-trade risk only on its best setups ("A+") and half of it on
the rest. Nothing is blocked; weaker trades are just smaller. The Autopilot feed and the Trades
page say "A+ setup · full size" or "Weaker setup · half size".

## Flow
```
SignalCreatedEvent (a 15m read or a fired ready trade)
  → PreTradeCheckRunner
      SetupQualityRule.grade(conviction, checklist score, big picture agrees?)
        A+  : conviction ≥ 4, score ≥ 75, 1h/4h trend with the trade → share 1
        else: share 0.5 ("Weaker setup (score 70, …)")
      PreTradeRequest(…, quality)
  → PreTradeGate.check
      DisciplineRules.allowedRisk(settings, last loss, requested, share)
        full risk × share, then ≤ the last losing trade's risk
      SharedRiskCap (BTC/gold same bet) sizes down further if needed
  → pre_trade_check.allowed_risk_pct + setup_grade (V35)
  → BracketOrderPlacer sizes contracts from that risk
```

## Concepts
- **Position sizing by edge.** A trade's expected value is edge × size. If A+ setups win more
  often, giving them more of the risk budget raises the average result without raising the worst
  case, because the cap stays the same.
- **Grading vs gating.** A gate says yes/no; a grade only changes how much. Keeping quality out of
  the yes/no decision keeps the number of trades the same.
- **Order of caps matters.** Applying the half share before the after-loss cap avoids a "ratchet":
  otherwise each weaker loss would halve the next trade again.
- **Fail-safe defaults.** Missing data (no score, no trend read) counts as "not met", so a bug or a
  data gap can only make a trade smaller, never bigger.

## How to explore
- Unit tests: `SetupQualityRuleTest`, `DisciplineRulesTest`, `PreTradeGateTest`.
- Log: `Decision 123 XAUTUSD sizing: Weaker setup (score 70 (A+ needs 75)); 50% of the usual size.`
  then `Pre-trade check PASSED … (score 70, STANDARD, risk 1.5%)`.
- SQL: `SELECT setup_grade, count(*), avg(allowed_risk_pct) FROM pre_trade_check WHERE allowed
  GROUP BY 1;`
- Try other thresholds in `application.yml` under `tradepilot.discipline.setup-quality`.
