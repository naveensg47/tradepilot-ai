package ai.tradepilot.notification.feed;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.notification.Alert;
import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.notification.chart.ChartSettings;
import ai.tradepilot.notification.chart.TradeChart;
import ai.tradepilot.notification.chart.TradeChartRenderer;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Adds a chart picture to "trade opened" and "trade closed" alerts (ADR-0065): the stored candles
 * around the trade with its entry, stop, targets 1-3 and exit. Anything that goes wrong (no
 * candles, no fonts on a bare server) is logged and the alert goes out as text, so a picture can
 * never cost the trader an alert.
 */
@Component
public class TradeChartAttacher {

  private static final Logger log = LoggerFactory.getLogger(TradeChartAttacher.class);

  /** Candle sizes tried, smallest first, until the trade fits in {@code maxBars}. */
  private static final List<Timeframe> SIZES =
      List.of(Timeframe.M5, Timeframe.M15, Timeframe.H1, Timeframe.H4);

  private final CandleRepository candles;
  private final TradeChartRenderer renderer;
  private final ChartSettings settings;
  private final AlertSettings alerts;
  private final DateTimeFormatter time;

  /**
   * @param candles stored candles
   * @param renderer draws the picture
   * @param settings picture size and candle counts
   * @param alerts instrument names and the trader's time zone
   */
  public TradeChartAttacher(
      CandleRepository candles,
      TradeChartRenderer renderer,
      ChartSettings settings,
      AlertSettings alerts) {
    this.candles = candles;
    this.renderer = renderer;
    this.settings = settings;
    this.alerts = alerts;
    this.time =
        DateTimeFormatter.ofPattern("EEE d MMM, HH:mm z", Locale.ENGLISH).withZone(alerts.zone());
  }

  /**
   * Returns the alert with a chart when the step is a trade opening or closing and a chart can be
   * drawn; otherwise the alert as it was.
   *
   * @param step the trade step
   * @param alert the alert composed for it
   * @return the alert, with a picture when possible
   */
  public Alert attach(TradeStep step, Alert alert) {
    boolean opened = "FILLED".equals(step.type());
    boolean closed = "CLOSED".equals(step.type());
    if (!settings.enabled() || !(opened || closed)) {
      return alert;
    }
    try {
      Optional<TradeChart> chart = chart(step, closed);
      if (chart.isEmpty()) {
        log.info("No chart for trade {}: no entry, stop or candles to draw", step.tradeId());
        return alert;
      }
      byte[] png = renderer.render(chart.get(), settings.width(), settings.height());
      log.debug("Chart for trade {} drawn ({} bytes)", step.tradeId(), png.length);
      return alert.withChart(png);
    } catch (RuntimeException | Error e) {
      // A headless server without fonts throws an Error from AWT; never let it stop the alert.
      log.warn(
          "Chart for trade {} could not be drawn ({}); sending text only",
          step.tradeId(),
          e.toString());
      return alert;
    }
  }

  /** Builds what the picture shows, or empty when the facts are missing. */
  private Optional<TradeChart> chart(TradeStep s, boolean closed) {
    TradeStep.TradePlan plan = s.plan();
    if (s.entryPrice() == null || s.stopPrice() == null) {
      return Optional.empty();
    }
    Instant opened = plan != null && plan.openedAt() != null ? plan.openedAt() : s.at();
    Instant end = closed && plan != null && plan.closedAt() != null ? plan.closedAt() : s.at();
    Timeframe size = sizeFor(Duration.between(opened, end));
    Duration candle = size.duration();
    Instant from = size.floor(opened).minus(settings.before(candle));
    Instant to = size.floor(end).plus(candle.multipliedBy(closed ? 4 : 1));
    List<Candle> shown = candles.findRange(s.symbol(), size, from, to);
    if (shown.isEmpty()) {
      return Optional.empty();
    }
    if (shown.size() > settings.maxBars()) {
      shown = shown.subList(shown.size() - settings.maxBars(), shown.size());
    }
    String side = "SHORT".equals(s.direction()) ? "Sell" : "Buy";
    String title =
        alerts.nameOf(s.symbol()) + " " + side + (closed ? " · Trade closed" : " · Trade opened");
    String subtitle =
        size.code() + " candles · " + time.format(closed ? end : opened) + result(s, closed);
    return Optional.of(
        new TradeChart(
            title,
            subtitle,
            AlertComposer.reason(s).map(r -> "Why: " + r).orElse(""),
            !"SHORT".equals(s.direction()),
            shown,
            s.entryPrice(),
            s.stopPrice(),
            targets(s),
            closed ? s.exitPrice() : null,
            opened,
            closed ? end : null));
  }

  /** The smallest candle size at which the trade and the candles before it fit. */
  private Timeframe sizeFor(Duration held) {
    for (Timeframe size : SIZES) {
      long bars = held.toMillis() / size.duration().toMillis() + settings.barsBefore() + 4;
      if (bars <= settings.maxBars()) {
        return size;
      }
    }
    return SIZES.getLast();
  }

  /** Targets 1-3 from the plan, or the exchange's take-profit when the plan is unknown. */
  private static List<BigDecimal> targets(TradeStep s) {
    List<BigDecimal> out = new ArrayList<>();
    TradeStep.TradePlan p = s.plan();
    if (p != null) {
      for (BigDecimal t : new BigDecimal[] {p.target1(), p.target2(), p.target3()}) {
        if (t != null && (out.isEmpty() || t.compareTo(out.getLast()) != 0)) {
          out.add(t);
        }
      }
    }
    if (out.isEmpty() && s.takeProfitPrice() != null) {
      out.add(s.takeProfitPrice());
    }
    return out;
  }

  /** " · Result +$12.40" for a closed trade. */
  private static String result(TradeStep s, boolean closed) {
    if (!closed || s.pnl() == null) {
      return "";
    }
    BigDecimal pnl = s.pnl().setScale(2, java.math.RoundingMode.HALF_UP);
    return " · Result " + (pnl.signum() < 0 ? "-$" : "+$") + pnl.abs().toPlainString();
  }
}
