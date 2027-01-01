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
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
  private final KillGate gate;
  private final UnresolvedEntries unresolved;

  /**
   * @param engine records the state change
   * @param repository profiles and events
   * @param exchange the trading venue
   * @param properties reset zone
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   * @param gate shared with new entries, so none goes out mid-kill (ADR-0069)
   */
  public KillSwitch(
      DisciplineEngine engine,
      DisciplineRepository repository,
      ExchangeGateway exchange,
      DisciplineProperties properties,
      Clock clock,
      ExchangeOwner owner,
      KillGate gate) {
    this(engine, repository, exchange, properties, clock, owner, gate, UnresolvedEntries.NONE);
  }

  /**
   * @param engine records the state change
   * @param repository profiles and events
   * @param exchange the trading venue
   * @param properties reset zone
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   * @param gate shared with new entries, so none goes out mid-kill (ADR-0069)
   * @param unresolved entries sent but never confirmed, named in the summary (IR-13)
   */
  @Autowired
  public KillSwitch(
      DisciplineEngine engine,
      DisciplineRepository repository,
      ExchangeGateway exchange,
      DisciplineProperties properties,
      Clock clock,
      ExchangeOwner owner,
      KillGate gate,
      UnresolvedEntries unresolved) {
    this.unresolved = unresolved;
    this.gate = gate;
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
    gate.exclusive(() -> flatten(now, closed, cancelled, failures));
    unresolvedEntries(userId, failures);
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

  /**
   * Closes every position, cancels every order, then checks what is really left (ADR-0069). A
   * position still open at the first check (a close that did not fill, or an entry that filled
   * late) gets exactly one more reduce-only close; after a short pause the final check decides what
   * the summary may call closed or cancelled. Never a loop.
   *
   * <p>Protection stays while exposure may remain (IR-13): when a position's close was refused, or
   * positions could not be read at all, its reduce-only orders (the exchange stop and target) are
   * not cancelled. Reduce-only orders can never open or flip a position, so keeping them is safe;
   * cancelling them would leave a position that did not close without its stop. A kept order is
   * cancelled once the first check reads its symbol flat.
   */
  private void flatten(
      Instant now, List<String> closed, List<String> cancelled, List<String> failures) {
    Exposure exposure = new Exposure();
    closePositions(now, 1, closed, failures, exposure);
    List<ExchangeOrder> kept = cancelOrders(cancelled, failures, exposure);
    if (!cancelled.isEmpty()) {
      // An entry order may have filled between the two steps.
      closePositions(now, 2, closed, failures, exposure);
    }
    Snapshot first = snapshot();
    if (first.positions() != null && !first.positions().isEmpty()) {
      log.warn("Kill switch: {} position(s) still open, one more close", first.positions().size());
      closeEach(first.positions(), now, 3, closed, failures, exposure);
    }
    cancelKeptWhenClosed(kept, first, cancelled, failures);
    try {
      Thread.sleep(properties.killVerifyPause().toMillis());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      closed.clear();
      cancelled.clear();
      failures.add("Final check interrupted. Check the exchange now.");
      return;
    }
    confirm(snapshot(), closed, cancelled, failures);
  }

  /**
   * What the kill knows about exposure while it runs: symbols whose close order was refused, and
   * whether positions could be read at all. Unknown counts as exposed.
   */
  private static final class Exposure {
    private final Set<String> unclosed = new java.util.HashSet<>();
    private boolean unreadable;

    /** Whether a symbol may still hold a position the kill could not close. */
    boolean mayBeOpen(String symbol) {
      return unreadable || unclosed.contains(symbol);
    }
  }

  /**
   * Cancels the reduce-only orders kept for a symbol once the first check reads that symbol flat.
   * An accepted close is not proof of a fill, so a symbol still listed keeps its stop; the final
   * check then reports either the open position (stop kept) or the leftover order. One attempt
   * each, never a loop.
   */
  private void cancelKeptWhenClosed(
      List<ExchangeOrder> kept, Snapshot first, List<String> cancelled, List<String> failures) {
    if (first.positions() == null) {
      return;
    }
    for (ExchangeOrder o : kept) {
      if (first.positions().stream().noneMatch(p -> p.symbol().equals(o.symbol()))) {
        cancelOne(o, cancelled, failures);
      }
    }
  }

  /** Open orders and open positions as the exchange reports them; a part is null if unreadable. */
  private record Snapshot(List<ExchangeOrder> orders, List<Position> positions, String error) {}

  /** Reads orders first and positions last, so a fill during the read still shows. */
  private Snapshot snapshot() {
    List<ExchangeOrder> orders = null;
    List<Position> positions = null;
    String error = null;
    try {
      orders = exchange.getOpenOrders();
    } catch (RuntimeException e) {
      error = plain(e);
    }
    try {
      positions = exchange.getPositions().stream().filter(Position::isOpen).toList();
    } catch (RuntimeException e) {
      error = plain(e);
    }
    return new Snapshot(orders, positions, error);
  }

  /**
   * Keeps in the summary only what the final check confirms, symbol by symbol and order by order,
   * and names whatever is still open.
   */
  private static void confirm(
      Snapshot last, List<String> closed, List<String> cancelled, List<String> failures) {
    if (last.orders() == null) {
      cancelled.clear();
      failures.add("Order cancellation unverified: " + last.error());
    } else if (!last.orders().isEmpty()) {
      Set<String> stillOpen =
          last.orders().stream()
              .map(o -> "%s order %d".formatted(o.symbol(), o.exchangeOrderId()))
              .collect(Collectors.toSet());
      cancelled.removeIf(stillOpen::contains);
      // A reduce-only order guarding a position that is still open was kept on purpose (IR-13).
      Set<String> openSymbols =
          last.positions() == null
              ? Set.of()
              : last.positions().stream().map(Position::symbol).collect(Collectors.toSet());
      long others =
          last.orders().stream()
              .filter(o -> !(o.reduceOnly() && openSymbols.contains(o.symbol())))
              .count();
      if (others > 0) {
        failures.add(others + " order(s) still open on the exchange. Cancel them there now.");
      }
    }
    if (last.positions() == null) {
      closed.clear();
      failures.add("Position closure unverified: " + last.error());
      return;
    }
    for (Position p : last.positions()) {
      closed.removeIf(c -> c.startsWith(p.symbol() + " "));
      boolean guarded =
          last.orders() != null
              && last.orders().stream()
                  .anyMatch(o ->
                      o.reduceOnly()
                          && o.isStopLoss()
                          && o.symbol().equals(p.symbol())
                          && o.side() == p.closingSide()
                          && o.unfilledSize() >= Math.abs(p.size()));
      failures.add(
          describe(p)
              + " still open. Close it on the exchange now."
              + (guarded ? " Its exchange stop was left in place." : ""));
    }
  }

  /** For example "BTCUSD long 3 contracts". */
  private static String describe(Position p) {
    return "%s %s %d contracts"
        .formatted(p.symbol(), p.size() > 0 ? "long" : "short", Math.abs(p.size()));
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
  private void closePositions(
      Instant now, int pass, List<String> closed, List<String> failures, Exposure exposure) {
    List<Position> positions;
    try {
      positions = exchange.getPositions();
    } catch (RuntimeException e) {
      failures.add("Could not read positions: " + plain(e));
      if (pass == 1) {
        exposure.unreadable = true;
      }
      return;
    }
    closeEach(positions, now, pass, closed, failures, exposure);
  }

  /** Sends one reduce-only market close per open position. */
  private void closeEach(
      List<Position> positions,
      Instant now,
      int pass,
      List<String> closed,
      List<String> failures,
      Exposure exposure) {
    for (Position p : positions) {
      if (!p.isOpen()) {
        continue;
      }
      String what = describe(p);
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
        if (closed.stream().noneMatch(c -> c.startsWith(p.symbol() + " "))) {
          closed.add(what);
        }
        exposure.unclosed.remove(p.symbol());
      } catch (RuntimeException e) {
        failures.add("Could not close " + what + ": " + plain(e));
        exposure.unclosed.add(p.symbol());
      }
    }
  }

  /**
   * Cancels every open order, except reduce-only orders of a symbol that may still hold a position
   * the kill could not close (IR-13).
   *
   * @return the reduce-only orders kept for now
   */
  private List<ExchangeOrder> cancelOrders(
      List<String> cancelled, List<String> failures, Exposure exposure) {
    List<ExchangeOrder> orders;
    try {
      orders = exchange.getOpenOrders();
    } catch (RuntimeException e) {
      failures.add("Could not read open orders: " + plain(e));
      return List.of();
    }
    List<ExchangeOrder> kept = new ArrayList<>();
    for (ExchangeOrder o : orders) {
      if (o.reduceOnly() && exposure.mayBeOpen(o.symbol())) {
        log.warn(
            "Kill switch: keeping {} order {} (reduce-only) while its position may be open",
            o.symbol(),
            o.exchangeOrderId());
        kept.add(o);
        continue;
      }
      cancelOne(o, cancelled, failures);
    }
    return kept;
  }

  /** Cancels one order and records the result. */
  private void cancelOne(ExchangeOrder o, List<String> cancelled, List<String> failures) {
    String what = "%s order %d".formatted(o.symbol(), o.exchangeOrderId());
    try {
      exchange.cancelOrder(o.symbol(), o.exchangeOrderId());
      cancelled.add(what);
    } catch (RuntimeException e) {
      failures.add("Could not cancel " + what + ": " + plain(e));
    }
  }

  /**
   * Names entries sent before the kill that the exchange never confirmed (IR-13): they may still
   * fill, so the account is never called flat while one exists. If they cannot be read, that is
   * said too.
   */
  private void unresolvedEntries(UUID userId, List<String> failures) {
    try {
      for (String entry : unresolved.describe(userId)) {
        failures.add(
            "Entry %s was sent but never confirmed by the exchange. It may still fill: check the"
                    .formatted(entry)
                + " exchange.");
      }
    } catch (RuntimeException e) {
      failures.add("Could not check for unconfirmed entries: " + plain(e));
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
