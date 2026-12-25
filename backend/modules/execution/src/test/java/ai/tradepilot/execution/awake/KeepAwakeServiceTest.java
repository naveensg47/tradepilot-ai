package ai.tradepilot.execution.awake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.risk.discipline.DisciplineProfile;
import ai.tradepilot.risk.discipline.DisciplineRepository;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.TradeLedger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link KeepAwakeService}: awake unless the kill switch stopped everything. */
class KeepAwakeServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-25T03:00:00Z");
  private static final UUID OWNER = UUID.randomUUID();

  private final SleepBlocker blocker = mock(SleepBlocker.class);
  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final DisciplineRepository profiles = mock(DisciplineRepository.class);
  private final TradeLedger trades = mock(TradeLedger.class);
  private final KeepAwakeService service = service(true);

  @BeforeEach
  void setUp() {
    when(blocker.supported()).thenReturn(true);
    when(blocker.hold()).thenReturn(true);
    when(accounts.designatedOwner()).thenReturn(Optional.of(OWNER));
    when(trades.openSymbols(OWNER)).thenReturn(List.of());
    when(profiles.findAll()).thenReturn(List.of(profile(OWNER, null, null)));
  }

  @Test
  void holdsWhileTheAutopilotIsOn() {
    service.check();

    assertThat(service.state()).isEqualTo(KeepAwakeState.ON);
  }

  @Test
  void letsGoAfterAKillWithNothingOpenWhateverOtherAccountsDo() {
    when(profiles.findAll())
        .thenReturn(List.of(profile(OWNER, NOW, null), profile(UUID.randomUUID(), null, null)));

    service.check();

    assertThat(service.state()).isEqualTo(KeepAwakeState.NOT_NEEDED);
    verify(blocker).release();
  }

  @Test
  void staysAwakeAfterAKillWhileATradeIsOpenOrAResumeWaits() {
    when(profiles.findAll()).thenReturn(List.of(profile(OWNER, NOW, null)));
    when(trades.openSymbols(OWNER)).thenReturn(List.of("BTCUSD"));
    assertThat(service.autopilotOn()).isTrue();

    when(trades.openSymbols(OWNER)).thenReturn(List.of());
    when(profiles.findAll())
        .thenReturn(List.of(profile(OWNER, NOW, NOW.plus(Duration.ofHours(5)))));
    assertThat(service.autopilotOn()).isTrue();
  }

  @Test
  void aDatabaseProblemChangesNothing() {
    service.check();
    when(profiles.findAll()).thenThrow(new IllegalStateException("database down"));

    service.check();

    assertThat(service.state()).isEqualTo(KeepAwakeState.ON);
    verify(blocker, never()).release();
  }

  @Test
  void saysWhenTheMacRefusedOrThereIsNoMacOrItIsSwitchedOff() {
    when(blocker.hold()).thenReturn(false);
    service.check();
    assertThat(service.state()).isEqualTo(KeepAwakeState.FAILED);

    when(blocker.supported()).thenReturn(false);
    service.check();
    assertThat(service.state()).isEqualTo(KeepAwakeState.NOT_SUPPORTED);

    KeepAwakeService off = service(false);
    off.check();
    assertThat(off.state()).isEqualTo(KeepAwakeState.SWITCHED_OFF);
  }

  private KeepAwakeService service(boolean enabled) {
    return new KeepAwakeService(
        new KeepAwakeSettings(enabled, "none", Duration.ofSeconds(60), Duration.ofSeconds(90)),
        blocker,
        accounts,
        profiles,
        trades,
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private static DisciplineProfile profile(UUID user, Instant killedAt, Instant resumeAt) {
    return new DisciplineProfile(
        user, DisciplineSettings.defaults(), killedAt, resumeAt, DisciplineState.ACTIVE, NOW);
  }
}
