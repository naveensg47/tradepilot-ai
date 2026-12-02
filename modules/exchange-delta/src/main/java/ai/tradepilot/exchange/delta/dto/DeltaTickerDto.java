package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * Subset of Delta's ticker object.
 *
 * @param symbol product symbol
 * @param close last traded price
 * @param markPrice mark price
 * @param volume 24h volume
 * @param timestamp exchange timestamp (unit varies, normalised by the mapper)
 * @param quotes best bid and ask
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaTickerDto(
    String symbol,
    BigDecimal close,
    @JsonProperty("mark_price") BigDecimal markPrice,
    BigDecimal volume,
    String timestamp,
    Quotes quotes) {

  /**
   * Top of book.
   *
   * @param bestBid best bid price
   * @param bestAsk best ask price
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Quotes(
      @JsonProperty("best_bid") BigDecimal bestBid, @JsonProperty("best_ask") BigDecimal bestAsk) {}
}
