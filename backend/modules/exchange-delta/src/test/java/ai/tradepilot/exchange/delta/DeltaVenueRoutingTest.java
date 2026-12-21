package ai.tradepilot.exchange.delta;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.exchange.ApiKeyPair;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.common.exchange.StoredApiKeys;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.json.JsonMapper;

/**
 * The adapter calls the Delta account chosen in the app, with that account's own key (ADR-0109):
 * two WireMock servers stand in for the testnet and the real exchange.
 */
class DeltaVenueRoutingTest {

  @RegisterExtension
  static final WireMockExtension TESTNET =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @RegisterExtension
  static final WireMockExtension REAL =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  private static final String WALLET =
      """
      {"success":true,"result":[{"asset_symbol":"USD","balance":"%s"}]}
      """;
  private static final String PRODUCT =
      """
      {"success":true,"result":{"id":%d,"symbol":"BTCUSD","contract_type":"perpetual_futures",
       "tick_size":"0.5","contract_value":"0.001","state":"live","trading_status":"operational"}}
      """;

  private final AtomicReference<ExchangeVenue> chosen =
      new AtomicReference<>(ExchangeVenue.TESTNET);
  private DeltaExchangeGateway gateway;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    DeltaProperties testnet =
        new DeltaProperties(
            URI.create(TESTNET.baseUrl()),
            "demo-env-key",
            "demo-secret",
            "TradePilotAI-test",
            Duration.ofSeconds(2),
            Duration.ofSeconds(2),
            1,
            Duration.ofMillis(1),
            100,
            "mark_price");
    DeltaLiveProperties live =
        new DeltaLiveProperties(
            URI.create(REAL.baseUrl()), "", "", URI.create("wss://real.test"), List.of());
    ObjectProvider<ExchangeVenueSource> source = mock(ObjectProvider.class);
    ExchangeVenueSource venueSource = chosen::get;
    when(source.getIfAvailable()).thenReturn(venueSource);
    StoredApiKeys stored =
        venue ->
            venue == ExchangeVenue.LIVE
                ? Optional.of(new ApiKeyPair("real-saved-key", "real-secret"))
                : Optional.empty();
    ObjectProvider<StoredApiKeys> storedProvider = mock(ObjectProvider.class);
    when(storedProvider.getIfAvailable()).thenReturn(stored);
    DeltaVenue venue = new DeltaVenue(source, testnet, live);
    DeltaKeys keys = new DeltaKeys(testnet, live, storedProvider, venue);
    DeltaRestClient client =
        new DeltaRestClient(
            testnet,
            live,
            venue,
            keys,
            JsonMapper.builder().build(),
            Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC));
    gateway = new DeltaExchangeGateway(client, testnet, venue);
    TESTNET.stubFor(get("/v2/wallet/balances").willReturn(okJson(WALLET.formatted("10000"))));
    REAL.stubFor(get("/v2/wallet/balances").willReturn(okJson(WALLET.formatted("321.5"))));
    TESTNET.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT.formatted(27))));
    REAL.stubFor(get("/v2/products/BTCUSD").willReturn(okJson(PRODUCT.formatted(139))));
  }

  @Test
  void followsTheChosenAccountWithItsOwnKey() {
    assertThat(gateway.getBalance("USD")).isEqualByComparingTo("10000");
    TESTNET.verify(
        getRequestedFor(urlEqualTo("/v2/wallet/balances"))
            .withHeader("api-key", equalTo("demo-env-key")));

    chosen.set(ExchangeVenue.LIVE);

    assertThat(gateway.venue()).isEqualTo(ExchangeVenue.LIVE);
    assertThat(gateway.getBalance("USD")).isEqualByComparingTo("321.5");
    REAL.verify(
        getRequestedFor(urlEqualTo("/v2/wallet/balances"))
            .withHeader("api-key", equalTo("real-saved-key")));
  }

  @Test
  void readsTheOtherAccountWithoutSwitching() {
    assertThat(gateway.getBalance(ExchangeVenue.LIVE, "USD")).isEqualByComparingTo("321.5");
    assertThat(gateway.venue()).isEqualTo(ExchangeVenue.TESTNET);
    assertThat(gateway.tradingConfigured(ExchangeVenue.LIVE)).isTrue();
  }

  @Test
  void productIdsAreCachedPerAccount() {
    assertThat(gateway.getInstrument("BTCUSD").exchangeId()).isEqualTo(27);
    chosen.set(ExchangeVenue.LIVE);
    assertThat(gateway.getInstrument("BTCUSD").exchangeId()).isEqualTo(139);
    chosen.set(ExchangeVenue.TESTNET);
    assertThat(gateway.getInstrument("BTCUSD").exchangeId()).isEqualTo(27);
  }
}
