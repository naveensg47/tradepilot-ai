package ai.tradepilot.context.impact;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Tests the measured effect of results above and below the forecast, read from the real file. */
class NewsSurpriseServiceTest {

  private final NewsSurpriseService surprises = new NewsSurpriseService();

  @Test
  void readsBothSidesForBothMarkets() {
    assertThat(surprises.of("Non-Farm Employment Change")).hasSize(4);
    assertThat(surprises.of(" core cpi m/m ")).hasSize(4);
  }

  @Test
  void saysWhichWayPricesUsuallyWent() {
    assertThat(usual("Non-Farm Employment Change", "XAUTUSD", SurpriseEffect.Side.ABOVE))
        .isEqualTo(SurpriseEffect.Usual.DOWN);
    assertThat(usual("Non-Farm Employment Change", "XAUTUSD", SurpriseEffect.Side.BELOW))
        .isEqualTo(SurpriseEffect.Usual.UP);
    assertThat(usual("Core CPI m/m", "XAUTUSD", SurpriseEffect.Side.ABOVE))
        .as("29 of 62 is no direction")
        .isEqualTo(SurpriseEffect.Usual.UNCLEAR);
  }

  @Test
  void theLineNamesTheMarketsOwnNumbers() {
    assertThat(surprises.line("Core CPI m/m", "BTCUSD"))
        .contains("above forecast: higher after 15 min in 8 of 31")
        .contains("below forecast: higher after 15 min in 22 of 29");
  }

  @Test
  void otherNumbersOfTheSameReleaseAreNotGuessed() {
    assertThat(surprises.of("Unemployment Rate")).isEmpty();
    assertThat(surprises.line("CPI y/y", "BTCUSD")).isEmpty();
  }

  /** The usual way of one market on one side. */
  private SurpriseEffect.Usual usual(String title, String symbol, SurpriseEffect.Side side) {
    return surprises.of(title).stream()
        .filter(e -> e.symbol().equals(symbol) && e.side() == side)
        .findFirst()
        .orElseThrow()
        .usual();
  }
}
