package ai.tradepilot.risk.discipline;

import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The panic button (ADR-0014, ADR-0020): stops the autopilot and flattens the exchange account.
 *
 * <ol>
 *   <li>mark the account {@link DisciplineState#KILLED} first, so no new trade can start while the
 *       rest runs;
 *   <li>close every open position with a reduce-only market order (reduce-only can never open or
 *       flip a position);
 *   <li>cancel every open order, including untriggered stops (the positions they protected are
 *       closed by now);
 *   <li>check positions once more and close anything an order filled in the meantime.
 * </ol>
 *
 * <p>Closing before cancelling means a position is never left without its exchange stop while it is
 * still open. Every step reports failures instead of throwing, so the user always gets a summary.
 * Pressing it twice is safe: the second press finds nothing to close and keeps the kill.
 *
 * <p>Trading restarts only when the user asks to resume, and then only at the next daily reset.
 *
 * <p>Phase 2 uses the owner's testnet key for every user (ADR-0014), so the exchange part acts on
 * that one account. Paper trades followed by the tracker are measurements, not positions, and are
 * not closed.
 */
@Service
public class KillSwitch {

  private static final Logger log = LoggerFactory.getLogger(KillSwitch.class);

  private final DisciplineEngine engine;
  private final DisciplineRepository repository;
  private final ExchangeGateway exchange;
  private final DisciplineProperties properties;
  private final Clock clock;
  private final ExchangeOwner owner;

  /**
   * @param engine records the state change
   * @param repository profiles and events
   * @param exchange the trading venue
   * @param properties reset zone
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   */
  public KillSwitch(
      DisciplineEngine engine,
      DisciplineRepository repository,
      ExchangeGateway exchange,
      DisciplineProperties properties,
      Clock clock,
      ExchangeOwner owner) {
    this.owner = owner;
    this.engine = engine;
    this.repository = repository;
    this.exchange = exchange;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Presses the kill switch.
   *
   * @param userId account owner
   * @return what was closed and cancelled, and any failure
   */
  public KillSummary kill(UUID userId) {
    engine.profile(userId);
    Instant now = clock.instant();
    repository.markKilled(userId, now);
    repository.append(
        DisciplineEngine.event(
            userId, DisciplineEventType.KILL, "KILL_SWITCH", "Kill switch pressed", now));
    log.warn("KILL SWITCH pressed by user {}", userId);

    List<String> closed = new ArrayList<>();
    List<String> cancelled = new ArrayList<>();
    List<String> failures = new ArrayList<>();
    if (!owner.is(userId)) {
      if (!owner.configured() && keyConfigured()) {
        // Nobody may act on the key, so say plainly that nothing on the exchange was touched.
        failures.add(
            "No exchange owner is set, so nothing was closed or cancelled on the exchange."
                + " Close positions on the exchange yourself.");
        log.error("Kill switch by {}: no exchange owner configured, exchange untouched", userId);
      }
      engine.evaluate(userId);
      return new KillSummary(
          now,
          closed,
          cancelled,
          failures,
          "Personal trading paused. No exchange actions were attempted.");
    }
    closePositions(now, 1, closed, failures);
    cancelOrders(cancelled, failures);
    if (!cancelled.isEmpty()) {
      // An entry order may have filled between the two steps.
      closePositions(now, 2, closed, failures);
    }
    verifyExposure(closed, cancelled, failures);
    if (failures.isEmpty()) {
      // Allow a late fill to surface. Never submit another order during verification.
      try {
        Thread.sleep(500);
        verifyExposure(closed, cancelled, failures);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        closed.clear();
        cancelled.clear();
        failures.add("Final verification interrupted. Check the exchange immediately.");
      }
    }
    engine.evaluate(userId);

    log.warn(
        "Kill switch done for user {}: {} position(s) closed, {} order(s) cancelled, {} failure(s)",
        userId,
        closed.size(),
        cancelled.size(),
        failures.size());
    failures.forEach(f -> log.error("Kill switch failure: {}", f));
    return new KillSummary(
        now,
        closed,
        cancelled,
        failures,
        (failures.isEmpty()
                ? "No open orders or positions seen in two checks. "
                : "Check exchange exposure before resuming. ")
            + "Trading stays off. Ask to resume and it restarts at midnight.");
  }

  private void verifyExposure(List<String> closed, List<String> cancelled, List<String> failures) {
    // Acknowledgements alone do not establish that the account is flat.
    // Read positions last so a fill during cancellation remains visible.
    try {
      if (!exchange.getOpenOrders().isEmpty()) {
        failures.add("Orders remain open. Check the exchange immediately.");
        cancelled.clear();
      }
    } catch (RuntimeException e) {
      failures.add("Order cancellation unverified: " + plain(e));
      cancelled.clear();
    }
    try {
      if (exchange.getPositions().stream().anyMatch(Position::isOpen)) {
        failures.add("Positions remain open. Check the exchange immediately.");
        closed.clear();
      }
    } catch (RuntimeException e) {
      failures.add("Position closure unverified: " + plain(e));
      closed.clear();
    }
  }

  /**
   * Asks to trade again after a kill. It takes effect at the next daily reset, never at once.
   *
   * @param userId account owner
   * @return the status, with the resume time
   * @throws IllegalStateException when the account is not killed
   */
  public DisciplineStatus requestResume(UUID userId) {
    DisciplineProfile profile = engine.profile(userId);
    Instant now = clock.instant();
    if (!profile.isKilled(now)) {
      throw new IllegalStateException("The kill switch is not on");
    }
    Instant at = DailyReset.next(now, properties.resetZone());
    repository.setResumeAt(userId, at, now);
    repository.append(
        DisciplineEngine.event(
            userId,
            DisciplineEventType.RESUME_REQUESTED,
            "KILL_SWITCH",
            "Resume requested; trading restarts at " + at,
            now));
    log.info("User {} asked to resume after the kill switch; takes effect at {}", userId, at);
    return engine.evaluate(userId);
  }

  /** Whether an exchange key is set; an unreadable key counts as set, to warn rather than hide. */
  private boolean keyConfigured() {
    try {
      return exchange.tradingConfigured();
    } catch (RuntimeException e) {
      return true;
    }
  }

  /** Closes every open position with a reduce-only market order. */
  private void closePositions(Instant now, int pass, List<String> closed, List<String> failures) {
    List<Position> positions;
    try {
      positions = exchange.getPositions();
    } catch (RuntimeException e) {
      failures.add("Could not read positions: " + plain(e));
      return;
    }
    for (Position p : positions) {
      if (!p.isOpen()) {
        continue;
      }
      String what =
          "%s %s %d contracts"
              .formatted(p.symbol(), p.size() > 0 ? "long" : "short", Math.abs(p.size()));
      try {
        exchange.placeOrder(
            new OrderRequest(
                p.symbol(),
                p.closingSide(),
                OrderType.MARKET,
                Math.abs(p.size()),
                null,
                clientOrderId(p.symbol(), now, pass),
                null,
                null,
                true));
        if (!closed.contains(what)) {
          closed.add(what);
        }
      } catch (RuntimeException e) {
        failures.add("Could not close " + what + ": " + plain(e));
      }
    }
  }

  /** Cancels every open order. */
  private void cancelOrders(List<String> cancelled, List<String> failures) {
    List<ExchangeOrder> orders;
    try {
      orders = exchange.getOpenOrders();
    } catch (RuntimeException e) {
      failures.add("Could not read open orders: " + plain(e));
      return;
    }
    for (ExchangeOrder o : orders) {
      String what = "%s order %d".formatted(o.symbol(), o.exchangeOrderId());
      try {
        exchange.cancelOrder(o.symbol(), o.exchangeOrderId());
        cancelled.add(what);
      } catch (RuntimeException e) {
        failures.add("Could not cancel " + what + ": " + plain(e));
      }
    }
  }

  /**
   * Deterministic client order id per symbol, press and pass (at most 32 characters), so a retried
   * close is recognised instead of doubled.
   */
  static String clientOrderId(String symbol, Instant pressedAt, int pass) {
    String id = "kill" + pass + "-" + symbol + "-" + pressedAt.getEpochSecond();
    return id.length() <= OrderRequest.MAX_CLIENT_ORDER_ID_LENGTH
        ? id
        : id.substring(0, OrderRequest.MAX_CLIENT_ORDER_ID_LENGTH);
  }

  /** Explains a failure in plain words; a missing key gets a pointer to the setup guide. */
  private static String plain(RuntimeException e) {
    String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    if (message.contains("credentials are not configured")) {
      return "no exchange key is set up (see docs/setup/credentials.md)";
    }
    return message;
  }
}
