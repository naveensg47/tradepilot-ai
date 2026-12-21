package ai.tradepilot.execution.autopilot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.exchange.ExchangeAuthException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueChangedEvent;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

/** Switching between the Delta testnet and the real account (ADR-0109). */
class ExchangeVenueServiceTest {

  private static final UUID OWNER = UUID.randomUUID();
  private static final UUID OTHER = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-12-21T03:00:00Z");

  private final MemoryAccounts accounts = new MemoryAccounts();
  private final TradeRepository trades = mock(TradeRepository.class);
  private final ExchangeGateway gateway = mock(ExchangeGateway.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private ExchangeVenueService service;

  @BeforeEach
  void setUp() {
    when(gateway.tradingConfigured(any(ExchangeVenue.class))).thenReturn(true);
    when(gateway.getBalance(ExchangeVenue.LIVE, "USD")).thenReturn(new BigDecimal("250.5"));
    when(trades.findLive()).thenReturn(List.of());
    service = service(true);
  }

  private ExchangeVenueService service(boolean liveEnabled) {
    TradingProperties defaults = TradingProperties.defaults();
    TradingProperties props =
        new TradingProperties(
            liveEnabled,
            defaults.settlementAsset(),
            defaults.confirmAfter(),
            defaults.giveUpAfter(),
            defaults.equityCacheFor(),
            defaults.requireExchangeStop(),
            defaults.alignToExchangePrice(),
            defaults.maxPriceGapPct(),
            defaults.balanceFallbackFor(),
            defaults.marginUse(),
            defaults.entryLockWait());
    ObjectProvider<ExchangeGateway> provider = providerOf(gateway);
    return new ExchangeVenueService(
        accounts,
        trades,
        provider,
        props,
        ExchangeOwner.of(OWNER),
        events,
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @SuppressWarnings("unchecked")
  private static ObjectProvider<ExchangeGateway> providerOf(ExchangeGateway gateway) {
    ObjectProvider<ExchangeGateway> provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(gateway);
    return provider;
  }

  @Test
  void startsOnTheTestnet() {
    assertThat(service.current()).isEqualTo(ExchangeVenue.TESTNET);
  }

  @Test
  void switchesToTheRealAccountAndAnnouncesIt() {
    ExchangeVenueService.Switched result = service.switchTo(OWNER, ExchangeVenue.LIVE);

    assertThat(result.status().venue()).isEqualTo(ExchangeVenue.LIVE);
    assertThat(result.balance()).isEqualByComparingTo("250.5");
    assertThat(accounts.venue).isEqualTo(ExchangeVenue.LIVE);
    assertThat(service.current()).isEqualTo(ExchangeVenue.LIVE);
    verify(events)
        .publishEvent(
            new ExchangeVenueChangedEvent(ExchangeVenue.TESTNET, ExchangeVenue.LIVE, NOW));
  }

  @Test
  void waitsForOpenTrades() {
    when(trades.findLive()).thenReturn(List.of(mock(ManagedTrade.class)));

    assertThatThrownBy(() -> service.switchTo(OWNER, ExchangeVenue.LIVE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("1 autopilot trade is still open");
    assertThat(service.current()).isEqualTo(ExchangeVenue.TESTNET);
  }

  @Test
  void onlyTheOwnerMaySwitch() {
    assertThatThrownBy(() -> service.switchTo(OTHER, ExchangeVenue.LIVE))
        .hasMessageContaining("designated exchange owner");
  }

  @Test
  void needsARealAccountKey() {
    when(gateway.tradingConfigured(ExchangeVenue.LIVE)).thenReturn(false);

    assertThatThrownBy(() -> service.switchTo(OWNER, ExchangeVenue.LIVE))
        .hasMessageContaining("Add your real Delta API key first");
  }

  @Test
  void refusedRealKeyBlocksTheSwitch() {
    when(gateway.getBalance(ExchangeVenue.LIVE, "USD"))
        .thenThrow(new ExchangeAuthException("401", "invalid_api_key"));

    assertThatThrownBy(() -> service.switchTo(OWNER, ExchangeVenue.LIVE))
        .hasMessageContaining("Delta refused the real-account key");
    assertThat(accounts.venue).isEqualTo(ExchangeVenue.TESTNET);
    verify(events, never()).publishEvent(any(Object.class));
  }

  @Test
  void serverCanForbidRealMoney() {
    ExchangeVenueService locked = service(false);

    assertThatThrownBy(() -> locked.switchTo(OWNER, ExchangeVenue.LIVE))
        .hasMessageContaining("Real money is switched off on this server");
    assertThat(locked.status(OWNER).blocker()).contains("Real money is switched off");
  }

  @Test
  void switchingBackToTheTestnetNeedsNoRealKey() {
    service.switchTo(OWNER, ExchangeVenue.LIVE);
    when(gateway.tradingConfigured(ExchangeVenue.LIVE)).thenReturn(false);
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD")).thenReturn(BigDecimal.TEN);

    service.switchTo(OWNER, ExchangeVenue.TESTNET);

    assertThat(service.current()).isEqualTo(ExchangeVenue.TESTNET);
  }

  /** In-memory choice store. */
  private static final class MemoryAccounts implements TradingAccountRepository {
    ExchangeVenue venue = ExchangeVenue.TESTNET;

    @Override
    public TradingMode modeOf(UUID userId) {
      return TradingMode.PAPER;
    }

    @Override
    public Optional<UUID> exchangeAccount() {
      return Optional.empty();
    }

    @Override
    public void setMode(UUID userId, TradingMode mode, Instant at) {}

    @Override
    public ExchangeVenue venueOf(UUID userId) {
      return venue;
    }

    @Override
    public void setVenue(UUID userId, ExchangeVenue venue, Instant at) {
      this.venue = venue;
    }
  }
}
