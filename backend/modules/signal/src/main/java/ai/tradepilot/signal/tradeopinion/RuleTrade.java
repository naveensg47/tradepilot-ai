package ai.tradepilot.signal.tradeopinion;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One running trade that a fixed rule took, as the AI is shown it (ADR-0175). Prices are the real
 * market's: a testnet trade's prices are moved back by the gap stored at its entry (ADR-0113).
 *
 * @param id trade id
 * @param decisionId the decision behind it
 * @param symbol instrument
 * @param direction buy or sell
 * @param tradeType scalp, intraday or swing, or {@code null}
 * @param openedAt when it was filled
 * @param entry entry price
 * @param stop the stop it started with
 * @param target its take-profit
 */
public record RuleTrade(
    long id,
    long decisionId,
    String symbol,
    Direction direction,
    String tradeType,
    Instant openedAt,
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target) {}
