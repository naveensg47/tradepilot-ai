package ai.tradepilot.backtest.tradefilm;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What the film needs to know about a trade.
 *
 * @param id trade id
 * @param decisionId the decision it came from
 * @param symbol instrument
 * @param planId the waiting plan it came from, or {@code null}
 * @param openedAt when the entry filled, or {@code null}
 * @param closedAt when it ended, or {@code null} while it runs
 * @param priceShift testnet price minus real-market price (ADR-0113); zero when there is none
 */
public record FilmedTrade(
    long id,
    long decisionId,
    String symbol,
    Long planId,
    Instant openedAt,
    Instant closedAt,
    BigDecimal priceShift) {}
