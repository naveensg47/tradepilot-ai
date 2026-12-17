package ai.tradepilot.notification;

import ai.tradepilot.analysis.gameplan.GamePlanNotes;
import ai.tradepilot.analysis.gameplan.GamePlanNotes.MarketPlan;
import ai.tradepilot.signal.gameplan.GamePlan;
import ai.tradepilot.signal.gameplan.GamePlanMadeEvent;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Sends the morning game plan to Telegram (ADR-0080) when the trader has the alert switched on.
 * Only the scheduled morning plan is sent; a plan the trader asked for in the app is already on
 * their screen. Times are shown in the trader's time zone.
 */
@Component
public class GamePlanAlert {

  private static final Logger log = LoggerFactory.getLogger(GamePlanAlert.class);

  private final AlertService alerts;
  private final AlertSettings settings;
  private final DateTimeFormatter time;

  /**
   * @param alerts delivers the alert, honouring the trader's switches and sleep mode
   * @param settings instrument names and the trader's time zone
   */
  public GamePlanAlert(AlertService alerts, AlertSettings settings) {
    this.alerts = alerts;
    this.settings = settings;
    this.time = DateTimeFormatter.ofPattern("HH:mm z", Locale.ENGLISH).withZone(settings.zone());
  }

  /**
   * Sends the morning plan on its own thread; a failure is logged, never thrown.
   *
   * @param event the plan that was made
   */
  @Async
  @EventListener
  public void onPlan(GamePlanMadeEvent event) {
    if (!event.scheduled()) {
      return;
    }
    try {
      AlertService.Outcome outcome =
          alerts.deliver(new Alert(AlertType.GAME_PLAN, text(event.plan())));
      log.info("Game plan alert: {}", outcome);
    } catch (RuntimeException e) {
      log.warn("Game plan alert not sent: {}", e.getMessage());
    }
  }

  /** The message: each market's lean, levels and plan, then today's news and opens. */
  String text(GamePlan plan) {
    StringBuilder text = new StringBuilder("🗺️ Today's game plan\n");
    GamePlanNotes notes = plan.notes();
    if (notes.written()) {
      for (MarketPlan m : notes.markets()) {
        text.append('\n')
            .append(settings.nameOf(m.symbol()))
            .append(": ")
            .append(lean(m.lean()))
            .append('\n');
        if (m.why() != null) {
          text.append(m.why()).append('\n');
        }
        if (!m.levels().isEmpty()) {
          text.append("Key prices: ")
              .append(
                  m.levels().stream()
                      .map(l -> price(l.price()) + " " + l.label())
                      .collect(Collectors.joining(" · ")))
              .append('\n');
        }
        if (m.ifUp() != null) {
          text.append("If it rises: ").append(m.ifUp()).append('\n');
        }
        if (m.ifDown() != null) {
          text.append("If it falls: ").append(m.ifDown()).append('\n');
        }
      }
      if (notes.watch() != null) {
        text.append('\n').append("Watch: ").append(notes.watch()).append('\n');
      }
    } else {
      text.append("\nThe AI could not write today's plan (")
          .append(notes.unavailable())
          .append(").\n");
    }
    text.append('\n');
    text.append(
        plan.news().isEmpty()
            ? "Big news today: none scheduled.\n"
            : "Big news today: "
                + plan.news().stream()
                    .map(n -> n.name() + " " + time.format(n.at()))
                    .collect(Collectors.joining(", "))
                + "\n");
    if (!plan.opens().isEmpty()) {
      text.append("Market opens: ")
          .append(
              plan.opens().stream()
                  .map(o -> o.name() + " " + time.format(o.at()))
                  .collect(Collectors.joining(", ")))
          .append('\n');
    }
    text.append("A plan, not a promise: the autopilot still waits for the market to confirm.");
    return text.toString();
  }

  /** The lean in plain words. */
  private static String lean(GamePlanNotes.Lean lean) {
    return switch (lean) {
      case UP -> "leaning up, looking for buys";
      case DOWN -> "leaning down, looking for sells";
      case WAIT -> "no side yet, waiting for the market to show its hand";
    };
  }

  /** A price with thousands separators and at most two decimals, for example 2,650.5. */
  private static String price(BigDecimal value) {
    return new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ENGLISH))
        .format(value);
  }
}
