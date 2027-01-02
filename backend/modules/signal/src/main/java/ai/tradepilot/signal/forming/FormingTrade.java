package ai.tradepilot.signal.forming;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A trade that starts if the running candle closes at or beyond a price.
 *
 * @param symbol instrument
 * @param name the strategy's name, as its trades carry it
 * @param rule what kind of strategy it is, or {@code null} when the name already says it
 * @param style scalp, intraday or swing
 * @param timeframe the candle that must close there, as shown on screen, for example "1h"
 * @param closesAt when that candle closes
 * @param direction buy or sell
 * @param priceNow the newest price it was worked out with
 * @param start the price that starts it
 * @param stop where it would be given up
 * @param target how far it aims
 * @param practice whether it would only practise, without an order
 */
public record FormingTrade(
    String symbol,
    String name,
    String rule,
    TradingStyle style,
    String timeframe,
    Instant closesAt,
    Direction direction,
    BigDecimal priceNow,
    BigDecimal start,
    BigDecimal stop,
    BigDecimal target,
    boolean practice) {}
