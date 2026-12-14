# Trade map: the AI plans, code enters (ADR-0061)

## What changed
| Before | Now |
|---|---|
| "Is there a trade NOW?" at every read | "Update your trade map": up to 4 trades at levels for the next 2 hours |
| Each read wiped earlier ready trades | They stay until they fire, expire or the AI cancels them by number |
| A trade could fire after the price already ran | Skipped if the price is a third of the way to TP1 past the trigger |
| Reads every 30 min, 5 in the opens | Every 15 min, 10 in the opens |

## Flow
```
15-min read -> AiLedRead.brief (+ "Your trade map" with #numbers)
            -> Claude (setup-judge-v9): readyTrades (<=4 new), cancelReadyTrades
            -> ReadyTradeBook.arm(symbol, id, ideas, cancels, atr, price)
                 cancel by number -> same side within 0.3 ATR replaced -> cap 4 (oldest out)
live tick -> ReadyTradeBook.onPrice
                 expired? stopped first? chasedBy(price)? -> else FIRE -> ReadyTradeFirer
```

## Concepts
- **Planner and executor:** a slow, smart planner (the LLM, ~8 s per call) and a fast, simple
  executor (code on every tick) is how trading desks split work. The plan is made before the move,
  so the entry does not depend on how fast the planner thinks.
- **Persistent state over replacement:** a map that is edited (add, replace near the same level,
  cancel) keeps good ideas alive; a list replaced on every read forgets them.
- **No-chase rule:** reward shrinks as the entry moves toward the target while the stop stays put.

## How to explore
1. `ReadyTradeBookTest`: map persistence, same-level replacement, cancel by number, cap of four,
   no-chase.
2. Log: "XAUTUSD trade map: 3 waiting", "not chasing".
3. psql: `SELECT status, closed_detail, count(*) FROM ready_trade WHERE created_at > now() -
   interval '1 day' GROUP BY 1, 2 ORDER BY 3 DESC;`
