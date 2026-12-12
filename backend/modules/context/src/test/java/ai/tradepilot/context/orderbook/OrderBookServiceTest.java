package ai.tradepilot.context.orderbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests of {@link OrderBookService} and {@link Liquidity}. */
class OrderBookServiceTest {

  static final Instant NOW = Instant.parse("2026-12-11T20:00:00Z");

  /** Shape of Delta's real answer, with far junk orders that must be ignored. */
  static final String BOOK =
      """
      {"success":true,"result":{"symbol":"XAUTUSD",
       "buy":[{"size":100,"price":"3704.40"},{"size":120,"price":"3703.00"},
              {"size":110,"price":"3700.00"},{"size":900,"price":"3692.60"},
              {"size":5000000,"price":"0.01"}],
       "sell":[{"size":100,"price":"3704.50"},{"size":130,"price":"3706.00"},
               {"size":140,"price":"3710.00"},{"size":1200,"price":"3716.60"},
               {"size":9000000,"price":"73495.00"}]}}
      """;

  private final OrderBookSettings settings =
      new OrderBookSettings(
          true,
          "https://api.india.delta.exchange",
          1000,
          new BigDecimal("1.0"),
          new BigDecimal("0.25"),
          2,
          new BigDecimal("3"),
          Duration.ofSeconds(20));
  private final ContextHttp http = mock(ContextHttp.class);
  private final OrderBookService service =
      new OrderBookService(http, settings, JsonMapper.builder().build());

  @Test
  void findsTheHeavierSideAndTheWallsNearThePrice() {
    Liquidity l = service.parse("XAUTUSD", BOOK.getBytes(StandardCharsets.UTF_8));

    assertThat(l.mid()).isEqualByComparingTo("3704.45");
    assertThat(l.bidsBand()).isEqualByComparingTo("1230");
    assertThat(l.asksBand()).isEqualByComparingTo("1570");
    assertThat(l.bidWalls())
        .extracting(Liquidity.Wall::price)
        .containsExactly(new BigDecimal("3692.60"));
    assertThat(l.askWalls())
        .extracting(Liquidity.Wall::price)
        .containsExactly(new BigDecimal("3716.60"));
    List<String> lines = l.lines();
    assertThat(lines.get(0))
        .startsWith("- order book (real market, within 1% of 3704.45): bids 1.2K vs asks 1.6K")
        .contains("(balanced)");
    assertThat(lines.get(1))
        .isEqualTo(
            "- biggest resting bids (possible support): 3692.6 (11.9 points away, 6.9x a normal"
                + " level)");
    assertThat(lines.get(2)).contains("3716.6 (12.2 points away");
  }

  @Test
  void readsOnceWithinTheCacheAndFailsSoft() {
    when(http.get(anyString(), anyMap())).thenReturn(BOOK.getBytes(StandardCharsets.UTF_8));

    assertThat(service.lines("XAUTUSD", NOW)).hasSize(3);
    assertThat(service.lines("XAUTUSD", NOW.plusSeconds(10))).hasSize(3);
    verify(http, times(1)).get(anyString(), anyMap());

    when(http.get(anyString(), anyMap())).thenThrow(new FeedException("HTTP 503 from delta"));
    assertThat(service.lines("XAUTUSD", NOW.plusSeconds(60))).isEmpty();
  }
}
