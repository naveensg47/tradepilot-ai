# ADR-0041: Smarter exits: bank a second part at target 2 and lock the stop in profit

**Status:** Accepted (2026-12-11; extends ADR-0026, the trade manager)

## Context
Since ADR-0037 and ADR-0039 every trade carries the AI's own TP1, TP2 and TP3. The trade manager
(ADR-0026) only used TP1: half off, stop to break-even, then a 2 ATR trailing stop toward TP3, the
take-profit placed on Delta. TP2 was ignored. On a fast gold move the price could reach TP2, turn,
and take the rest of the trade back to break-even: the points between TP1 and TP2 were given away.
Naveen asked for exits that bank part at TP1, move the stop to break-even, then trail toward TP2
and TP3.

## Decision
1. The manager now knows **target 2** (`trade_management.target2_price`, Flyway V25), read from the
   signal and moved to the exchange's price like target 1 (ADR-0034). A target 2 that is not past
   target 1 is ignored, so such a trade keeps the old plan.
2. When the price reaches target 2 after target 1:
   - **Bank a second part**: `target2-fraction` (0.5) of the contracts still open, rounded down,
     at market, reduce-only, client id `tm2-<trade>`. At least one contract always stays for
     target 3. A lost answer is looked up like the first partial (`PARTIAL2`).
   - **Lock the stop in profit**: the tighter of target 1 and 1 ATR behind the best price, if it
     keeps the usual safe gap from the price; otherwise target 1.
   - Stage **SECURED**.
3. After that, the stop trails **1 ATR** (`secured-trail-atr-multiple`) behind the best price at
   each candle close, instead of 2. It only ever tightens, so it never goes back below target 1.
   Target 3 stays on Delta as the take-profit.
4. Adopted strategies (ADR-0031) keep their tested fixed exits: no target 2.
5. A stop-loss fill in SECURED is reported as a trailing stop. The Trades API shows `target2` and
   `target2HitAt` in the plan.

## Alternatives
- **Move the stop to target 1 at target 2 without banking**: simpler, but a one-way move back to
  TP1 then still pays only TP1 on the whole rest. Banking turns part of TP2 into realised profit.
- **Three equal thirds at TP1/TP2/TP3 as separate exchange orders**: needs three take-profit
  orders per trade on Delta and editing them as the plan moves; more orders to reconcile and the
  manager already closes parts at market reliably.
- **Trail tighter from target 1**: a 1 ATR trail right after TP1 gets stopped out by normal noise
  before TP2. Tightening only after TP2, once more is banked, fits how the move has proven itself.

## Consequences
- More of each winning move is kept; a trade that reaches TP2 can no longer finish below TP1 on
  the part still open (except for slippage on a gap).
- Small trades: with 2 contracts, TP1 takes one and TP2 only locks the stop (one stays for TP3).
- Backtests and the strategy search still replay the ADR-0026 plan; adding the TP2 stage there is
  a follow-up.
