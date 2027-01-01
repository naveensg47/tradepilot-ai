package ai.tradepilot.backtest.research.league;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.engine.SimulatedTrade.Exit;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.workshop.PlayedTrade;
import ai.tradepilot.workshop.StrategyCard;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Cards and trades of {@link DeltaLeague}. */
class DeltaLeagueTest {

  @Test
  void aCardKeepsTheNameAndEveryRule() {
    AdoptedStrategy strategy = strategy("fab5eb8bf21e5786", null, null);
    StrategyCard card = DeltaCards.card(List.of(strategy));
    assertThat(card.id()).isEqualTo("fab5eb8bf21e5786");
    assertThat(card.name()).isEqualTo(StrategyNickname.of(strategy));
    assertThat(DeltaCards.parts(card)).containsExactly(strategy);
  }

  @Test
  void aPlaybookIsOneMemberWithBothParts() {
    StrategyCard card =
        DeltaCards.card(
            List.of(
                strategy("a", PlaybookRegime.TRENDING, "book"),
                strategy("b", PlaybookRegime.RANGING, "book")));
    assertThat(card.id()).isEqualTo("book");
    assertThat(card.entry()).contains("While trending: ", "While sideways: ");
    assertThat(DeltaCards.parts(card))
        .extracting(AdoptedStrategy::regime)
        .containsExactly(PlaybookRegime.TRENDING, PlaybookRegime.RANGING);
  }

  @Test
  void oneTradeAtATimeAndARunningOneDoesNotCountYet() {
    List<PlayedTrade> trades =
        DeltaLeague.oneAtATime(
            List.of(
                trade(300, 400, Exit.TARGET),
                trade(100, 200, Exit.STOP),
                trade(150, 250, Exit.TARGET),
                trade(500, 600, Exit.END_OF_DATA)));
    assertThat(trades)
        .extracting(PlayedTrade::openedAt)
        .containsExactly(Instant.ofEpochSecond(100), Instant.ofEpochSecond(300));
    assertThat(trades).extracting(PlayedTrade::ended).containsExactly("STOP", "TARGET");
  }

  private static SimulatedTrade trade(long from, long to, Exit why) {
    return new SimulatedTrade(1, from, to, 100, 101, 0.5, why, 0.1);
  }

  private static AdoptedStrategy strategy(String id, PlaybookRegime regime, String playbook) {
    return new AdoptedStrategy(
        0,
        "BTCUSD",
        TradingStyle.SWING,
        SetupFamily.BREAKOUT,
        Timeframe.H1,
        Map.of("lookback", 20, "trend", 200),
        new BigDecimal("500"),
        new BigDecimal("1250.5"),
        BigDecimal.ONE,
        48,
        id,
        Instant.EPOCH,
        regime,
        regime != null,
        playbook);
  }
}
