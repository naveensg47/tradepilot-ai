package ai.tradepilot.notification.chart;

import ai.tradepilot.common.domain.Candle;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Everything one trade picture shows (ADR-0065): candles, the plan's levels and where the trade
 * went in and out.
 *
 * @param title top line, for example {@code Gold Buy · Trade opened}
 * @param subtitle second line, for example the candle size and the time
 * @param footer bottom line, the AI's reason; may be empty
 * @param longTrade {@code true} for a buy
 * @param candles candles to draw, oldest first
 * @param entry entry price
 * @param stop stop-loss price
 * @param targets targets 1-3 that are known, in order
 * @param exit exit price, or {@code null} while the trade is open
 * @param openedAt entry time, or {@code null} when unknown
 * @param closedAt exit time, or {@code null} while open
 */
public record TradeChart(
    String title,
    String subtitle,
    String footer,
    boolean longTrade,
    List<Candle> candles,
    BigDecimal entry,
    BigDecimal stop,
    List<BigDecimal> targets,
    BigDecimal exit,
    Instant openedAt,
    Instant closedAt) {

  /** Requires the text, the candles, the entry and the stop; copies the lists. */
  public TradeChart {
    Objects.requireNonNull(title, "title");
    subtitle = subtitle == null ? "" : subtitle;
    footer = footer == null ? "" : footer;
    candles = List.copyOf(candles);
    Objects.requireNonNull(entry, "entry");
    Objects.requireNonNull(stop, "stop");
    targets = targets == null ? List.of() : List.copyOf(targets);
  }
}
