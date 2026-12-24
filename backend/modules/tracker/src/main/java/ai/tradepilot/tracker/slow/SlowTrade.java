package ai.tradepilot.tracker.slow;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One slow practice trade.
 *
 * <p><b>Table {@code slow_trade}</b> (Flyway V71). Why it exists: the slower rule was only tested
 * on past prices, so its results on new prices must be kept to find out whether it really works
 * before any money follows it (ADR-0130).
 *
 * @param id database id; {@code null} before it is stored
 * @param symbol instrument
 * @param direction bought or sold
 * @param openedAt when the entry candle opened
 * @param entry entry price, the open of that candle
 * @param stop stop price
 * @param target target price
 * @param dayRange the average day range the levels were measured with, in points
 * @param status open, or how it ended
 * @param closedAt end of the candle that closed it; {@code null} while open
 * @param exitPrice price it closed at; {@code null} while open
 * @param costPoints fees, slippage and funding in points; {@code null} while open
 * @param resultR result after costs as a multiple of the amount risked; {@code null} while open
 */
public record SlowTrade(
    Long id,
    String symbol,
    Direction direction,
    Instant openedAt,
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target,
    BigDecimal dayRange,
    SlowTradeStatus status,
    Instant closedAt,
    BigDecimal exitPrice,
    BigDecimal costPoints,
    BigDecimal resultR) {

  /**
   * Whether the trade is still running.
   *
   * @return {@code true} while open
   */
  public boolean isOpen() {
    return status == SlowTradeStatus.OPEN;
  }

  /**
   * Points won or lost after costs.
   *
   * @return the points, or {@code null} while the trade is open
   */
  public BigDecimal resultPoints() {
    return isOpen()
        ? null
        : exitPrice
            .subtract(entry)
            .multiply(BigDecimal.valueOf(direction.sign()))
            .subtract(costPoints);
  }
}
