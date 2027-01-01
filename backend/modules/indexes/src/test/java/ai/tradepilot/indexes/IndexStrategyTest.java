package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.workshop.StrategyCard;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Cards of {@link IndexStrategy}: what is stored must come back as the same rules. */
class IndexStrategyTest {

  @Test
  void everyKindOfEntrySurvivesItsCard() {
    for (PaperType type : PaperType.values()) {
      for (CandleInterval candle : CandleInterval.values()) {
        for (IndexSetup setup : IndexSetup.fitting(type, candle)) {
          for (Map<String, Integer> params : setup.grid(candle)) {
            IndexStrategy strategy =
                new IndexStrategy(
                    "SENSEX", type, candle, setup, params, IndexPlay.SELL_SPREAD, 1.5, 0, 30);
            StrategyCard card = strategy.card();
            assertThat(IndexStrategy.of(card)).isEqualTo(strategy);
            assertThat(card.entry()).doesNotContain("%d", "%s", "null").endsWith(".");
            assertThat(card.exit()).startsWith("Sells a spread").endsWith(".");
          }
        }
      }
    }
  }

  @Test
  void builtInRulesKeepTheNamesTheirTradesCarry() {
    for (PaperType type : PaperType.values()) {
      StrategyCard card = IndexStrategy.builtIn("NIFTY50", type).card();
      assertThat(card.name()).isEqualTo(type.strategy());
      assertThat(IndexStrategy.of(card)).isEqualTo(IndexStrategy.builtIn("NIFTY50", type));
    }
  }
}
