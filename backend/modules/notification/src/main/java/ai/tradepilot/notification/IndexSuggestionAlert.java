package ai.tradepilot.notification;

import ai.tradepilot.indexes.IndexSuggestion;
import ai.tradepilot.indexes.IndexSuggestionEvent;
import ai.tradepilot.indexes.Side;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Tells the trader about a Nifty 50 or Sensex suggestion (ADR-0195): when it is made, starts and
 * ends. Every message says that it is on paper.
 */
@Component
public class IndexSuggestionAlert {

  private static final Logger log = LoggerFactory.getLogger(IndexSuggestionAlert.class);

  private final AlertService alerts;

  /**
   * @param alerts delivers the alert, honouring the trader's switches and sleep mode
   */
  public IndexSuggestionAlert(AlertService alerts) {
    this.alerts = alerts;
  }

  /**
   * Sends the alert on its own thread; a failure is logged, never thrown.
   *
   * @param event the change
   */
  @Async
  @EventListener
  public void onChange(IndexSuggestionEvent event) {
    try {
      AlertService.Outcome outcome =
          alerts.deliver(new Alert(AlertType.INDEX_SUGGESTION, text(event)));
      log.info("Index suggestion alert {}: {}", event.marketName(), outcome);
    } catch (RuntimeException e) {
      log.warn("Index suggestion alert not sent: {}", e.getMessage());
    }
  }

  /** The message in plain words. */
  String text(IndexSuggestionEvent event) {
    IndexSuggestion s = event.suggestion();
    String trade = (s.side() == Side.BUY ? "Buy " : "Sell ") + event.marketName();
    String body =
        switch (s.state()) {
          case WAITING ->
              "💡 %s at the next market open.\nStop %s points away, target %s points away."
                  .formatted(trade, number(s.stopPoints()), number(s.targetPoints()));
          case RUNNING ->
              "▶️ %s started at %s.\nStop %s, target %s."
                  .formatted(trade, number(s.entry()), number(s.stop()), number(s.target()));
          case TARGET ->
              "✅ %s reached its target at %s.\nResult after costs: %s points."
                  .formatted(trade, number(s.exit()), signed(s.netPoints()));
          case STOPPED ->
              "🛑 %s hit its stop at %s.\nResult after costs: %s points."
                  .formatted(trade, number(s.exit()), signed(s.netPoints()));
        };
    return body + "\nOn paper only, no order is placed.";
  }

  /** A number with its sign. */
  private static String signed(BigDecimal value) {
    return (value.signum() > 0 ? "+" : "") + number(value);
  }

  /** A number with thousands separators and no decimals, precise enough for an index. */
  private static String number(BigDecimal value) {
    return new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.ENGLISH))
        .format(value);
  }
}
