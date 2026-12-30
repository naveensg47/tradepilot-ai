package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class QuoteWindowTest {
  @Test
  void onlyRawQuotesAdvanceTheBookAndOldConnectionsStaySeparate() {
    var test = new QuoteWindow(1, ExchangeVenue.TESTNET, Set.of("BTCUSD"));
    Instant now = Instant.ofEpochSecond(1500);
    var bid = BigDecimal.TEN;
    var ask = BigDecimal.valueOf(11);
    test.observe(new DeltaWsMessage.TopOfBook("BTCUSD", bid, ask, now), now);
    var frozen = test.snapshot();
    test.observe(new DeltaWsMessage.TopOfBook("OTHER", bid, ask, now), now);
    test.observe(new DeltaWsMessage.TopOfBook("BTCUSD", ask, ask, now.minusSeconds(1)), now);
    test.observe(new DeltaWsMessage.TopOfBook("BTCUSD", ask, ask, now.plusSeconds(1)), now);
    test.observe(new DeltaWsMessage.TopOfBook("BTCUSD", ask, ask, null), now);
    assertThat(test.snapshot()).isEqualTo(frozen);
    Instant later = now.plusSeconds(2);
    test.observe(
        new DeltaWsMessage.TickerUpdate(new Ticker("BTCUSD", bid, bid, null, ask, null, later)),
        later);
    assertThat(test.snapshot().get("BTCUSD").bid()).isNull();
    assertThat(frozen.get("BTCUSD").bid()).isEqualTo(bid);
    assertThat(frozen.get("BTCUSD").venue()).isEqualTo(ExchangeVenue.TESTNET);
    var live = new QuoteWindow(2, ExchangeVenue.LIVE, Set.of("BTCUSD"));
    assertThat(live.snapshot()).isEmpty();
  }
}
