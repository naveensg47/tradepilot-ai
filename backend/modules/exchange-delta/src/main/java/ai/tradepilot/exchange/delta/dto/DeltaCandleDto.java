package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;

/**
 * One OHLC candle from {@code GET /v2/history/candles}.
 *
 * @param time candle open time in Unix seconds
 * @param open open price
 * @param high high price
 * @param low low price
 * @param close close price
 * @param volume volume
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaCandleDto(
    long time,
    BigDecimal open,
    BigDecimal high,
    BigDecimal low,
    BigDecimal close,
    BigDecimal volume) {}
