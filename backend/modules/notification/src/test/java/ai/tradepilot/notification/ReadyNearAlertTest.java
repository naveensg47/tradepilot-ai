package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.notification.command.CommandAccount;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeNearEvent;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The heads-up near a waiting trade (ADR-0152): its words, and when it is left out. */
class ReadyNearAlertTest {

  private static final Instant AT = Instant.parse("2026-12-27T09:00:00Z");
  private static final UUID USER = UUID.randomUUID();

  private final AlertService alerts = mock(AlertService.class);
  private final CommandAccount account = mock(CommandAccount.class);
  private final DisciplineEngine discipline = mock(DisciplineEngine.class, RETURNS_DEEP_STUBS);
  private final ReadyNearAlert alert =
      new ReadyNearAlert(alerts, TestSettings.settings(), account, discipline);

  @Test
  void saysWhichTradeHowFarAndWhatHappensNext() {
    assertThat(alert.text(near()))
        .isEqualTo(
            """
            👀 Gold is near a waiting trade: Sell at 3,650.5
            Price now 3,647.2, 3.3 points away
            Stop 3,657 · Target 1 3,641
            If the price gets there, the app checks the trade once more before entering.\
            """);
  }

  @ParameterizedTest
  @EnumSource(
      value = DisciplineState.class,
      names = {"KILLED", "LOCKED_FOR_DAY"})
  void nothingIsSentWhenNoTradeWouldBeTaken(DisciplineState state) {
    when(account.resolve()).thenReturn(Optional.of(USER));
    when(discipline.evaluate(USER).state()).thenReturn(state);

    alert.onNear(near());

    verify(alerts, never()).deliver(any());
  }

  @Test
  void itIsSentWhileTradingAndWhenTheStateIsUnknown() {
    when(account.resolve()).thenReturn(Optional.of(USER));
    when(discipline.evaluate(USER).state()).thenReturn(DisciplineState.ACTIVE);
    alert.onNear(near());
    when(account.resolve()).thenThrow(new IllegalStateException("database away"));
    alert.onNear(near());

    verify(alerts, org.mockito.Mockito.times(2)).deliver(any());
  }

  private static ReadyTradeNearEvent near() {
    ReadyTrade idea =
        new ReadyTrade(
            Direction.SHORT, SetupType.BREAKOUT, 3, 3650.5, 3657, 3641, 0, 0, 60, "test");
    ArmedTrade trade = new ArmedTrade(7L, "XAUTUSD", 1, idea, 3, 5, 3630, AT, AT.plusSeconds(3600));
    return new ReadyTradeNearEvent(trade, 3647.2, AT);
  }
}
