package ai.tradepilot.exchange.delta;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** Contract test for the public candle history client: paging, empty windows, no signature. */
class DeltaHistoricalCandleSourceTest {

  @RegisterExtension
  static final WireMockExtension DELTA =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  private DeltaHistoricalCandleSource source;

  @BeforeEach
  void setUp() {
    var properties =
        new DeltaHistoryProperties(
            URI.create(DELTA.baseUrl()),
            "TradePilotAI-test",
            Duration.ofSeconds(2),
            Duration.ofSeconds(2),
            100);
    source =
        new DeltaHistoricalCandleSource(
            properties,
            JsonMapper.builder().build(),
            Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC));
  }

  @Test
  void readsAWindowPerTwoThousandCandlesAndSkipsWindowsBeforeTheListing() {
    Instant from = Instant.parse("2025-01-01T00:00:00Z");
    Instant secondPage = from.plus(Duration.ofHours(2000));
    Instant to = secondPage.plus(Duration.ofHours(2));
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/history/candles"))
            .withQueryParam("start", equalTo(Long.toString(from.getEpochSecond())))
            .willReturn(okJson("{\"success\":true,\"result\":[]}")));
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/history/candles"))
            .withQueryParam("start", equalTo(Long.toString(secondPage.getEpochSecond())))
            .willReturn(okJson(candlesJson(secondPage.plusSeconds(3600), secondPage))));

    List<Candle> candles = source.getCandles("XAUTUSD", Timeframe.H1, from, to);

    assertThat(candles)
        .extracting(Candle::openTime)
        .containsExactly(secondPage, secondPage.plusSeconds(3600));
    assertThat(candles.getFirst().symbol()).isEqualTo("XAUTUSD");
    DELTA.verify(
        2,
        getRequestedFor(urlPathEqualTo("/v2/history/candles"))
            .withQueryParam("resolution", equalTo("1h"))
            .withoutHeader("api-key"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"FUNDING:XAUTUSD", "OI:XAUTUSD"})
  void fundingAndOpenInterestAreAskedForWithTheirPrefix(String symbol) {
    Instant from = Instant.parse("2026-12-01T00:00:00Z");
    DELTA.stubFor(
        get(urlPathEqualTo("/v2/history/candles"))
            .withQueryParam("symbol", equalTo(symbol))
            .willReturn(
                okJson(
                    "{\"success\":true,\"result\":[{\"time\":"
                        + from.getEpochSecond()
                        + ",\"open\":0.005,\"high\":0.005,\"low\":0.005,\"close\":0.005,"
                        + "\"volume\":null}]}")));

    List<Candle> rates = source.getCandles(symbol, Timeframe.H1, from, from.plusSeconds(7200));

    assertThat(rates)
        .singleElement()
        .satisfies(c -> {
          assertThat(c.close()).isEqualByComparingTo("0.005");
          assertThat(c.volume()).isZero();
        });
  }

  @Test
  void namesTheSourceByHost() {
    assertThat(source.name()).isEqualTo("delta:localhost");
  }

  @Test
  void rejectsAnInvalidSymbolWithoutCallingTheExchange() {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    assertThatThrownBy(() -> source.getCandles("btc/usd", Timeframe.H1, now.minusSeconds(60), now))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** A Delta candle envelope with one candle per open time. */
  private static String candlesJson(Instant... openTimes) {
    StringBuilder json = new StringBuilder("{\"success\":true,\"result\":[");
    for (int i = 0; i < openTimes.length; i++) {
      json.append(i == 0 ? "" : ",")
          .append(
              "{\"time\":%d,\"open\":100,\"high\":110,\"low\":90,\"close\":105,\"volume\":7}"
                  .formatted(openTimes[i].getEpochSecond()));
    }
    return json.append("]}").toString();
  }
}
