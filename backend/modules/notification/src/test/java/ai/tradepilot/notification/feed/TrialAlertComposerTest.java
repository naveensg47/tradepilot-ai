package ai.tradepilot.notification.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.notification.Alert;
import ai.tradepilot.notification.AlertType;
import ai.tradepilot.notification.TestSettings;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link TrialAlertComposer}: how the trial messages read (ADR-0157). */
class TrialAlertComposerTest {

  private static final UUID USER = UUID.randomUUID();
  private static final Instant ENDED = Instant.parse("2026-12-30T07:00:00Z");

  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final TrialAlertComposer composer =
      new TrialAlertComposer(TestSettings.settings(), accounts, exchange);

  /** Orders go to the testnet. */
  @BeforeEach
  void testnet() {
    when(accounts.modeOf(USER)).thenReturn(TradingMode.EXCHANGE);
    when(exchange.isTestnet()).thenReturn(true);
  }

  @Test
  void anEndedTrialNamesTheStrategyItsPracticeAndWhatItDoesNow() {
    Alert alert = composer.passed(row("BREAKOUT", 1, 3, 2, 1.52, ENDED));

    assertThat(alert.type()).isEqualTo(AlertType.STRATEGY_HEALTH);
    assertThat(alert.text())
        .isEqualTo(
            "🎓 Trial over: "
                + StrategyNickname.of(TradingStyle.SWING, "abc")
                + "\nBitcoin swing strategy (Breakout)\n\n"
                + "Practice: 2 of 3 trades won, a gain of 1.5 times the amount risked on one trade,"
                + " after costs. 1 is still running.\n"
                + "From now on it places orders on the Delta testnet by itself, while the autopilot"
                + " is on.");
  }

  @Test
  void aTrialWithoutAFinishedTradeSaysSo() {
    assertThat(composer.passed(row(null, 0, 0, 0, 0, ENDED)).text())
        .contains("Bitcoin swing strategy\n", "Practice: it found no trade.");
    assertThat(composer.passed(row(null, 2, 0, 0, 0, ENDED)).text())
        .contains("Practice: no trade has finished yet. 2 are still running.");
  }

  @Test
  void itNeverSaysTestnetWhenOrdersGoElsewhere() {
    when(exchange.isTestnet()).thenReturn(false);
    assertThat(composer.passed(row("BREAKOUT", 0, 1, 1, 0.01, ENDED)).text())
        .contains("1 of 1 trade won, about break-even", "real-money", "only when the AI agrees")
        .doesNotContain("testnet");

    when(accounts.modeOf(USER)).thenReturn(TradingMode.PAPER);
    assertThat(composer.passed(row("BREAKOUT", 0, 1, 1, 1, ENDED)).text())
        .contains("no orders are sent")
        .doesNotContain("testnet");
  }

  @Test
  void aLongerTrialSaysWhyAndThatNoOrdersArePlaced() {
    assertThat(composer.extended(row("BREAKOUT", 0, 3, 0, -2.4, null)).text())
        .startsWith("⏳ Trial goes on: ")
        .contains(
            "Practice went badly: 0 of 3 trades won, a loss of 2.4 times the amount risked",
            "places no orders",
            "Strategies page");
  }

  private static TrialRow row(
      String family, int open, int closed, int wins, double totalR, Instant endedAt) {
    return new TrialRow(
        7, USER, "BTCUSD", "SWING", "abc", family, open, closed, wins, totalR, endedAt);
  }
}
