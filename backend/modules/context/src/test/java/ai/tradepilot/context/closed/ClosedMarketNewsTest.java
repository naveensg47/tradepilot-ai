package ai.tradepilot.context.closed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.stories.NewsStories;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests when a likely opening is named and when it is not. */
class ClosedMarketNewsTest {

  private static final Instant CLOSE = Instant.parse("2027-01-01T10:00:00Z");
  private static final Instant OPEN = Instant.parse("2027-01-04T03:45:00Z");
  private static final ClosedMarket NIFTY =
      new ClosedMarket("NIFTY50", "Nifty 50", CLOSE, OPEN, new ClosedMarket.Follows(0.3, 41, 50));

  private final WorldPrices prices = mock(WorldPrices.class);
  private final NewsStories stories = mock(NewsStories.class);

  @BeforeEach
  void setUp() {
    when(prices.since(any(), any())).thenReturn(Optional.empty());
    when(stories.since(any(), anyInt())).thenReturn(List.of());
  }

  @Test
  void namesTheSideWhileUsFuturesTrade() {
    Instant monday = Instant.parse("2027-01-04T03:00:00Z");
    futures(-2, monday);

    ClosedMarketNews.Shut shut = at(monday, NIFTY).of(List.of("NIFTY50")).shut().getFirst();

    assertThat(shut.opening().side()).isEqualTo(ClosedMarketNews.Side.LOWER);
    assertThat(shut.opening().percent()).isEqualTo(-0.6);
    assertThat(shut.opening().right()).isEqualTo(41);
    assertThat(shut.clearerAt()).isNull();
  }

  @Test
  void aSmallMoveNamesNoSide() {
    Instant monday = Instant.parse("2027-01-04T03:00:00Z");
    futures(0.5, monday);

    assertThat(at(monday, NIFTY).of(List.of("NIFTY50")).shut().getFirst().opening().side())
        .isEqualTo(ClosedMarketNews.Side.UNCLEAR);
  }

  @Test
  void atTheWeekendItSaysWhenAnAnswerIsPossible() {
    Instant saturday = Instant.parse("2027-01-02T20:00:00Z");
    futures(-1, Instant.parse("2027-01-01T22:00:00Z"));

    ClosedMarketNews.View view = at(saturday, NIFTY).of(List.of("NIFTY50"));
    ClosedMarketNews.Shut shut = view.shut().getFirst();

    assertThat(shut.opening()).as("Friday's price does not know Saturday's news").isNull();
    assertThat(shut.clearerAt()).as("Sunday 18:00 New York").isEqualTo("2027-01-03T23:00:00Z");
    assertThat(shut.moves().getFirst().trading()).isFalse();
    verify(stories).since(eq(CLOSE), anyInt());
  }

  @Test
  void aMarketWithoutAReliablePastGetsNoOpening() {
    Instant monday = Instant.parse("2027-01-04T03:00:00Z");
    futures(-2, monday);
    ClosedMarket gold = new ClosedMarket("XAUTUSD", "Gold", CLOSE, OPEN, null);

    ClosedMarketNews.Shut shut = at(monday, gold).of(List.of("XAUTUSD")).shut().getFirst();

    assertThat(shut.opening()).isNull();
    assertThat(shut.clearerAt()).isNull();
  }

  @Test
  void withEverythingOpenOnlyTheLastHoursCount() {
    Instant now = Instant.parse("2027-01-04T05:00:00Z");

    ClosedMarketNews.View view = at(now, NIFTY).of(List.of("XAUTUSD"));

    assertThat(view.shut()).as("only markets that were asked about").isEmpty();
    assertThat(view.since()).isEqualTo(now.minus(Duration.ofHours(12)));
  }

  @Test
  void usFuturesRestOnFridayAndSaturdayEvening() {
    assertThat(ClosedMarketNews.usFuturesOpen(Instant.parse("2027-01-05T22:30:00Z")))
        .isEqualTo("2027-01-05T23:00:00Z");
    assertThat(ClosedMarketNews.usFuturesOpen(Instant.parse("2027-01-08T22:30:00Z")))
        .isEqualTo("2027-01-10T23:00:00Z");
  }

  /** US share futures since the close, with the time of their newest price. */
  private void futures(double percent, Instant at) {
    when(prices.since(WorldMarket.US_SHARES, CLOSE))
        .thenReturn(Optional.of(new WorldPrices.Move(percent, at)));
  }

  /** The service at a moment, with one shut market. */
  private ClosedMarketNews at(Instant now, ClosedMarket market) {
    return new ClosedMarketNews(
        List.of(x -> List.of(market)), prices, stories, Clock.fixed(now, ZoneOffset.UTC));
  }
}
