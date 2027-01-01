package ai.tradepilot.indexes;

import java.util.Optional;

/** Which strategies the trader picked for the paper trades (ADR-0201). */
public interface AdoptedIndexStrategies {

  /** Nothing picked: the built-in rules trade everywhere. */
  AdoptedIndexStrategies NONE = (market, type) -> Optional.empty();

  /**
   * A picked strategy.
   *
   * @param by its id and name, noted on every trade
   * @param strategy its rules
   */
  record Adopted(PaperTrade.By by, IndexStrategy strategy) {}

  /**
   * The strategy in use in one place.
   *
   * @param market key of the index
   * @param type trade type
   * @return the strategy, or empty when the built-in rule trades
   */
  Optional<Adopted> inUse(String market, PaperType type);
}
