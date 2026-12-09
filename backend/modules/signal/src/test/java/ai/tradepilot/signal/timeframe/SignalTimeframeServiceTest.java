package ai.tradepilot.signal.timeframe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.SignalSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Unit tests for choosing each instrument's signal candle size. */
class SignalTimeframeServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-09T15:00:00Z");
  private static final UUID USER = UUID.randomUUID();

  private final InMemoryRepository repository = new InMemoryRepository();
  private final SignalTimeframeService service =
      new SignalTimeframeService(
          repository,
          new MarketDataProperties(
              true,
              List.of("BTCUSD", "XAUTUSD"),
              List.of("15m", "1h", "4h"),
              90,
              Duration.ofSeconds(15),
              2),
          SignalSettings.defaults(),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void usesTheDefaultUntilSomeoneChooses() {
    assertThat(service.current("BTCUSD")).isEqualTo(Timeframe.H1);
    assertThat(service.all())
        .extracting(SignalTimeframeChoice::symbol, SignalTimeframeChoice::isDefault)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("BTCUSD", true),
            org.assertj.core.groups.Tuple.tuple("XAUTUSD", true));
  }

  @Test
  void aChoiceAppliesToThatInstrumentOnly() {
    SignalTimeframeChoice chosen = service.choose("BTCUSD", Timeframe.M15, USER);

    assertThat(chosen.changedAt()).isEqualTo(NOW);
    assertThat(service.current("BTCUSD")).isEqualTo(Timeframe.M15);
    assertThat(service.current("XAUTUSD")).isEqualTo(Timeframe.H1);
  }

  @Test
  void rejectsUnknownInstrumentsAndSizesThatAreNotChoices() {
    assertThatThrownBy(() -> service.choose("ETHUSD", Timeframe.H1, USER))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.choose("BTCUSD", Timeframe.M5, USER))
        .hasMessageContaining("15m, 1h or 4h");
  }

  @Test
  void rejectsASizeWhoseCandlesAreNotStored() {
    var hourlyOnly =
        new SignalTimeframeService(
            repository,
            new MarketDataProperties(
                true, List.of("BTCUSD"), List.of("1h"), 90, Duration.ofSeconds(15), 2),
            SignalSettings.defaults(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThatThrownBy(() -> hourlyOnly.choose("BTCUSD", Timeframe.H4, USER))
        .hasMessageContaining("not stored");
  }

  /** Map-backed repository for unit tests. */
  private static final class InMemoryRepository implements SignalTimeframeRepository {
    private final Map<String, SignalTimeframeChoice> rows = new HashMap<>();

    @Override
    public Map<String, SignalTimeframeChoice> findAll() {
      return Map.copyOf(rows);
    }

    @Override
    public void save(String symbol, Timeframe timeframe, UUID changedBy, Instant at) {
      rows.put(symbol, new SignalTimeframeChoice(symbol, timeframe, at));
    }
  }
}
