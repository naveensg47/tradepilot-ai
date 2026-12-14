package ai.tradepilot.notification.command;

import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.autopilot.LivePriceBook;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.DisciplineStatus;
import ai.tradepilot.risk.discipline.KillSummary;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes the bot's answers about the account in plain words: the {@code /status} message, the
 * exposure shown before a panic, and the summary after it. Reads only; never changes anything.
 */
@Component
public class AccountReport {

  private static final Logger log = LoggerFactory.getLogger(AccountReport.class);

  private final DisciplineEngine discipline;
  private final TradingAccountService accounts;
  private final ExchangeGateway exchange;
  private final LivePriceBook prices;
  private final AlertSettings settings;
  private final Clock clock;
  private final DateTimeFormatter time;

  /**
   * @param discipline today's state and meters
   * @param accounts practice or Delta orders, and which account trades on Delta
   * @param exchange live positions and orders
   * @param prices the latest price per instrument
   * @param settings instrument names and the trader's time zone
   * @param clock time source
   */
  public AccountReport(
      DisciplineEngine discipline,
      TradingAccountService accounts,
      ExchangeGateway exchange,
      LivePriceBook prices,
      AlertSettings settings,
      Clock clock) {
    this.discipline = discipline;
    this.accounts = accounts;
    this.exchange = exchange;
    this.prices = prices;
    this.settings = settings;
    this.clock = clock;
    this.time = DateTimeFormatter.ofPattern("HH:mm z", Locale.ENGLISH).withZone(settings.zone());
  }

  /**
   * The {@code /status} answer.
   *
   * @param userId the account
   * @return the message
   */
  public String status(UUID userId) {
    DisciplineStatus status = discipline.evaluate(userId);
    TradingMode mode = accounts.modeOf(userId);
    StringBuilder out = new StringBuilder("📊 TradePilot at ").append(at(clock.instant()));
    out.append("\nAutopilot: ").append(state(status));
    out.append("\nOrders go to: ")
        .append(mode == TradingMode.EXCHANGE ? deltaName() : "practice only (no real orders)");
    DisciplineStatus.Meters m = status.meters();
    if (m != null) {
      out.append("\nToday: ")
          .append(signedMoney(m.pnlToday()))
          .append(" · ")
          .append(m.tradesToday())
          .append(" of ")
          .append(m.maxTrades())
          .append(" trades");
    }
    out.append("\n\n").append(String.join("\n", exposure(userId)));
    out.append("\n\nSend /panic to close everything.");
    return out.toString();
  }

  /**
   * What is open on Delta right now, one line each, with points against the entry.
   *
   * @param userId the account
   * @return lines in plain words; one line saying why when nothing can be shown
   */
  public List<String> exposure(UUID userId) {
    if (!exchange.tradingConfigured()) {
      return List.of("No Delta key is set up, so nothing is open on Delta.");
    }
    Optional<UUID> owner = accounts.exchangeAccount();
    if (owner.isPresent() && !owner.get().equals(userId)) {
      return List.of("Another account trades with the Delta key.");
    }
    List<Position> positions;
    List<ExchangeOrder> orders;
    try {
      positions = exchange.getPositions().stream().filter(Position::isOpen).toList();
      orders = exchange.getOpenOrders();
    } catch (RuntimeException e) {
      log.warn("Phone status could not read Delta: {}", e.getMessage());
      return List.of("⚠️ Could not reach Delta just now, so open trades are unknown.");
    }
    List<String> lines = new ArrayList<>();
    if (positions.isEmpty()) {
      lines.add("Open on " + deltaName() + ": nothing.");
    } else {
      lines.add("Open on " + deltaName() + ":");
      positions.forEach(p -> lines.add("• " + position(p)));
    }
    if (!orders.isEmpty()) {
      lines.add(orders.size() + " order(s) waiting on Delta (entries, stops, targets).");
    }
    return lines;
  }

  /**
   * The message after the panic button: what was closed and cancelled, and any problem.
   *
   * @param summary the kill switch's summary
   * @return the message
   */
  public String afterPanic(KillSummary summary) {
    StringBuilder out =
        new StringBuilder("🛑 Everything stopped at ").append(at(summary.killedAt())).append('.');
    out.append("\nClosed: ")
        .append(
            summary.closedPositions().isEmpty()
                ? "nothing was open"
                : String.join(", ", summary.closedPositions()));
    out.append("\nCancelled: ")
        .append(
            summary.cancelledOrders().isEmpty()
                ? "no waiting orders"
                : summary.cancelledOrders().size() + " order(s)");
    if (!summary.failures().isEmpty()) {
      out.append("\n⚠️ Not everything worked. Check Delta now:");
      summary.failures().forEach(f -> out.append("\n• ").append(f));
    }
    out.append("\n").append(summary.resumeInfo());
    return out.toString();
  }

  /** One position, for example "Gold long 3 contracts from 2650.5, now +4.5 pts". */
  private String position(Position p) {
    boolean longSide = p.size() > 0;
    StringBuilder line =
        new StringBuilder(settings.nameOf(p.symbol()))
            .append(longSide ? " long " : " short ")
            .append(Math.abs(p.size()))
            .append(" contracts from ")
            .append(price(p.entryPrice()));
    Optional<BigDecimal> now = prices.price(p.symbol());
    if (now.isPresent() && p.entryPrice() != null) {
      BigDecimal points = now.get().subtract(p.entryPrice());
      if (!longSide) {
        points = points.negate();
      }
      line.append(", now ")
          .append(points.signum() < 0 ? "" : "+")
          .append(price(points))
          .append(" pts");
    }
    return line.toString();
  }

  /** The discipline state in plain words. */
  private String state(DisciplineStatus status) {
    DisciplineState s = status.state();
    return switch (s) {
      case ACTIVE -> "✅ on, looking for trades";
      case KILLED ->
          "🛑 stopped by the kill switch"
              + (status.resumeAt() == null ? "" : ", restarts at " + at(status.resumeAt()));
      case LOCKED_FOR_DAY -> "⛔ done for today (daily limit reached)";
      case COOLDOWN ->
          "⏸ short break after losses"
              + (status.until() == null ? "" : " until " + at(status.until()));
      case BLACKOUT ->
          "⏸ waiting out big news" + (status.until() == null ? "" : " until " + at(status.until()));
      case PAUSED -> "⏸ paused, live prices are late";
    };
  }

  /** "Delta testnet" or "Delta (real money)". */
  private String deltaName() {
    return exchange.isTestnet() ? "Delta testnet" : "Delta (real money)";
  }

  /** A time in the trader's zone, for example {@code 14:30 IST}. */
  private String at(Instant instant) {
    return time.format(instant);
  }

  /** A price without trailing zeros. */
  private static String price(BigDecimal value) {
    return value == null ? "–" : value.stripTrailingZeros().toPlainString();
  }

  /** Signed dollars, for example {@code +$12.40} or {@code -$3.10}. */
  private static String signedMoney(BigDecimal value) {
    if (value == null) {
      return "$0.00";
    }
    return (value.signum() < 0 ? "-$" : "+$")
        + value.abs().setScale(2, RoundingMode.HALF_UP).toPlainString();
  }
}
