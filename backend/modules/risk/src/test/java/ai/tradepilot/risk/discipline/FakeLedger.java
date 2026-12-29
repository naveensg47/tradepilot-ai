package ai.tradepilot.risk.discipline;

import ai.tradepilot.risk.results.TradeResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@link TradeLedger} for unit tests: one account, trades added by the test. */
final class FakeLedger implements TradeLedger {

  BigDecimal startEquity = new BigDecimal("10000");

  /** False while the balance is only an estimate, as right after a start. */
  boolean equityKnown = true;

  final List<ClosedTrade> closed = new ArrayList<>();
  final List<Instant> entries = new ArrayList<>();
  final List<String> open = new ArrayList<>();
  final List<OpenTrade> openTrades = new ArrayList<>();

  /** Recent results of every market, newest first (ADR-0138). */
  final List<TradeResult> results = new ArrayList<>();

  /** The newest closed trend trade (ADR-0149). */
  ClosedTrade lastTrend;

  /** Adds a closed trade with the given profit, risking 0.5%. */
  void close(String pnl, Instant at) {
    closed.add(new ClosedTrade("BTCUSD", at, new BigDecimal(pnl), new BigDecimal("0.5")));
  }

  @Override
  public BigDecimal equityAt(UUID userId, Instant at) {
    return closed.stream()
        .filter(t -> t.closedAt().isBefore(at))
        .map(ClosedTrade::pnl)
        .reduce(startEquity, BigDecimal::add);
  }

  @Override
  public boolean equityKnown(UUID userId) {
    return equityKnown;
  }

  @Override
  public BigDecimal realizedPnlSince(UUID userId, Instant since) {
    return closed.stream()
        .filter(t -> !t.closedAt().isBefore(since))
        .map(ClosedTrade::pnl)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  @Override
  public BigDecimal peakRealizedPnlSince(UUID userId, Instant since) {
    BigDecimal running = BigDecimal.ZERO;
    BigDecimal peak = BigDecimal.ZERO;
    for (ClosedTrade t :
        closed.stream()
            .filter(t -> !t.closedAt().isBefore(since))
            .sorted(Comparator.comparing(ClosedTrade::closedAt))
            .toList()) {
      running = running.add(t.pnl());
      peak = peak.max(running);
    }
    return peak;
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal lowestRealizedPnlSince(UUID userId, Instant since) {
    BigDecimal running = BigDecimal.ZERO;
    BigDecimal lowest = BigDecimal.ZERO;
    for (ClosedTrade t :
        closed.stream()
            .filter(t -> !t.closedAt().isBefore(since))
            .sorted(Comparator.comparing(ClosedTrade::closedAt))
            .toList()) {
      running = running.add(t.pnl());
      lowest = lowest.min(running);
    }
    return lowest;
  }

  @Override
  public List<BigDecimal> closedPnlsSince(UUID userId, Instant since) {
    return closed.stream()
        .filter(t -> !t.closedAt().isBefore(since))
        .sorted(Comparator.comparing(ClosedTrade::closedAt))
        .map(ClosedTrade::pnl)
        .toList();
  }

  @Override
  public int entriesSince(UUID userId, Instant since) {
    return (int) entries.stream().filter(t -> !t.isBefore(since)).count();
  }

  @Override
  public List<ClosedTrade> recentClosed(UUID userId, int limit) {
    return closed.stream()
        .sorted(Comparator.comparing(ClosedTrade::closedAt).reversed())
        .limit(limit)
        .toList();
  }

  @Override
  public Optional<ClosedTrade> lastTrendTrade(UUID userId) {
    return Optional.ofNullable(lastTrend);
  }

  @Override
  public List<String> openSymbols(UUID userId) {
    return List.copyOf(open);
  }

  @Override
  public List<OpenTrade> openTrades(UUID userId) {
    return List.copyOf(openTrades);
  }

  @Override
  public List<TradeResult> recentResults(UUID userId, String symbol, int limit) {
    return results.stream().limit(limit).toList();
  }
}
