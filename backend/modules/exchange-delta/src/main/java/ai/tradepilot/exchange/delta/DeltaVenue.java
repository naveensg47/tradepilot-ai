package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import java.net.URI;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Which Delta account the adapter calls now, and that account's addresses (ADR-0109). Asks {@link
 * ExchangeVenueSource} each time, so a switch in the app is used by the next call; without one
 * (some tests, research-only contexts) it stays on the testnet.
 */
@Component
public class DeltaVenue {

  private final ObjectProvider<ExchangeVenueSource> source;
  private final DeltaProperties testnet;
  private final DeltaLiveProperties live;

  /**
   * @param source the stored choice, when the execution module is present
   * @param testnet testnet REST settings
   * @param live real-account settings
   */
  public DeltaVenue(
      ObjectProvider<ExchangeVenueSource> source,
      DeltaProperties testnet,
      DeltaLiveProperties live) {
    this.source = source;
    this.testnet = testnet;
    this.live = live;
  }

  /** The account in use now; the testnet when nothing decides. */
  public ExchangeVenue current() {
    ExchangeVenueSource s = source.getIfAvailable();
    ExchangeVenue venue = s == null ? null : s.current();
    return venue == null ? ExchangeVenue.TESTNET : venue;
  }

  /**
   * The REST host of one account.
   *
   * @param venue the account
   * @return its base URL
   */
  public URI baseUrl(ExchangeVenue venue) {
    return venue == ExchangeVenue.LIVE ? live.baseUrl() : testnet.baseUrl();
  }

  /**
   * Whether an account's REST host is a test exchange. Read from the host name, not the choice, so
   * a testnet setting that points at a real host is still treated as real money.
   *
   * @param venue the account
   * @return {@code true} for a Delta test host
   */
  public boolean isTestHost(ExchangeVenue venue) {
    String host = baseUrl(venue).getHost();
    return host != null && host.contains("testnet");
  }
}
