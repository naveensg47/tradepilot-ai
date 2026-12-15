package ai.tradepilot.backtest.research.health;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Instant;

/**
 * One health check of one adopted strategy (ADR-0067).
 *
 * @param id row id; zero before it is stored
 * @param adoptedStrategyId the adoption checked
 * @param symbol instrument
 * @param style trading style
 * @param checkedAt when
 * @param status how it is doing
 * @param action what was done
 * @param report numbers and words
 * @param replacementId the adoption that replaced it, or {@code null}
 * @param searchId the focused search run to look for a replacement, or {@code null}
 */
public record StrategyHealth(
    long id,
    long adoptedStrategyId,
    String symbol,
    TradingStyle style,
    Instant checkedAt,
    HealthStatus status,
    HealthAction action,
    HealthReport report,
    Long replacementId,
    Long searchId) {}
