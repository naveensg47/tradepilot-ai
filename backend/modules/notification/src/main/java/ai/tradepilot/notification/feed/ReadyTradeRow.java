package ai.tradepilot.notification.feed;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One ready trade (table {@code ready_trade}): armed by the AI, entered when the trigger trades.
 *
 * @param id row id, the "armed" cursor
 * @param symbol instrument
 * @param direction {@code LONG} or {@code SHORT}
 * @param triggerPrice price that fires it
 * @param stopPrice stop-loss
 * @param target1 first target
 * @param target3 final target
 * @param expiresAt it is dropped if the trigger has not traded by then
 * @param closedAt when it fired (or ended), the "fired" cursor; {@code null} while waiting
 * @param strategy the strategy behind it in plain words (ADR-0129), or {@code null}
 * @param reason the AI's reason, or {@code null}
 * @param notTaken why it was not entered although its price came (ADR-0134), or {@code null}
 */
public record ReadyTradeRow(
    long id,
    String symbol,
    String direction,
    BigDecimal triggerPrice,
    BigDecimal stopPrice,
    BigDecimal target1,
    BigDecimal target3,
    Instant expiresAt,
    Instant closedAt,
    String strategy,
    String reason,
    String notTaken) {}
