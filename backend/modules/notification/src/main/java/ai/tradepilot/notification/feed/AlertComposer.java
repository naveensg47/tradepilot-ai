package ai.tradepilot.notification.feed;

import ai.tradepilot.notification.Alert;
import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.notification.AlertType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Turns feed rows into short, plain-language alerts a trader can read at a glance on a phone: what
 * happened first, then the few numbers that matter. No jargon, no ids, no secrets.
 */
@Component
public class AlertComposer {

  /**
   * The trade manager writes target hits as "Target N (price) reached at price." (TradeManager).
   * Its other partial-exit notes (contracts taken off, a refused exit) are not alerts.
   */
  private static final Pattern TARGET_HIT =
      Pattern.compile("^Target ([12]) \\(([^)]+)\\) reached at ([^\\s]+?)\\.?$");

  /** The AI's reason is cut to this many characters, so it stays one line on a phone. */
  static final int REASON_LENGTH = 160;

  /** States that stop new trades for a while; leaving one of them is worth a "trading again". */
  private static final Set<String> STOPPED = Set.of("LOCKED_FOR_DAY", "COOLDOWN", "KILLED");

  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

  private final AlertSettings settings;
  private final DateTimeFormatter time;

  /**
   * @param settings instrument names and the trader's time zone
   */
  public AlertComposer(AlertSettings settings) {
    this.settings = settings;
    this.time = DateTimeFormatter.ofPattern("HH:mm z", Locale.ENGLISH).withZone(settings.zone());
  }

  /**
   * The alert for a trade step, if it is one worth sending.
   *
   * @param step the step
   * @return the alert; empty for steps that are not alerts
   */
  public Optional<Alert> tradeStep(TradeStep step) {
    String head = name(step.symbol()) + " " + side(step.direction());
    return switch (step.type()) {
      case "FILLED" -> Optional.of(opened(step, head));
      case "PARTIAL_EXIT" -> targetHit(step, head);
      case "STOP_RESTORED" ->
          Optional.of(
              new Alert(AlertType.OUTAGE, "🛡 Stop-loss put back: " + head + "\n" + step.detail()));
      case "CLOSED" -> Optional.of(closed(step, head));
      default -> Optional.empty();
    };
  }

  /** "Trade opened" with entry, stop, final target, size and risk. */
  private Alert opened(TradeStep s, String head) {
    StringBuilder text =
        new StringBuilder("🟢 Trade opened: ")
            .append(head)
            .append(" at ")
            .append(price(s.entryPrice()))
            .append("\nStop ")
            .append(price(s.stopPrice()))
            .append(targets(s))
            .append("\nSize ")
            .append(s.filledContracts())
            .append(s.filledContracts() == 1 ? " contract" : " contracts");
    if (s.riskAmount() != null) {
      text.append(" · Risk ").append(money(s.riskAmount().abs()));
    }
    strategy(text, s.plan() == null ? null : s.plan().strategy());
    reason(s).ifPresent(r -> text.append("\nWhy: ").append(r));
    return new Alert(AlertType.TRADE_OPENED, text.toString());
  }

  /** "Target N reached", only for the trade manager's target-hit notes. */
  private Optional<Alert> targetHit(TradeStep s, String head) {
    Matcher m = TARGET_HIT.matcher(s.detail() == null ? "" : s.detail().trim());
    if (!m.matches()) {
      return Optional.empty();
    }
    String n = m.group(1);
    String text =
        "🎯 Target "
            + n
            + " reached: "
            + head
            + " at "
            + m.group(3)
            + "\nPart of the trade is banked; the rest keeps running"
            + ("1".equals(n) ? "." : " with a tighter stop.");
    return Optional.of(new Alert(AlertType.TARGET_HIT, text));
  }

  /** "Trade closed" with the result after fees and how it ended. */
  private Alert closed(TradeStep s, String head) {
    BigDecimal pnl = s.pnl();
    String icon = pnl == null || pnl.signum() == 0 ? "⚪" : pnl.signum() > 0 ? "✅" : "🔴";
    StringBuilder text =
        new StringBuilder(icon)
            .append(" Trade closed: ")
            .append(head)
            .append(", ")
            .append(howItEnded(s.exitReason()));
    if (pnl != null) {
      text.append("\nResult ").append(signedMoney(pnl)).append(" after fees");
    }
    points(s).ifPresent(p -> text.append(" (").append(p).append(" points)"));
    if (s.exitPrice() != null) {
      text.append("\nExit ").append(price(s.exitPrice()));
      if (s.entryPrice() != null) {
        text.append(" · Entry ").append(price(s.entryPrice()));
      }
    }
    strategy(text, s.plan() == null ? null : s.plan().strategy());
    return new Alert(AlertType.TRADE_CLOSED, text.toString());
  }

  /**
   * The alert for a discipline event, if it is one worth sending.
   *
   * @param step the event
   * @return the alert; empty for events that are not alerts (price pauses are reported by the
   *     outage watcher, news blackouts are routine)
   */
  public Optional<Alert> discipline(DisciplineStep step) {
    if ("KILL".equals(step.type())) {
      return Optional.of(
          new Alert(
              AlertType.DISCIPLINE,
              "🛑 Kill switch pressed. Open trades are being closed and the autopilot is stopped."
                  + "\nPress Resume in the app to trade again from the next daily reset."));
    }
    String detail = step.detail() == null || step.detail().isBlank() ? "" : step.detail().trim();
    if ("RECOVERY_MODE_ON".equals(step.type())) {
      // ADR-0110: the brake changes size, not whether trades happen.
      return Optional.of(
          new Alert(AlertType.DISCIPLINE, "🧯 Recovery mode on. " + detail + recoveryNote()));
    }
    if ("RECOVERY_MODE_OFF".equals(step.type())) {
      return Optional.of(new Alert(AlertType.DISCIPLINE, "✅ Recovery mode off. " + detail));
    }
    if (!"STATE_CHANGED".equals(step.type()) || step.reason() == null) {
      return Optional.empty();
    }
    return switch (step.reason()) {
      case "LOCKED_FOR_DAY" ->
          Optional.of(
              new Alert(
                  AlertType.DISCIPLINE,
                  "🔒 No more trades today. "
                      + detail
                      + "\nTrading starts again at the daily reset. Open trades keep their stops."));
      case "COOLDOWN" ->
          Optional.of(
              new Alert(AlertType.DISCIPLINE, "⏸ Short break after losses in a row. " + detail));
      case "ACTIVE" ->
          STOPPED.contains(step.previousState())
              ? Optional.of(
                  new Alert(AlertType.DISCIPLINE, "▶️ The autopilot can take new trades again."))
              : Optional.empty();
      default -> Optional.empty();
    };
  }

  /** The line under "Recovery mode on": what changes and what does not. */
  private static String recoveryNote() {
    return "\nThe autopilot keeps trading, only smaller. Open trades are not changed.";
  }

  /**
   * "Ready trade waiting".
   *
   * @param row the armed trade
   * @return the alert
   */
  public Alert readyArmed(ReadyTradeRow row) {
    StringBuilder text =
        new StringBuilder("⏳ Ready trade waiting: ")
            .append(side(row.direction()))
            .append(" ")
            .append(name(row.symbol()))
            .append(" if the price reaches ")
            .append(price(row.triggerPrice()))
            .append("\nStop ")
            .append(price(row.stopPrice()))
            .append(" · Target 1 ")
            .append(price(row.target1()))
            .append(" · Final ")
            .append(price(row.target3()));
    strategy(text, row.strategy());
    oneLine(row.reason()).ifPresent(r -> text.append("\nWhy: ").append(r));
    text.append("\nWaits until ").append(at(row.expiresAt()));
    return new Alert(AlertType.READY_ARMED, text.toString());
  }

  /**
   * "Ready trade fired", or "Waiting trade not taken" when its price came but the checks or the
   * AI's second look left it out (ADR-0134).
   *
   * @param row the fired trade
   * @return the alert
   */
  public Alert readyFired(ReadyTradeRow row) {
    if (row.notTaken() != null) {
      StringBuilder left =
          new StringBuilder("✋ Waiting trade not taken: ")
              .append(side(row.direction()))
              .append(" ")
              .append(name(row.symbol()))
              .append(" at ")
              .append(price(row.triggerPrice()));
      oneLine(row.notTaken()).ifPresent(r -> left.append("\nWhy: ").append(r));
      return new Alert(AlertType.READY_FIRED, left.toString());
    }
    StringBuilder text =
        new StringBuilder("⚡ Ready trade fired: ")
            .append(side(row.direction()))
            .append(" ")
            .append(name(row.symbol()))
            .append(" at the ")
            .append(price(row.triggerPrice()))
            .append(" trigger. The entry order is on its way.");
    strategy(text, row.strategy());
    return new Alert(AlertType.READY_FIRED, text.toString());
  }

  /**
   * The morning report.
   *
   * @param row the review
   * @return the alert
   */
  public Alert morningReport(ReviewRow row) {
    String report = row.report() == null ? "" : row.report().trim();
    return new Alert(
        AlertType.MORNING_REPORT,
        "☀️ Morning report for " + DAY.format(row.reviewDate()) + "\n\n" + report);
  }

  /**
   * An adopted strategy replaced, stopped, or with a better one suggested (ADR-0067).
   *
   * @param row the check
   * @return the alert
   */
  public Alert strategyHealth(StrategyHealthRow row) {
    String head =
        switch (row.action()) {
          case "REPLACED" -> "🔁 Strategy replaced";
          case "RETIRED" -> "⏸️ Strategy stopped";
          default -> "💡 Better strategy found";
        };
    String style = row.style() == null ? "" : row.style().toLowerCase(java.util.Locale.ROOT);
    StringBuilder text =
        new StringBuilder(head)
            .append(": ")
            .append(name(row.symbol()))
            .append(' ')
            .append(style)
            .append("\n\n")
            .append(row.description() == null ? "" : row.description());
    if (row.reason() != null) {
      text.append("\n").append(row.reason());
    }
    if (row.outcome() != null) {
      text.append("\n").append(row.outcome());
    }
    return new Alert(AlertType.STRATEGY_HEALTH, text.toString());
  }

  /**
   * "What I learned" from a trade that just closed (ADR-0135). It follows the "Trade closed" alert
   * and shares its switch.
   *
   * @param row the review
   * @return the alert
   */
  public Alert tradeReview(TradeReviewRow row) {
    StringBuilder text =
        new StringBuilder("📝 What I learned: ")
            .append(name(row.symbol()))
            .append(' ')
            .append(side(row.direction()));
    if (row.pnl() != null) {
      text.append(", ").append(signedMoney(row.pnl()));
    }
    text.append("\nRight: ").append(row.wentRight());
    text.append("\nWrong: ").append(row.wentWrong());
    text.append("\nNext time: ").append(row.lesson());
    return new Alert(AlertType.TRADE_CLOSED, text.toString());
  }

  /** Plain words for an exit reason. */
  private static String howItEnded(String reason) {
    if (reason == null) {
      return "closed";
    }
    return switch (reason) {
      case "STOP_LOSS" -> "stop-loss hit";
      case "TAKE_PROFIT" -> "final target reached";
      case "KILL_SWITCH" -> "closed by the kill switch";
      case "BREAK_EVEN" -> "stopped out at entry (break-even)";
      case "TRAILING_STOP" -> "closed by the trailing stop";
      case "TIME_STOP" -> "closed: Target 1 did not come in time";
      case "EARLY_EXIT" -> "closed early: the AI saw a setup the other way";
      case "WEEKEND_CLOSE" -> "closed before the weekend gap: it was losing or flat";
      case "MADE_WAY" -> "closed to make room for another trade";
      case "MANUAL" -> "closed by hand";
      default -> "closed";
    };
  }

  /** Points won or lost on the whole move, entry to exit, signed. */
  /**
   * The targets: "· Targets 2650 / 2660 / 2675" when the plan is known, else the final target on
   * the exchange.
   */
  private static String targets(TradeStep s) {
    TradeStep.TradePlan p = s.plan();
    if (p == null || p.target1() == null) {
      return " · Final target " + price(s.takeProfitPrice());
    }
    StringBuilder out = new StringBuilder(" · Targets ").append(price(p.target1()));
    if (p.target2() != null) {
      out.append(" / ").append(price(p.target2()));
    }
    if (p.target3() != null) {
      out.append(" / ").append(price(p.target3()));
    }
    return out.toString();
  }

  /**
   * The AI's reason on one line, cut to {@link #REASON_LENGTH} characters.
   *
   * @param s the trade step
   * @return the reason, or empty when the plan has none
   */
  public static Optional<String> reason(TradeStep s) {
    return s.plan() == null ? Optional.empty() : oneLine(s.plan().reason());
  }

  /** Adds the "Strategy:" line when the strategy is known (ADR-0129). */
  private static void strategy(StringBuilder text, String strategy) {
    if (strategy != null && !strategy.isBlank()) {
      text.append("\nStrategy: ").append(strategy);
    }
  }

  /** A reason on one line, cut to {@link #REASON_LENGTH} characters; empty when there is none. */
  private static Optional<String> oneLine(String reason) {
    if (reason == null || reason.isBlank()) {
      return Optional.empty();
    }
    String line = reason.replaceAll("\\s+", " ").strip();
    if (line.length() > REASON_LENGTH) {
      line = line.substring(0, REASON_LENGTH - 1).stripTrailing() + "…";
    }
    return Optional.of(line);
  }

  private static Optional<String> points(TradeStep s) {
    if (s.entryPrice() == null || s.exitPrice() == null) {
      return Optional.empty();
    }
    BigDecimal move = s.exitPrice().subtract(s.entryPrice());
    if ("SHORT".equals(s.direction())) {
      move = move.negate();
    }
    move = move.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    return Optional.of((move.signum() > 0 ? "+" : "") + move.toPlainString());
  }

  /** The friendly instrument name. */
  private String name(String symbol) {
    return settings.nameOf(symbol);
  }

  /** Buy for a long, Sell for a short. */
  private static String side(String direction) {
    return "SHORT".equals(direction) ? "Sell" : "Buy";
  }

  /** A price without trailing zeros, or a dash when unknown. */
  private static String price(BigDecimal value) {
    return value == null ? "–" : value.stripTrailingZeros().toPlainString();
  }

  /** Dollars with two decimals, for example {@code $12.40}. */
  private static String money(BigDecimal value) {
    return "$" + value.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  /** Signed dollars, for example {@code +$12.40} or {@code -$3.10}. */
  private static String signedMoney(BigDecimal value) {
    return (value.signum() < 0 ? "-" : "+") + money(value.abs());
  }

  /** A time in the trader's zone, for example {@code 14:30 IST}. */
  private String at(Instant instant) {
    return instant == null ? "–" : time.format(instant);
  }
}
