package ai.tradepilot.exchange.delta;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.DerivativesStats;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import tools.jackson.databind.json.JsonMapper;

/** Contract test for the real market's funding and open interest: public ticker, no signature. */
class DeltaRealMarketStatsTest {

  @RegisterExtension
  static final WireMockExtension DELTA =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  private DeltaRealMarketStats source;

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
        new DeltaRealMarketStats(
            properties,
            JsonMapper.builder().build(),
            Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC));
  }

  @Test
  void statsComeFromThePublicTicker() {
    DELTA.stubFor(
        get("/v2/tickers/XAUTUSD")
            .willReturn(
                okJson(
                    """
                    {"success":true,"result":{"symbol":"XAUTUSD","close":2650.5,"mark_price":"2650.7",
                     "timestamp":1725865012000000,"funding_rate":"0.0125","oi_contracts":"18000",
                     "oi_value_usd":"4771260","oi_change_usd_6h":"-120000.5"}}
                    """)));

    DerivativesStats stats = source.stats("XAUTUSD");

    assertThat(stats.fundingRatePct()).isEqualByComparingTo("0.0125");
    assertThat(stats.openInterestContracts()).isEqualByComparingTo("18000");
    assertThat(stats.openInterestUsd()).isEqualByComparingTo("4771260");
    assertThat(stats.openInterestChangeUsd6h()).isEqualByComparingTo("-120000.5");
    assertThat(stats.timestamp()).isEqualTo(Instant.ofEpochSecond(1725865012L));
    DELTA.verify(getRequestedFor(urlPathEqualTo("/v2/tickers/XAUTUSD")).withoutHeader("signature"));
  }

  @Test
  void missingFieldsStayUnknown() {
    DELTA.stubFor(
        get("/v2/tickers/BTCUSD")
            .willReturn(
                okJson("{\"success\":true,\"result\":{\"symbol\":\"BTCUSD\",\"close\":1}}")));

    DerivativesStats stats = source.stats("BTCUSD");

    assertThat(stats.symbol()).isEqualTo("BTCUSD");
    assertThat(stats.fundingRatePct()).isNull();
    assertThat(stats.openInterestUsd()).isNull();
  }

  @Test
  void aStrangeSymbolIsRefusedBeforeAnyCall() {
    assertThatThrownBy(() -> source.stats("../orders"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
