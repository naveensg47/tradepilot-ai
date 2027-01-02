package ai.tradepilot.indexes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Keeps paper trades in memory, with the rules of the real table. A replayed day (ADR-0200) uses
 * it, so its trades never reach the real record.
 */
final class MemoryPaperTrades implements PaperTradeRepository {

  /** Every trade, oldest first. */
  final List<PaperTrade> trades = new ArrayList<>();

  /** {@inheritDoc} */
  @Override
  public Optional<PaperTrade> add(PaperTrade t) {
    boolean known =
        trades.stream()
            .anyMatch(o ->
                o.market().equals(t.market())
                    && o.type() == t.type()
                    && o.signalAt().equals(t.signalAt()));
    if (known) {
      return Optional.empty();
    }
    PaperTrade stored =
        new PaperTrade(
            trades.size() + 1L,
            t.market(),
            t.type(),
            t.side(),
            t.reason(),
            t.signalAt(),
            t.openedAt(),
            t.closeBy(),
            t.units(),
            t.entryIndex(),
            t.stopIndex(),
            t.targetIndex(),
            t.legs(),
            t.maxLoss(),
            t.checkedTo(),
            t.closedAt(),
            t.exitIndex(),
            t.exitReason(),
            t.gross(),
            t.charges(),
            t.by());
    trades.add(stored);
    return Optional.of(stored);
  }

  /** {@inheritDoc} */
  @Override
  public void update(PaperTrade t) {
    trades.set((int) (t.id() - 1), t);
  }

  /** {@inheritDoc} */
  @Override
  public List<PaperTrade> open() {
    return trades.stream().filter(PaperTrade::open).toList();
  }

  /** {@inheritDoc} */
  @Override
  public List<PaperTrade> between(Instant from, Instant to) {
    return trades.stream()
        .filter(t -> !t.openedAt().isBefore(from) && t.openedAt().isBefore(to))
        .toList()
        .reversed();
  }
}
