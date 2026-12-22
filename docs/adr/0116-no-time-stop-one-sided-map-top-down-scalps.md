# ADR-0116: No time stops, a one-sided trade map, and scalps read on 5m, 15m and 1h together

**Status:** Accepted (2026-12-21; Naveen: "don't close any trades because of timing. In scalping it
seems it is analysing the previous 5 min candle and taking the trade, but it has to see the 5m, 15m
and 1h candles and analyse it, because 5 min candles are not going to predict." He also agreed to
stop the trade map holding buy and sell ideas at the same time.)

## Context
The review of trades 45 to 53 (2026-12-21) and Naveen's own read found three problems:

1. **Time stops.** The trade manager closed a trade that had not reached TP1 after 24 candles of its
   chart (ADR-0026), and an adopted strategy's trade at its own time limit (ADR-0031). A trade that
   is still inside its stop is not wrong just because it is slow; closing it gives away the move it
   was planned for.
2. **Both sides on the map.** The trade map (ADR-0061) kept every earlier idea through a new read, and
   the prompt asked the AI to "plan both sides". A buy idea and a sell idea waited at once; when the
   second side fired, the trade manager's early exit closed the first side's open trade (trades 46
   and 52), and the account paid fees on both.
3. **Scalps from one candle.** A scalp read ran on the 5 minute close. The 15m, 1h and 4h charts were
   in the brief only as a summary (structure and levels), and nothing stopped a 5 minute scalp
   against both bigger charts.

## Decision
1. **No time stops.** `tradepilot.trading.manager.time-stop-bars` defaults to 0 (env
   `TRADEPILOT_TIME_STOP_BARS`); 0 means no trade of any type, adopted strategies included, is ever
   closed because time passed. Only the stop, the targets, the trailing stop, the early exit and a
   close by hand end a trade. Flyway V67 lets `trade_management.time_stop_at` be NULL and clears it
   for trades open at upgrade. A value above 0 brings the old behaviour back.
2. **One side on the map.** `ReadyTradeBook.arm` holds one direction per instrument: the side of a
   trade the same read takes now, else the side of its strongest idea (first on a tie). Ideas on the
   other side are dropped and logged; waiting ideas on the other side are closed as REPLACED. A read
   with no ideas leaves the map alone. The prompt (`setup-judge-v14`) tells the AI the map holds one
   side only.
3. **Scalps read top-down.** `FrameAgreement` (signal.ailed) reads the market structure of the 5m,
   15m and 1h charts:
   - the brief gets one line, "Scalp charts together (read 1h, then 15m, then 5m): 5m rising, 15m
     sideways, 1h falling.", whenever SCALP is offered;
   - each bigger chart in the brief now also lists its last 6 candles (open/high/low/close), so the
     AI reads the bars themselves, not only a summary;
   - `TypedPlanCheck` refuses a SCALP whose 15m and 1h structures both run against it (skip reason
     COUNTER_TREND). One bigger chart sideways or with the trade is enough room. Missing candles never
     block a trade.
   - the prompt asks the AI to say in its reasoning what each of the three charts shows.

## Alternatives considered
- **Longer time stops instead of none.** Still closes a sound trade at an arbitrary moment; Naveen
  asked for none.
- **Keep both sides but stop the early exit.** Two opposite positions on one market cannot both be
  right, and Delta nets them into one position anyway.
- **Read every 15m and 1h close with its own AI call.** More calls against the $5 a day cap; one read
  that sees all three charts does the same job.
- **Refuse a scalp when either bigger chart is against it.** Too strict: a 1h pullback inside a 15m
  trend is a normal scalp, and Naveen does not want rules that block trades for little reason.

## Consequences
- One narrow exception since ADR-0120: in the last hour before gold's weekend close, a losing or flat
  gold trade is closed because of the gap risk. It has its own switch.
- Trades stay open until their stop or targets; a stale trade costs funding instead of a forced
  close. The map replay report (`tradepilot.backtest.map-replay.time-stop`) still models the old
  120 minute limit; updating it is a follow-up.
- Fewer scalps against the bigger trend, and reasons that name the three charts.
- About 4 extra lines per bigger chart in each read (small token cost).
