package ai.tradepilot.notification;

import ai.tradepilot.signal.mylevels.UserLevel;
import ai.tradepilot.signal.mylevels.UserLevelReachedEvent;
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
 * Sends a Telegram alert when price reaches a level the trader drew on the chart (ADR-0111), when
 * the trader has the alert switched on. Only the exchange owner's levels reach the price watcher,
 * so this goes to the one alert account (ADR-0084).
 */
@Component
public class UserLevelAlert {

  private static final Logger log = LoggerFactory.getLogger(UserLevelAlert.class);

  private final AlertService alerts;
  private final AlertSettings settings;

  /**
   * @param alerts delivers the alert, honouring the trader's switches and sleep mode
   * @param settings instrument names
   */
  public UserLevelAlert(AlertService alerts, AlertSettings settings) {
    this.alerts = alerts;
    this.settings = settings;
  }

  /**
   * Sends the alert on its own thread; a failure is logged, never thrown.
   *
   * @param event the touch
   */
  @Async
  @EventListener
  public void onReached(UserLevelReachedEvent event) {
    try {
      AlertService.Outcome outcome =
          alerts.deliver(new Alert(AlertType.LEVEL_REACHED, text(event)));
      log.info("Level alert {} {}: {}", event.level().symbol(), event.level().price(), outcome);
    } catch (RuntimeException e) {
      log.warn("Level alert not sent: {}", e.getMessage());
    }
  }

  /** The message, for example "📍 Gold reached your level 2,650.5 (rising) · last week's high". */
  String text(UserLevelReachedEvent event) {
    UserLevel l = event.level();
    StringBuilder text =
        new StringBuilder("📍 ")
            .append(settings.nameOf(l.symbol()))
            .append(" reached your level ")
            .append(price(l.price()))
            .append(event.fromBelow() ? " (rising)" : " (falling)");
    if (l.note() != null) {
      text.append(" · ").append(l.note());
    }
    text.append("\nPrice now ")
        .append(price(BigDecimal.valueOf(event.price())))
        .append(". The AI sees this level in its next read.");
    return text.toString();
  }

  /** A price with thousands separators and at most two decimals. */
  private static String price(BigDecimal value) {
    return new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ENGLISH))
        .format(value);
  }
}
