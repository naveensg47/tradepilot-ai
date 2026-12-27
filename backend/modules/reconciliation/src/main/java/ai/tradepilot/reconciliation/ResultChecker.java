package ai.tradepilot.reconciliation;

import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderFill;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeLock;
import ai.tradepilot.execution.trade.TradeRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Checks each closed trade once more against Delta's own fills and corrects a result that was
 * recorded wrong (ADR-0154). Two mistakes fixed in PR 293 had left wrong numbers behind: a market
 * taken again within a minute, and a stop that closed the rest after a part was sold at target 1. A
 * result that was only estimated, because Delta's history was late, is put right the same way.
 *
 * <p>Only a result that {@link FillAudit} proves is written, and the old one stays in the trade's
 * history. Anything else is left as recorded. It only reads from Delta; it never sends an order.
 * Each trade is checked once per start of the app, a few at a time.
 */
@Component
@ConditionalOnProperty(
    prefix = "tradepilot.trading",
    name = "check-results",
    havingValue = "true",
    matchIfMissing = true)
public class ResultChecker {

  private static final Logger log = LoggerFactory.getLogger(ResultChecker.class);

  /** Trades checked per pass, so a long history never crowds out the calls that guard trades. */
  static final int PER_PASS = 20;

  /** Delta's history can lag, so a trade is checked only this long after it closed. */
  static final Duration SETTLE = Duration.ofMinutes(5);

  /** The window read around a trade: the two clocks differ a little. */
  private static final Duration SLACK = Duration.ofMinutes(1);

  /** Smaller differences are rounding and not worth a correction. */
  private static final BigDecimal ONE_CENT = new BigDecimal("0.01");

  private final ExchangeGateway exchange;
  private final TradeRepository trades;
  private final TradeManagementRepository plans;
  private final TradingAccountService accounts;
  private final TradeLock lock;
  private final Clock clock;

  /** Trades already looked at since the app started. */
  private final Set<Long> checked = new HashSet<>();

  /**
   * @param exchange the trading venue, read only
   * @param trades trade store and audit log
   * @param plans the trade manager's state (why it closed a trade)
   * @param accounts which account trades on the exchange
   * @param lock lock shared with everything else that writes trades
   * @param clock time source
   */
  public ResultChecker(
      ExchangeGateway exchange,
      TradeRepository trades,
      TradeManagementRepository plans,
      TradingAccountService accounts,
      TradeLock lock,
      Clock clock) {
    this.exchange = exchange;
    this.trades = trades;
    this.plans = plans;
    this.accounts = accounts;
    this.lock = lock;
    this.clock = clock;
  }

  /** Scheduled entry point; never throws, so the schedule keeps running. */
  @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT5M")
  public void run() {
    try {
      check();
    } catch (RuntimeException e) {
      log.warn("Checking closed trades stopped; it goes on in a few minutes: {}", e.getMessage());
    }
  }

  /** Checks the next few closed trades of the account in use. */
  synchronized void check() {
    Optional<UUID> owner = accounts.designatedOwner();
    if (owner.isEmpty() || !exchange.tradingConfigured()) {
      return;
    }
    ExchangeVenue venue = exchange.venue();
    List<ManagedTrade> next =
        trades.closedUncorrected(owner.get(), venue, clock.instant().minus(SETTLE)).stream()
            .filter(t -> !checked.contains(t.id()))
            .limit(PER_PASS)
            .toList();
    int corrected = 0;
    for (ManagedTrade trade : next) {
      Optional<FillAudit.Finding> finding = read(trade);
      if (exchange.venue() != venue) {
        log.info("Delta account switched while checking closed trades; starting again later");
        return;
      }
      checked.add(trade.id());
      if (finding.isPresent() && correct(trade, finding.get())) {
        corrected++;
      }
    }
    if (!next.isEmpty()) {
      log.info("Checked {} closed trade(s) on Delta, corrected {}", next.size(), corrected);
    }
  }

  /**
   * Reads what Delta has on a trade and works out its result.
   *
   * @return the finding, or empty when Delta will not give the history of this trade
   * @throws ExchangeException when Delta cannot be read now; the trade is tried again later
   */
  private Optional<FillAudit.Finding> read(ManagedTrade trade) {
    Instant from = trade.createdAt().minus(SLACK);
    Instant to = trade.closedAt().plus(SLACK);
    try {
      List<OrderFill> fills = exchange.getFills(trade.symbol(), from, to);
      List<ExchangeOrder> orders = exchange.getOrderHistory(trade.symbol(), from, to);
      return Optional.of(FillAudit.audit(trade, fills, orders));
    } catch (ExchangeException e) {
      if (!ExchangeGateway.TOO_MANY_ROWS.equals(e.errorCode())) {
        throw e;
      }
      log.info("Trade {}: result not checked: {}", trade.id(), e.getMessage());
      return Optional.empty();
    }
  }

  /**
   * Writes a proven result that differs from the recorded one.
   *
   * @return whether the trade was corrected
   */
  private boolean correct(ManagedTrade trade, FillAudit.Finding found) {
    if (!found.proven()) {
      log.info("Trade {}: result left as recorded, {}", trade.id(), found.problem());
      return false;
    }
    if (found.pnl().subtract(trade.pnl()).abs().compareTo(ONE_CENT) < 0) {
      log.debug("Trade {}: result agrees with Delta's fills", trade.id());
      return false;
    }
    ExitReason reason =
        TradeReconciler.managedReason(
            plans.find(trade.id()), TradeReconciler.reasonOf(found.lastExit()));
    Instant now = clock.instant();
    String old = TradeReconciler.money(trade.pnl());
    String detail =
        "%s, from Delta's own fills. Before: %s (%s at %s, fees %s). Now: %s at %s, fees %s."
            .formatted(
                TradeReconciler.money(found.pnl()),
                trade.pnl().toPlainString(),
                trade.exitReason(),
                plain(trade.exitPrice()),
                plain(trade.fees()),
                reason,
                plain(found.exitPrice()),
                plain(found.fees()));
    lock.run(() ->
        trades.updateWithEvent(
            trade.corrected(
                found.exitPrice(),
                found.fees(),
                found.pnl(),
                reason,
                "Result corrected from Delta's fills. It first said %s.".formatted(old),
                now),
            TradeEventType.RESULT_CORRECTED,
            detail,
            now));
    log.warn("Trade {} {}: result corrected to {}", trade.id(), trade.symbol(), detail);
    return true;
  }

  /** A number without an exponent, or a dash. */
  private static String plain(BigDecimal value) {
    return value == null ? "-" : value.toPlainString();
  }
}
