# Learning note: the AI's opinion on rule trades (ADR-0175)

## Concepts
- **Advice apart from control**: the opinion is written after the entry to a table that nothing in the
  trading code reads. That is stronger than an `if` that ignores the answer, because there is no path from
  the opinion to an order.
- **Asking without steering**: the instructions ask for both sides before the verdict, and allow "not sure".
  Without that, a model tends to agree with a trade that is already open.
- **Freshness**: an opinion given hours later would describe another market, so late trades get none.

## Patterns
- **Polling a table instead of an event**, as in the closing reviews: it survives restarts and AI outages.
- **Port and adapter**: `TradeOpinionWriter` (port), `ClaudeTradeOpinionWriter` (adapter).
- **Upsert with a guard**: `ON CONFLICT ... WHERE NOT by_ai` never overwrites a written opinion.

## Explore
1. `TradeOpinionIT.tradesTheAiMadeOrAgreedToAndClosedOnesGetNone` shows which trades get no opinion.
2. `SELECT trade_id, verdict, in_favour, against, watch FROM trade_opinion ORDER BY given_at DESC;`
   Column `facts` holds exactly what the AI was given.
3. Watch the log for `AI OPINION`.
