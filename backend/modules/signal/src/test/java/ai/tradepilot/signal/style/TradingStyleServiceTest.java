package ai.tradepilot.signal.style;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.marketdata.MarketDataProperties;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/** Unit tests for choosing each instrument's trading style (ADR-0029). */
class TradingStyleServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-10T05:00:00Z");
  private static final UUID USER = UUID.randomUUID();

  private final InMemoryRepository repository = new InMemoryRepository();
  private final TradingStyleService service =
      new TradingStyleService(
          repository,
          new MarketDataProperties(
              true,
              List.of("BTCUSD", "XAUTUSD"),
              List.of("5m", "15m", "1h", "4h"),
              90,
              Duration.ofSeconds(15),
              2),
          TradingStyleSettings.defaultSettings(),
          AdoptedStrategies.none(),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void everyInstrumentStartsOnScalpWithItsPointTarget() {
    assertThat(service.styleOf("BTCUSD")).isEqualTo(TradingStyle.SCALP);
    assertThat(service.current("BTCUSD")).isEqualTo(Timeframe.M5);
    assertThat(service.profileOf("BTCUSD").targetPointsOf("BTCUSD")).isEqualByComparingTo("200");
    assertThat(service.profileOf("XAUTUSD").targetPointsOf("XAUTUSD")).isEqualByComparingTo("10");
    assertThat(service.all()).allMatch(StyleChoice::isDefault);
  }

  @Test
  void aChoiceAppliesToThatInstrumentOnlyAndSetsTheCandleSize() {
    StyleChoice chosen = service.choose("XAUTUSD", TradingStyle.SWING, USER);

    assertThat(chosen.changedAt()).isEqualTo(NOW);
    assertThat(service.current("XAUTUSD")).isEqualTo(Timeframe.H1);
    assertThat(service.profileOf("XAUTUSD").targetPointsOf("XAUTUSD")).isNull();
    assertThat(service.current("BTCUSD")).isEqualTo(Timeframe.M5);
  }

  @Test
  void anAdoptedStrategyForTheCurrentStyleSetsTheCandleSize() {
    AdoptedStrategy fifteen = adopted(TradingStyle.SCALP, Timeframe.M15);
    var withAdoption =
        service((symbol, style) ->
            symbol.equals("BTCUSD") && style == TradingStyle.SCALP
                ? Optional.of(fifteen)
                : Optional.empty());

    assertThat(withAdoption.adoptedFor("BTCUSD")).contains(StrategyInForce.single(fifteen));
    assertThat(withAdoption.current("BTCUSD")).isEqualTo(Timeframe.M15);
    assertThat(withAdoption.current("XAUTUSD")).isEqualTo(Timeframe.M5);
  }

  @Test
  void anAdoptedStrategyOnCandlesThatAreNotStoredIsIgnored() {
    var withAdoption =
        service((symbol, style) -> Optional.of(adopted(TradingStyle.SCALP, Timeframe.D1)));

    assertThat(withAdoption.adoptedFor("BTCUSD")).isEmpty();
    assertThat(withAdoption.current("BTCUSD")).isEqualTo(Timeframe.M5);
  }

  @Test
  void rejectsUnknownInstrumentsAndStylesWhoseCandlesAreNotStored() {
    assertThatThrownBy(() -> service.choose("ETHUSD", TradingStyle.SCALP, USER))
        .isInstanceOf(IllegalArgumentException.class);
    var noFiveMinute =
        new TradingStyleService(
            repository,
            new MarketDataProperties(
                true, List.of("BTCUSD"), List.of("15m", "1h"), 90, Duration.ofSeconds(15), 2),
            TradingStyleSettings.defaultSettings(),
            AdoptedStrategies.none(),
            Clock.fixed(NOW, ZoneOffset.UTC));
    assertThatThrownBy(() -> noFiveMinute.choose("BTCUSD", TradingStyle.SCALP, USER))
        .hasMessageContaining("not stored");
  }

  @Test
  void configuredProfilesReplaceOnlyTheirOwnStyle() {
    StyleProfile wider =
        new StyleProfile(
            "5m",
            3,
            new BigDecimal("1.5"),
            new BigDecimal("0.2"),
            new BigDecimal("0.75"),
            new BigDecimal("2.5"),
            Map.of("BTCUSD", new BigDecimal("300")));
    var settings =
        new TradingStyleSettings(
            TradingStyle.INTRADAY,
            Map.of("BTCUSD", TradingStyle.SCALP),
            Map.of(TradingStyle.SCALP, wider));

    assertThat(settings.profile(TradingStyle.SCALP).targetPointsOf("BTCUSD"))
        .isEqualByComparingTo("300");
    assertThat(settings.profile(TradingStyle.SWING).timeframe()).isEqualTo("1h");
    assertThat(settings.defaultOf("BTCUSD")).isEqualTo(TradingStyle.SCALP);
    assertThat(settings.defaultOf("XAUTUSD")).isEqualTo(TradingStyle.INTRADAY);
  }

  @Test
  void aProfileMayNotAcceptLessRewardThanRisk() {
    assertThatThrownBy(() ->
            new StyleProfile(
                "5m",
                3,
                new BigDecimal("0.8"),
                new BigDecimal("0.2"),
                new BigDecimal("0.75"),
                new BigDecimal("2.5"),
                Map.of()))
        .hasMessageContaining("at least 1");
  }

  @Test
  void parsesStyleNamesIgnoringCase() {
    assertThat(TradingStyle.parse(" intraday ")).isEqualTo(TradingStyle.INTRADAY);
    assertThatThrownBy(() -> TradingStyle.parse("yolo")).hasMessageContaining("SCALP");
  }

  /** Map-backed repository for unit tests. */
  private static final class InMemoryRepository implements TradingStyleRepository {
    private final Map<String, StyleChoice> rows = new HashMap<>();

    @Override
    public Map<String, StyleChoice> findAll() {
      return Map.copyOf(rows);
    }

    @Override
    public void save(String symbol, TradingStyle style, UUID changedBy, Instant at) {
      rows.put(symbol, new StyleChoice(symbol, style, at));
    }
  }

  /** A service whose adoptions come from a function of instrument and style. */
  private TradingStyleService service(
      BiFunction<String, TradingStyle, Optional<AdoptedStrategy>> adoptions) {
    return new TradingStyleService(
        repository,
        new MarketDataProperties(
            true,
            List.of("BTCUSD", "XAUTUSD"),
            List.of("5m", "15m", "1h", "4h"),
            90,
            Duration.ofSeconds(15),
            2),
        TradingStyleSettings.defaultSettings(),
        new AdoptedStrategies() {
          @Override
          public Optional<AdoptedStrategy> active(UUID userId, String symbol, TradingStyle style) {
            return Optional.empty();
          }

          @Override
          public List<AdoptedStrategy> active(UUID userId) {
            return List.of();
          }

          @Override
          public Optional<StrategyInForce> forSignals(String symbol, TradingStyle style) {
            return adoptions.apply(symbol, style).map(StrategyInForce::single);
          }
        },
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  /** An adopted BTC strategy on a candle size. */
  private static AdoptedStrategy adopted(TradingStyle style, Timeframe timeframe) {
    return new AdoptedStrategy(
        1L,
        "BTCUSD",
        style,
        SetupFamily.BREAKOUT,
        timeframe,
        Map.of("lookback", 20, "trend", 50),
        new BigDecimal("200"),
        new BigDecimal("300"),
        BigDecimal.ZERO,
        12,
        "BTCUSD-test",
        NOW);
  }
}
