package ai.tradepilot.risk.discipline;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.risk.quality.SetupQuality;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * A trade about to be sent, as the gate needs to see it.
 *
 * @param symbol instrument
 * @param direction long or short
 * @param checklistScore the signal's checklist score; {@code null} when it has none (fails the
 *     minimum-score rule)
 * @param candleCloseTime close of the candle the decision was made on (decision freshness)
 * @param requestedRiskPct risk the plan was sized for, in percent of equity
 * @param quality the setup's grade and its share of the per-trade risk (ADR-0064); {@link
 *     SetupQuality#UNGRADED} (usual size, grade UNGRADED) when not graded
 * @param fixedRule whether a fixed rule made the trade, not the AI (ADR-0130): it has no signal
 *     score, so the minimum score does not apply; every other check does
 * @param style scalp, intraday or swing, for sizing by recent results (ADR-0138); {@code null} when
 *     the trade has no type
 * @param newsTrade whether the trade is made on big news on purpose (ADR-0168): the pause around
 *     that news does not apply to it; every other check does
 */
public record PreTradeRequest(
    String symbol,
    Direction direction,
    Integer checklistScore,
    Instant candleCloseTime,
    BigDecimal requestedRiskPct,
    SetupQuality quality,
    boolean fixedRule,
    TradingStyle style,
    boolean newsTrade) {

  /** Requires every field but the score; an absent quality means full size. */
  public PreTradeRequest {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(candleCloseTime, "candleCloseTime");
    Objects.requireNonNull(requestedRiskPct, "requestedRiskPct");
    quality = quality == null ? SetupQuality.UNGRADED : quality;
  }

  /**
   * A request for a trade that is not made on news.
   *
   * @param symbol instrument
   * @param direction long or short
   * @param checklistScore the signal's checklist score, or {@code null}
   * @param candleCloseTime close of the candle the decision was made on
   * @param requestedRiskPct risk the plan was sized for, in percent of equity
   * @param quality the setup's grade, or {@code null}
   * @param fixedRule whether a fixed rule made the trade, not the AI
   * @param style scalp, intraday or swing, or {@code null}
   */
  public PreTradeRequest(
      String symbol,
      Direction direction,
      Integer checklistScore,
      Instant candleCloseTime,
      BigDecimal requestedRiskPct,
      SetupQuality quality,
      boolean fixedRule,
      TradingStyle style) {
    this(
        symbol,
        direction,
        checklistScore,
        candleCloseTime,
        requestedRiskPct,
        quality,
        fixedRule,
        style,
        false);
  }

  /**
   * A request without a trade type, as before ADR-0138.
   *
   * @param symbol instrument
   * @param direction long or short
   * @param checklistScore the signal's checklist score, or {@code null}
   * @param candleCloseTime close of the candle the decision was made on
   * @param requestedRiskPct risk the plan was sized for, in percent of equity
   * @param quality the setup's grade, or {@code null}
   * @param fixedRule whether a fixed rule made the trade, not the AI
   */
  public PreTradeRequest(
      String symbol,
      Direction direction,
      Integer checklistScore,
      Instant candleCloseTime,
      BigDecimal requestedRiskPct,
      SetupQuality quality,
      boolean fixedRule) {
    this(
        symbol,
        direction,
        checklistScore,
        candleCloseTime,
        requestedRiskPct,
        quality,
        fixedRule,
        null);
  }

  /**
   * A request for a trade the AI made or agreed to.
   *
   * @param symbol instrument
   * @param direction long or short
   * @param checklistScore the signal's checklist score, or {@code null}
   * @param candleCloseTime close of the candle the decision was made on
   * @param requestedRiskPct risk the plan was sized for, in percent of equity
   * @param quality the setup's grade, or {@code null}
   */
  public PreTradeRequest(
      String symbol,
      Direction direction,
      Integer checklistScore,
      Instant candleCloseTime,
      BigDecimal requestedRiskPct,
      SetupQuality quality) {
    this(symbol, direction, checklistScore, candleCloseTime, requestedRiskPct, quality, false);
  }

  /**
   * A request that is not graded (full size), as before ADR-0064.
   *
   * @param symbol instrument
   * @param direction long or short
   * @param checklistScore the signal's checklist score, or {@code null}
   * @param candleCloseTime close of the candle the decision was made on
   * @param requestedRiskPct risk the plan was sized for, in percent of equity
   */
  public PreTradeRequest(
      String symbol,
      Direction direction,
      Integer checklistScore,
      Instant candleCloseTime,
      BigDecimal requestedRiskPct) {
    this(symbol, direction, checklistScore, candleCloseTime, requestedRiskPct, null);
  }
}
