package ai.tradepilot.api.signals;

import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.style.StyleChoice;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * The trading styles on offer and each instrument's choice (ADR-0029), with today's AI spending.
 *
 * @param styles every style and its rules
 * @param instruments one row per followed instrument
 * @param aiDollarsPerDay the daily AI spending cap in US dollars
 * @param aiSpentToday spent so far today (UTC day)
 * @param aiCostPerCall average cost of one AI call
 */
public record StylesView(
    List<Style> styles,
    List<Row> instruments,
    BigDecimal aiDollarsPerDay,
    BigDecimal aiSpentToday,
    BigDecimal aiCostPerCall) {

  /**
   * One style.
   *
   * @param name {@code SCALP}, {@code INTRADAY} or {@code SWING}
   * @param timeframe candle size its signals use
   * @param minRewardToRisk smallest reward-to-risk it accepts
   * @param minConviction lowest AI conviction it accepts
   */
  public record Style(
      String name, String timeframe, BigDecimal minRewardToRisk, int minConviction) {}

  /**
   * One instrument.
   *
   * @param symbol instrument symbol
   * @param style its style
   * @param timeframe the style's candle size
   * @param targetPoints first target in price points with this style, or {@code null} for R targets
   * @param scalpTargetPoints the Scalp point target of this instrument, shown on the Scalp option
   * @param scalpsOff why this market takes no scalps (ADR-0193), or {@code null} when it does
   * @param chosen {@code false} while the default applies
   * @param changedAt when it was chosen; {@code null} for the default
   */
  public record Row(
      String symbol,
      String style,
      String timeframe,
      BigDecimal targetPoints,
      BigDecimal scalpTargetPoints,
      String scalpsOff,
      boolean chosen,
      Instant changedAt) {}

  /**
   * Builds the view.
   *
   * @param settings style presets
   * @param rows every instrument's current choice
   * @param types the trade types each market takes
   * @param budget today's AI spending
   * @return the view
   */
  static StylesView of(
      TradingStyleSettings settings,
      List<StyleChoice> rows,
      TradeTypeSettings types,
      AiBudgetStatus budget) {
    return new StylesView(
        Arrays.stream(TradingStyle.values())
            .map(s -> {
              StyleProfile p = settings.profile(s);
              return new Style(s.name(), p.timeframe(), p.minRewardToRisk(), p.minConviction());
            })
            .toList(),
        rows.stream()
            .map(r -> {
              StyleProfile p = settings.profile(r.style());
              return new Row(
                  r.symbol(),
                  r.style().name(),
                  p.timeframe(),
                  p.targetPointsOf(r.symbol()),
                  settings.profile(TradingStyle.SCALP).targetPointsOf(r.symbol()),
                  types.closedReason(r.symbol(), TradingStyle.SCALP).orElse(null),
                  !r.isDefault(),
                  r.changedAt());
            })
            .toList(),
        budget.limitDollars(),
        budget.spentDollars(),
        budget.costPerCall());
  }
}
