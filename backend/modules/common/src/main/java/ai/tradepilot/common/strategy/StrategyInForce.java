package ai.tradepilot.common.strategy;

import ai.tradepilot.common.domain.Timeframe;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What the live signal pipeline trades for one instrument and style (ADR-0032): either one adopted
 * strategy for every calm market, or a regime playbook with one strategy per kind of market.
 *
 * <p>All parts of a playbook use the same candle size, so the pipeline still runs on one candle
 * size per instrument; the regime at that candle close picks the part.
 *
 * @param parts one strategy without a regime, or the playbook's parts (one per regime slot)
 */
public record StrategyInForce(List<AdoptedStrategy> parts) {

  /** Rejects an empty set, mixed sets and parts with different candle sizes. */
  public StrategyInForce {
    Objects.requireNonNull(parts, "parts");
    if (parts.isEmpty()) {
      throw new IllegalArgumentException("A strategy in force needs at least one part");
    }
    parts = List.copyOf(parts);
    AdoptedStrategy first = parts.getFirst();
    for (AdoptedStrategy p : parts) {
      if (p.timeframe() != first.timeframe()
          || !Objects.equals(p.playbookId(), first.playbookId())) {
        throw new IllegalArgumentException("Parts must share one playbook and one candle size");
      }
    }
    if (!first.isPlaybookPart() && parts.size() > 1) {
      throw new IllegalArgumentException("Only a playbook has more than one part");
    }
  }

  /**
   * One strategy for every calm market.
   *
   * @param strategy the adopted strategy
   * @return the set
   */
  public static StrategyInForce single(AdoptedStrategy strategy) {
    return new StrategyInForce(List.of(strategy));
  }

  /** Returns {@code true} for a regime playbook. */
  public boolean isPlaybook() {
    return parts.getFirst().isPlaybookPart();
  }

  /** The candle size every part uses. */
  public Timeframe timeframe() {
    return parts.getFirst().timeframe();
  }

  /**
   * The strategy that trades in a kind of market.
   *
   * @param regime the market's playbook slot, or {@code null} for a chaotic market
   * @return the part for that market; for a single strategy, that strategy unless the market is
   *     chaotic; empty when the playbook stands aside in that market
   */
  public Optional<AdoptedStrategy> forRegime(PlaybookRegime regime) {
    if (regime == null) {
      return Optional.empty();
    }
    if (!isPlaybook()) {
      return Optional.of(parts.getFirst());
    }
    return parts.stream().filter(p -> p.regime() == regime).findFirst();
  }
}
