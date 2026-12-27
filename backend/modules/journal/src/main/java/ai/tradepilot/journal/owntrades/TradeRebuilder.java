package ai.tradepilot.journal.owntrades;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Turns single fills into whole trades. A trade starts when a position leaves zero and ends when it
 * is back at zero; a fill that turns a buy into a sell ends one trade and starts the next.
 */
final class TradeRebuilder {

  /** Delta writes an order or account line a moment before or after the fill it belongs to. */
  private static final Duration CLOCK_GAP = Duration.ofMillis(50);

  /** Below this balance "times your balance" says nothing. */
  private static final BigDecimal SMALLEST_BALANCE = BigDecimal.ONE;

  private static final String DOLLAR = "USD";

  private TradeRebuilder() {}

  /**
   * The rebuilt trades and what was left out.
   *
   * @param trades finished trades, by opening time
   * @param stillOpen markets whose last trade was not closed when the file ends
   * @param skipped markets that are not futures, such as a coin bought with rupees
   */
  record Result(List<OwnTrade> trades, List<String> stillOpen, List<String> skipped) {}

  /**
   * Rebuilds the trades.
   *
   * @param history the uploaded files
   * @return finished trades and what was left out
   */
  static Result rebuild(AccountHistory history) {
    Map<String, List<Position>> byContract = new HashMap<>();
    Set<String> skipped = new TreeSet<>();
    Set<String> liquidationOrders = new HashSet<>();
    for (AccountHistory.Fill fill : history.fills()) {
      if (isSpot(fill.contract())) {
        skipped.add(fill.contract());
        continue;
      }
      if (fill.liquidation()) {
        liquidationOrders.add(fill.orderId());
      }
      apply(byContract.computeIfAbsent(fill.contract(), c -> new ArrayList<>()), fill);
    }
    addAccountLines(history, byContract);
    addStops(history, byContract, liquidationOrders);

    List<OwnTrade> trades = new ArrayList<>();
    Set<String> stillOpen = new TreeSet<>();
    Balances balances = new Balances(history.entries());
    byContract.forEach((contract, positions) -> {
      for (Position position : positions) {
        if (position.isOpen()) {
          stillOpen.add(contract);
        } else {
          trades.add(position.finish(balances));
        }
      }
    });
    trades.sort(Comparator.comparing(OwnTrade::openedAt));
    return new Result(trades, List.copyOf(stillOpen), List.copyOf(skipped));
  }

  /** Delta names coin purchases like {@code BTC_INR}; futures and options have no underscore. */
  private static boolean isSpot(String contract) {
    return contract.contains("_");
  }

  /** Adds a fill to the newest position of its market, or starts a new one. */
  private static void apply(List<Position> positions, AccountHistory.Fill fill) {
    Position current = positions.isEmpty() ? null : positions.getLast();
    if (current == null || !current.isOpen()) {
      positions.add(new Position(fill));
      return;
    }
    if (current.buy == fill.buy() || fill.contracts().compareTo(current.contracts) <= 0) {
      current.add(fill);
      return;
    }
    // The fill is larger than the open position: it closes this one and opens the other side.
    BigDecimal closing = current.contracts;
    current.add(part(fill, closing));
    positions.add(new Position(part(fill, fill.contracts().subtract(closing))));
  }

  /** The same fill for only some of its contracts, with its size and fee shared out evenly. */
  private static AccountHistory.Fill part(AccountHistory.Fill fill, BigDecimal contracts) {
    BigDecimal share = contracts.divide(fill.contracts(), MathContext.DECIMAL64);
    return new AccountHistory.Fill(
        fill.at(),
        fill.contract(),
        fill.buy(),
        fill.liquidation(),
        contracts,
        fill.price(),
        fill.units().multiply(share),
        fill.fee().multiply(share),
        fill.orderId());
  }

  /** Books funding and liquidation fees on the trade they belong to. */
  private static void addAccountLines(
      AccountHistory history, Map<String, List<Position>> byContract) {
    for (AccountHistory.Entry entry : history.entries()) {
      Position position = positionAt(byContract, entry.contract(), entry.at());
      if (position == null) {
        continue;
      }
      switch (entry.type()) {
        case "funding" -> position.funding = position.funding.add(entry.amount());
        case "liquidation_fee" ->
            position.liquidationFee = position.liquidationFee.subtract(entry.amount());
        default -> {
          // Trading fees and results come from the fills.
        }
      }
    }
  }

  /**
   * Notes which trades had an order with a trigger price on the closing side. A stop that was moved
   * past the entry looks like a target in the file, so both count: only a trade without any such
   * order is called unprotected.
   */
  private static void addStops(
      AccountHistory history,
      Map<String, List<Position>> byContract,
      Set<String> liquidationOrders) {
    if (history.orders().isEmpty()) {
      return;
    }
    Instant from = history.orders().getFirst().at().minus(CLOCK_GAP);
    Instant to = history.orders().getLast().at().plus(CLOCK_GAP);
    byContract.values().stream()
        .flatMap(List::stream)
        .filter(p -> !p.openedAt.isBefore(from) && !p.lastAt.isAfter(to))
        .forEach(p -> p.stopSeen = false);
    for (AccountHistory.Order order : history.orders()) {
      if (order.stopPrice() == null || liquidationOrders.contains(order.orderId())) {
        continue;
      }
      Position position = positionAt(byContract, order.contract(), order.at());
      if (position != null && position.stopSeen != null && position.buy != order.buy()) {
        position.stopSeen = true;
        position.noteStop(order.stopPrice());
      }
    }
  }

  /** The newest trade of a market that was opened at or before a time, or {@code null}. */
  private static Position positionAt(
      Map<String, List<Position>> byContract, String contract, Instant at) {
    List<Position> positions = byContract.getOrDefault(contract, List.of());
    Instant latest = at.plus(CLOCK_GAP);
    int low = 0;
    int high = positions.size();
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (positions.get(middle).openedAt.isAfter(latest)) {
        high = middle;
      } else {
        low = middle + 1;
      }
    }
    return low == 0 ? null : positions.get(low - 1);
  }

  /** Dollar balance of the account over time. */
  private static final class Balances {
    private final List<AccountHistory.Entry> dollars;

    /** Keeps the dollar lines of the account. */
    Balances(List<AccountHistory.Entry> entries) {
      this.dollars = entries.stream().filter(e -> DOLLAR.equals(e.asset())).toList();
    }

    /** The balance just before a time, or {@code null} when unknown or next to nothing. */
    BigDecimal before(Instant at) {
      int low = 0;
      int high = dollars.size();
      while (low < high) {
        int middle = (low + high) >>> 1;
        if (dollars.get(middle).at().isBefore(at)) {
          low = middle + 1;
        } else {
          high = middle;
        }
      }
      BigDecimal balance = low == 0 ? null : dollars.get(low - 1).balance();
      return balance == null || balance.compareTo(SMALLEST_BALANCE) < 0 ? null : balance;
    }
  }

  /** A position while it is being rebuilt. */
  private static final class Position {
    private final String contract;
    private final boolean buy;
    private final Instant openedAt;
    private Instant lastAt;
    private BigDecimal contracts = BigDecimal.ZERO;
    private BigDecimal entryUnits = BigDecimal.ZERO;
    private BigDecimal entryValue = BigDecimal.ZERO;
    private BigDecimal exitUnits = BigDecimal.ZERO;
    private BigDecimal exitValue = BigDecimal.ZERO;
    private BigDecimal largestValue = BigDecimal.ZERO;
    private BigDecimal fees = BigDecimal.ZERO;
    private BigDecimal liquidationFee = BigDecimal.ZERO;
    private BigDecimal funding = BigDecimal.ZERO;
    private String lastEntryOrder;
    private boolean liquidated;
    private boolean addedWhileLosing;
    private Boolean stopSeen;
    private BigDecimal stopPrice;

    /** Opens a position with its first fill. */
    Position(AccountHistory.Fill first) {
      this.contract = first.contract();
      this.buy = first.buy();
      this.openedAt = first.at();
      this.lastEntryOrder = first.orderId();
      add(first);
    }

    /** Whether contracts are left. */
    boolean isOpen() {
      return contracts.signum() > 0;
    }

    /** Adds a fill that builds up or reduces the position. */
    void add(AccountHistory.Fill fill) {
      BigDecimal value = fill.price().multiply(fill.units());
      if (fill.buy() == buy) {
        // One order often fills in many small steps; only a new order is a decision to add.
        if (!fill.orderId().equals(lastEntryOrder) && isBehind(fill.price())) {
          addedWhileLosing = true;
        }
        lastEntryOrder = fill.orderId();
        contracts = contracts.add(fill.contracts());
        entryUnits = entryUnits.add(fill.units());
        entryValue = entryValue.add(value);
      } else {
        contracts = contracts.subtract(fill.contracts());
        exitUnits = exitUnits.add(fill.units());
        exitValue = exitValue.add(value);
      }
      largestValue = largestValue.max(entryUnits.subtract(exitUnits).multiply(fill.price()));
      fees = fees.add(fill.fee());
      liquidated |= fill.liquidation();
      lastAt = fill.at();
    }

    /**
     * Keeps a trigger price that would close at a loss; of several, the furthest from the entry.
     */
    void noteStop(BigDecimal price) {
      if (isBehind(price)
          && (stopPrice == null
              || (buy ? price.compareTo(stopPrice) < 0 : price.compareTo(stopPrice) > 0))) {
        stopPrice = price;
      }
    }

    /** Whether the position loses at this price, against its average entry. */
    private boolean isBehind(BigDecimal price) {
      int comparison = price.multiply(entryUnits).compareTo(entryValue);
      return buy ? comparison < 0 : comparison > 0;
    }

    /** The finished trade. */
    OwnTrade finish(Balances balances) {
      BigDecimal gross = buy ? exitValue.subtract(entryValue) : entryValue.subtract(exitValue);
      return new OwnTrade(
          contract,
          buy,
          openedAt,
          lastAt,
          entryValue.divide(entryUnits, MathContext.DECIMAL64),
          exitValue.divide(exitUnits, MathContext.DECIMAL64),
          largestValue,
          gross,
          fees.add(liquidationFee),
          liquidationFee,
          funding,
          liquidated,
          addedWhileLosing,
          stopSeen,
          stopPrice,
          balances.before(openedAt));
    }
  }
}
