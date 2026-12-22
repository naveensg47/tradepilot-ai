package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Arming, firing, expiry and replacement of ready trades (ADR-0039). */
class ReadyTradeBookTest {

  private static final Instant T = Instant.parse("2026-12-11T14:15:00Z");

  private final FakeRepository repository = new FakeRepository();
  private final MutableClock clock = new MutableClock(T);
  private final ReadyTradeBook book = new ReadyTradeBook(repository, clock);

  /** R07: loading the book once notes trades fired over two minutes ago that were never checked. */
  @Test
  void loadingMarksFiredTradesThatWereNeverCheckedOnce() {
    book.onPrice("XAUTUSD", 4000);
    book.onPrice("XAUTUSD", 4001);

    assertThat(repository.unactedBefore).containsExactly(T.minusSeconds(120));
  }

  @Test
  void aBreakoutFiresWhenThePriceRisesToTheTrigger() {
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020)), 8, 4005);

    assertThat(book.onPrice("XAUTUSD", 4010)).isEmpty();
    List<ArmedTrade> fired = book.onPrice("XAUTUSD", 4012.5);

    assertThat(fired)
        .singleElement()
        .satisfies(t -> assertThat(t.idea().trigger()).isEqualTo(4012));
    assertThat(repository.status.values()).containsExactly(ReadyTradeStatus.FIRED);
    assertThat(book.onPrice("XAUTUSD", 4013)).as("fires once").isEmpty();
  }

  @Test
  void aRetestBuyFiresWhenThePriceFallsToTheTrigger() {
    book.arm("XAUTUSD", 1, List.of(longAt(3998, 3992, 4008)), 8, 4005);

    assertThat(book.onPrice("XAUTUSD", 4001)).isEmpty();
    assertThat(book.onPrice("XAUTUSD", 3997.5)).hasSize(1);
  }

  @Test
  void aGapThroughTheStopDropsTheIdea() {
    book.arm("XAUTUSD", 1, List.of(longAt(3998, 3992, 4008)), 8, 4005);

    assertThat(book.onPrice("XAUTUSD", 3990)).isEmpty();
    assertThat(repository.status.values()).containsExactly(ReadyTradeStatus.STOPPED_OUT_FIRST);
  }

  @Test
  void aBreakoutWithItsStopBetweenPriceAndTriggerWaitsForTheTrigger() {
    // ADR-0053, from 11 Dec 2026: sell below 3654 with the stop at 3664, armed at 3673.
    book.arm("XAUTUSD", 1, List.of(shortAt(3654, 3664, 3647.5)), 8, 3673);

    assertThat(book.onPrice("XAUTUSD", 3672)).as("not stopped: never was below the stop").isEmpty();
    assertThat(book.waiting("XAUTUSD")).hasSize(1);
    assertThat(book.onPrice("XAUTUSD", 3660)).isEmpty();
    assertThat(book.onPrice("XAUTUSD", 3653.5)).hasSize(1);
    assertThat(repository.status.values()).containsExactly(ReadyTradeStatus.FIRED);
  }

  @Test
  void aBuyBreakoutArmedBelowItsStopWaitsForTheTrigger() {
    book.arm("XAUTUSD", 1, List.of(longAt(3708, 3700.5, 3713)), 8, 3697.83);

    assertThat(book.onPrice("XAUTUSD", 3697)).isEmpty();
    assertThat(book.waiting("XAUTUSD")).hasSize(1);
    assertThat(book.onPrice("XAUTUSD", 3708)).hasSize(1);
  }

  @Test
  void anIdeaExpires() {
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020)), 8, 4005);
    clock.now = T.plus(Duration.ofMinutes(31));

    assertThat(book.onPrice("XAUTUSD", 4013)).isEmpty();
    assertThat(repository.status.values()).containsExactly(ReadyTradeStatus.EXPIRED);
  }

  @Test
  void aNewReadReplacesTheOldIdeas() {
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020)), 8, 4005);
    book.arm("XAUTUSD", 2, List.of(), 8, 4006);

    assertThat(book.waiting("XAUTUSD")).isEmpty();
    assertThat(repository.status.values()).containsExactly(ReadyTradeStatus.REPLACED);
  }

  @Test
  void theTradeMapKeepsEarlierIdeasThroughANewRead() {
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020)), List.of(), 8, 4005);
    book.arm("XAUTUSD", 2, List.of(longAt(3990, 3982, 4000)), List.of(), 8, 4005);

    assertThat(book.waiting("XAUTUSD")).hasSize(2);
    assertThat(repository.status).isEmpty();
  }

  @Test
  void aReadOnTheOtherSideClearsTheOldSide() {
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020)), List.of(), 8, 4005);
    book.arm("XAUTUSD", 2, List.of(shortAt(3990, 3998, 3980)), List.of(), 8, 4005);

    assertThat(book.waiting("XAUTUSD"))
        .singleElement()
        .satisfies(t -> assertThat(t.idea().direction()).isEqualTo(Direction.SHORT));
    assertThat(repository.status.values()).containsExactly(ReadyTradeStatus.REPLACED);
  }

  @Test
  void oneReadArmsOnlyItsStrongestSide() {
    ReadyTrade strongShort =
        new ReadyTrade(Direction.SHORT, SetupType.BREAKOUT, 4, 3990, 3998, 3980, 0, 0, 30, "test");

    List<ArmedTrade> armed =
        book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020), strongShort), List.of(), 8, 4005);

    assertThat(armed)
        .singleElement()
        .satisfies(t -> assertThat(t.idea().conviction()).isEqualTo(4));
    assertThat(book.waiting("XAUTUSD")).hasSize(1);
  }

  @Test
  void aTradeTakenNowDecidesTheSide() {
    book.arm("XAUTUSD", 1, List.of(shortAt(3990, 3998, 3980)), List.of(), 8, 4005);

    book.arm("XAUTUSD", 2, List.of(shortAt(3985, 3993, 3975)), List.of(), 8, 4005, Direction.LONG);

    assertThat(book.waiting("XAUTUSD")).isEmpty();
  }

  @Test
  void aReadWithNoIdeasLeavesTheMapAlone() {
    book.arm("XAUTUSD", 1, List.of(shortAt(3990, 3998, 3980)), List.of(), 8, 4005);

    book.arm("XAUTUSD", 2, List.of(), List.of(), 8, 4005, null);

    assertThat(book.waiting("XAUTUSD")).hasSize(1);
  }

  @Test
  void aNewIdeaNearTheSameTriggerReplacesTheOldOne() {
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020)), List.of(), 8, 4005);
    book.arm("XAUTUSD", 2, List.of(longAt(4013.5, 4005, 4022)), List.of(), 8, 4005);

    assertThat(book.waiting("XAUTUSD"))
        .singleElement()
        .satisfies(t -> assertThat(t.idea().trigger()).isEqualTo(4013.5));
    assertThat(repository.status.values()).containsExactly(ReadyTradeStatus.REPLACED);
  }

  @Test
  void theAiCancelsAnIdeaByNumber() {
    List<ArmedTrade> first =
        book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020)), List.of(), 8, 4005);

    book.arm("XAUTUSD", 2, List.of(), List.of(first.getFirst().id()), 8, 4005);

    assertThat(book.waiting("XAUTUSD")).isEmpty();
  }

  @Test
  void theMapHoldsFourAndTheOldestGivesWay() {
    for (int i = 0; i < 5; i++) {
      clock.now = T.plusSeconds(i);
      book.arm(
          "XAUTUSD", i, List.of(longAt(4012 + 10 * i, 4004, 4040 + 10 * i)), List.of(), 8, 4005);
    }

    assertThat(book.waiting("XAUTUSD"))
        .hasSize(ReadyTradeBook.MAX_WAITING)
        .noneMatch(t -> t.idea().trigger() == 4012);
  }

  @Test
  void neverChasesAPriceThatJumpedPastTheTrigger() {
    // Buy above 4012 with TP1 4021: a third of the way is 3 points.
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4021)), List.of(), 8, 4005);

    assertThat(book.onPrice("XAUTUSD", 4016)).isEmpty();
    assertThat(repository.status.values()).containsExactly(ReadyTradeStatus.EXPIRED);
  }

  @Test
  void entersWhenThePriceIsJustPastTheTrigger() {
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4021)), List.of(), 8, 4005);

    assertThat(book.onPrice("XAUTUSD", 4014)).hasSize(1);
  }

  @Test
  void waitingTradesSurviveARestart() {
    book.arm("XAUTUSD", 1, List.of(longAt(4012, 4004, 4020)), 8, 4005);
    ReadyTradeBook restarted = new ReadyTradeBook(repository, clock);

    assertThat(restarted.onPrice("XAUTUSD", 4012)).hasSize(1);
  }

  /** A long idea valid for 30 minutes. */
  private static ReadyTrade longAt(double trigger, double stop, double target1) {
    return new ReadyTrade(
        Direction.LONG, SetupType.BREAKOUT, 3, trigger, stop, target1, 0, 0, 30, "test");
  }

  /** A short idea valid for 30 minutes. */
  private static ReadyTrade shortAt(double trigger, double stop, double target1) {
    return new ReadyTrade(
        Direction.SHORT, SetupType.BREAKOUT, 3, trigger, stop, target1, 0, 0, 30, "test");
  }

  /** A clock the test moves. */
  private static final class MutableClock extends Clock {
    private Instant now;

    private MutableClock(Instant now) {
      this.now = now;
    }

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  /** In-memory store. */
  private static final class FakeRepository implements ReadyTradeRepository {
    private final List<ArmedTrade> saved = new ArrayList<>();
    private final Map<Long, ReadyTradeStatus> status = new HashMap<>();
    private final List<Instant> unactedBefore = new ArrayList<>();

    @Override
    public int markUnacted(Instant firedBefore, String note) {
      unactedBefore.add(firedBefore);
      return 1;
    }

    @Override
    public ArmedTrade save(ArmedTrade trade) {
      ArmedTrade stored = trade.withId(saved.size() + 1L);
      saved.add(stored);
      return stored;
    }

    @Override
    public List<ArmedTrade> findWaiting() {
      return saved.stream().filter(t -> !status.containsKey(t.id())).toList();
    }

    @Override
    public boolean close(long id, ReadyTradeStatus newStatus, String detail, Instant at) {
      return status.putIfAbsent(id, newStatus) == null;
    }

    @Override
    public void linkDecision(long id, long decisionId) {
      // not needed here
    }

    @Override
    public java.util.Optional<ArmedTrade> saveReEntry(
        ArmedTrade trade, long stoppedTradeId, String detail, Instant at) {
      return java.util.Optional.empty();
    }
  }
}
