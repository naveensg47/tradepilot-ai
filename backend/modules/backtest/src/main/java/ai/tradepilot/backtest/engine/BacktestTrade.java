package ai.tradepilot.backtest.engine;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One simulated trade, from signal to final exit.
 *
 * @param direction long or short
 * @param signalAt close of the candle that produced the idea
 * @param openedAt when the entry filled
 * @param entry entry price
 * @param contracts contracts bought or sold
 * @param stop initial stop-loss
 * @param target1 target 1 (partial exit and break-even)
 * @param takeProfit final target on the exchange (target 3)
 * @param riskPct risk taken, percent of the balance at entry
 * @param riskAmount money lost if the initial stop is hit, before fees
 * @param target1At when target 1 was reached, or {@code null}
 * @param closedAt when the last contract was closed
 * @param exitPrice average exit price over all exits
 * @param exitReason why the last part closed
 * @param fees all fees, entry and exits
 * @param pnl result after fees
 * @param rMultiple {@code pnl / riskAmount}
 */
public record BacktestTrade(
    Direction direction,
    Instant signalAt,
    Instant openedAt,
    BigDecimal entry,
    long contracts,
    BigDecimal stop,
    BigDecimal target1,
    BigDecimal takeProfit,
    BigDecimal riskPct,
    BigDecimal riskAmount,
    Instant target1At,
    Instant closedAt,
    BigDecimal exitPrice,
    BacktestExitReason exitReason,
    BigDecimal fees,
    BigDecimal pnl,
    BigDecimal rMultiple) {}
