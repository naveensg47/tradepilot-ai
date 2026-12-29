package ai.tradepilot.signal.tradereview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.tradereview.TradeCause;
import ai.tradepilot.analysis.tradereview.TradeReviewNotes;
import ai.tradepilot.analysis.tradereview.TradeReviewWriter;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleFeed;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Unit tests of the trade reviews (ADR-0135): measuring, repeating causes, lessons, the job. */
class TradeReviewTest {

  private static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final Instant OPEN = Instant.parse("2026-12-24T10:00:30Z");
  private static final Instant CLOSE = Instant.parse("2026-12-24T10:03:30Z");
  private static final TradeReviewSettings SETTINGS =
      new TradeReviewSettings(true, true, Duration.ofDays(3), Duration.ofHours(4));

  // --- measuring ---

  @Test
  void measuresOnlyCandlesFullyInsideTheTrade() {
    ClosedTrade buy = trade(1, Direction.LONG, "3594", "-2");
    PricePath.During d =
        PricePath.during(
            buy,
            List.of(
                candle("2026-12-24T10:00:00Z", "3650", "3500"), // began before the entry
                candle("2026-12-24T10:01:00Z", "3604", "3598"),
                candle("2026-12-24T10:02:00Z", "3603", "3597"),
                candle("2026-12-24T10:03:00Z", "3640", "3510"))); // ended after the exit

    assertThat(d.best()).isEqualByComparingTo("4");
    assertThat(d.worst()).as("the exit itself counts").isEqualByComparingTo("6");
  }

  @Test
  void aSellGainsWhenThePriceFalls() {
    PricePath.During d =
        PricePath.during(
            trade(1, Direction.SHORT, "3606", "-2"),
            List.of(candle("2026-12-24T10:01:00Z", "3602", "3593")));

    assertThat(d.best()).isEqualByComparingTo("7");
    assertThat(d.worst()).isEqualByComparingTo("6");
  }

  @Test
  void afterTheExitItKeepsTheRoomThatWasNeededBeforeTarget1() {
    ClosedTrade buy = trade(1, Direction.LONG, "3594", "-2"); // target 1 at 3610
    Instant end = CLOSE.plus(Duration.ofHours(4));
    PricePath.After a =
        PricePath.after(
                buy,
                List.of(
                    candle("2026-12-24T10:03:00Z", "3700", "3500"), // began before the exit
                    candle("2026-12-24T10:04:00Z", "3595", "3591"),
                    candle("2026-12-24T10:05:00Z", "3611", "3594"),
                    candle("2026-12-24T10:06:00Z", "3612", "3560")),
                end)
            .orElseThrow();

    assertThat(a.target1()).isTrue();
    assertThat(a.worst()).as("3591, not the later fall").isEqualByComparingTo("3");
    assertThat(a.best()).isEqualByComparingTo("18");
    assertThat(PricePath.after(buy, List.of(), end)).isEmpty();
  }

  // --- what repeats ---

  @Test
  void namesOnlyWhatHappenedAtLeastThreeTimes() {
    TradeReview early = review(1, TradeCause.STOP_TOO_CLOSE, "7", true);
    TradeReview dud = review(2, TradeCause.WRONG_DIRECTION, "1", false);
    TradeReview fair = review(3, TradeCause.NORMAL_LOSS, "4", false);

    assertThat(TradePatterns.of(List.of(early, early, dud, fair, fair, fair), 4)).isEmpty();
    assertThat(TradePatterns.of(List.of(early, early, early, dud, fair, fair, fair), 4))
        .containsExactly(
            "3 of 7 trades that hit the stop went on to reach target 1 within 4 hours.",
            "3 of 7 losing trades got more than halfway to target 1 and then turned back.",
            "3 of 7 reviewed trades: stop too close.");
  }

  // --- what the AI is shown ---

  @Test
  void theNextReadGetsTheLatestLessonsAndWhatTheyAreWorth() {
    TradeReviewRepository repo = mock(TradeReviewRepository.class);
    when(repo.findSince(eq(OWNER), any()))
        .thenReturn(List.of(review(1, TradeCause.STOP_TOO_CLOSE, "7", true)));

    String text = lessons(repo, SETTINGS, ExchangeOwner.of(OWNER)).forRead("XAUTUSD");

    assertThat(text)
        .contains("one trade proves little")
        .contains(
            "Dec 24 10:03 LONG BREAKOUT, -6 points, $-2.00 after fees, stop too close. Lesson:"
                + " Lesson 1. After the exit: the price reached target 1 after all, after going 3"
                + " points further against the trade.")
        .doesNotContain("keeps repeating");
    assertThat(lessons(repo, SETTINGS, ExchangeOwner.of(OWNER)).forRead("BTCUSD")).isEmpty();
  }

  @Test
  void noLessonsWithoutAnOwnerWhenSwitchedOffOrWhenTheyCannotBeRead() {
    TradeReviewRepository repo = mock(TradeReviewRepository.class);
    when(repo.findSince(any(), any())).thenThrow(new IllegalStateException("db down"));
    TradeReviewSettings off =
        new TradeReviewSettings(true, false, Duration.ofDays(3), Duration.ofHours(4));

    assertThat(lessons(repo, SETTINGS, ExchangeOwner.none()).forRead("XAUTUSD")).isEmpty();
    assertThat(lessons(repo, off, ExchangeOwner.of(OWNER)).forRead("XAUTUSD")).isEmpty();
    assertThat(lessons(repo, SETTINGS, ExchangeOwner.of(OWNER)).forRead("XAUTUSD")).isEmpty();
  }

  @Test
  void aFixedRuleTradeTeachesTheReadsNothing() {
    TradeReviewRepository repo = mock(TradeReviewRepository.class);
    TradeReview r = review(1, TradeCause.NORMAL_LOSS, "1", false);
    ClosedTrade t = r.trade();
    ClosedTrade rule =
        new ClosedTrade(
            t.id(),
            t.symbol(),
            t.direction(),
            "MULTI_DAY_BREAKOUT",
            null,
            t.openedAt(),
            t.closedAt(),
            t.entry(),
            t.exit(),
            t.stop(),
            t.target1(),
            false,
            t.pnl(),
            t.fees(),
            t.riskAmount(),
            t.exitReason(),
            null,
            null,
            null);
    when(repo.findSince(any(), any())).thenReturn(List.of(with(r, rule)));

    TradeLessons lessons = lessons(repo, SETTINGS, ExchangeOwner.of(OWNER));

    assertThat(lessons.forRead("XAUTUSD")).isEmpty();
    assertThat(lessons.linesBetween(OWNER, OPEN, CLOSE.plusSeconds(1))).hasSize(1);
    assertThat(lessons.linesBetween(OWNER, OPEN, CLOSE)).isEmpty();
  }

  // --- the job ---

  @Test
  void reviewsAClosedTradeWithItsPlanAndPricePath() {
    Job job = new Job();
    job.candles(List.of(candle("2026-12-24T10:01:00Z", "3604", "3598")));
    when(job.writer.write(anyString()))
        .thenReturn(
            new TradeReviewNotes(
                "right",
                "wrong",
                TradeCause.NORMAL_LOSS,
                "lesson",
                new AiCallInfo("claude-opus-5-5", 3000, 200, 900),
                null));

    job.service.run();

    ArgumentCaptor<String> facts = ArgumentCaptor.forClass(String.class);
    verify(job.writer).write(facts.capture());
    assertThat(facts.getValue())
        .contains("- side and setup: buy, BREAKOUT, scalp")
        .contains("- target 1: 3610, 10 points from the entry, not reached")
        .contains("- best while open: 4 points in its favour")
        .contains("- reasoning: Break of 3600.")
        .contains("- Dec 24 10:03: Closed at the stop.")
        .contains("(entry in the next candle)");
    TradeReview saved = job.saved();
    assertThat(saved.byAi()).isTrue();
    assertThat(saved.lesson()).isEqualTo("lesson");
    assertThat(saved.best()).isEqualByComparingTo("4");
    assertThat(saved.inputTokens()).isEqualTo(3000);
  }

  @Test
  void withoutTheAiTheMeasurementsAreStoredAndTheReasonSaid() {
    Job job = new Job();
    job.candles(List.of());
    when(job.writer.write(anyString()))
        .thenReturn(TradeReviewNotes.unavailable("Daily AI budget used", null));

    job.service.run();

    assertThat(job.saved().byAi()).isFalse();
    assertThat(job.saved().unavailable()).isEqualTo("Daily AI budget used");
    assertThat(job.saved().worst()).isEqualByComparingTo("6");
  }

  @Test
  void missingCandlesHoldAReviewUpInsteadOfSpendingTheCall() {
    Job job = new Job();
    when(job.feed.candles(anyString(), any(), any(), any()))
        .thenThrow(new IllegalStateException("offline"));

    job.service.run();

    verify(job.writer, never()).write(anyString());
    verify(job.repo, never()).save(any());
  }

  @Test
  void addsWhatThePriceDidAfterTheExit() {
    Job job = new Job();
    when(job.repo.nextToReview(any(), any(), any(), anyInt())).thenReturn(Optional.empty());
    when(job.repo.findToFollow(any(), any()))
        .thenReturn(List.of(review(9, TradeCause.NORMAL_LOSS, "4", false)));
    job.candles(List.of(candle("2026-12-24T10:05:00Z", "3611", "3594")));

    job.service.run();

    verify(job.repo)
        .saveAfter(
            9,
            new PricePath.After(true, new BigDecimal("17"), BigDecimal.ZERO),
            CLOSE.plusSeconds(60));
  }

  /** The job with mocked neighbours, one minute after the close. */
  private static final class Job {
    final TradeReviewRepository repo = mock(TradeReviewRepository.class);
    final TradeReviewWriter writer = mock(TradeReviewWriter.class);
    final CandleFeed feed = mock(CandleFeed.class);
    final TradeReviewService service =
        new TradeReviewService(
            repo,
            new TradeReviewFacts(feed, mock(EventCalendar.class)),
            writer,
            feed,
            SETTINGS,
            ExchangeOwner.of(OWNER),
            Clock.fixed(CLOSE.plusSeconds(60), ZoneOffset.UTC));

    Job() {
      when(repo.nextToReview(any(), any(), any(), anyInt()))
          .thenReturn(Optional.of(trade(7, Direction.LONG, "3594", "-2")));
      when(repo.steps(anyLong()))
          .thenReturn(List.of(new TradeReviewRepository.Step(CLOSE, "Closed at the stop.")));
    }

    void candles(List<Candle> list) {
      when(feed.candles(anyString(), any(), any(), any())).thenReturn(list);
    }

    TradeReview saved() {
      ArgumentCaptor<TradeReview> r = ArgumentCaptor.forClass(TradeReview.class);
      verify(repo).save(r.capture());
      return r.getValue();
    }
  }

  private static TradeLessons lessons(
      TradeReviewRepository repo, TradeReviewSettings settings, ExchangeOwner owner) {
    return new TradeLessons(repo, settings, owner, Clock.fixed(CLOSE, ZoneOffset.UTC));
  }

  /** A stopped gold buy reviewed by the AI. */
  private static TradeReview review(long id, TradeCause cause, String best, boolean target1After) {
    return new TradeReview(
        trade(id, Direction.LONG, "3594", "-2"),
        CLOSE,
        true,
        cause,
        "right",
        "wrong",
        "Lesson " + id + ".",
        null,
        new BigDecimal(best),
        new BigDecimal("6"),
        new PricePath.After(target1After, new BigDecimal("18"), new BigDecimal("3")),
        "facts",
        "v",
        null,
        0,
        0);
  }

  /** The same review of another trade. */
  private static TradeReview with(TradeReview r, ClosedTrade t) {
    return new TradeReview(
        t,
        r.reviewedAt(),
        r.byAi(),
        r.cause(),
        r.wentRight(),
        r.wentWrong(),
        r.lesson(),
        null,
        r.best(),
        r.worst(),
        r.after(),
        r.facts(),
        "v",
        null,
        0,
        0);
  }

  /** A gold trade entered at 3600 with target 1 ten points away. */
  private static ClosedTrade trade(long id, Direction side, String exit, String pnl) {
    return new ClosedTrade(
        id,
        "XAUTUSD",
        side,
        "BREAKOUT",
        "SCALP",
        OPEN,
        CLOSE,
        new BigDecimal("3600"),
        new BigDecimal(exit),
        new BigDecimal(exit),
        new BigDecimal(side == Direction.LONG ? "3610" : "3590"),
        false,
        new BigDecimal(pnl),
        new BigDecimal("0.4"),
        new BigDecimal("2"),
        "STOP_LOSS",
        "Buy the break.",
        "Break of 3600.",
        "Back below 3596.");
  }

  private static Candle candle(String open, String high, String low) {
    return new Candle(
        "XAUTUSD",
        Timeframe.M1,
        Instant.parse(open),
        new BigDecimal(low),
        new BigDecimal(high),
        new BigDecimal(low),
        new BigDecimal(high),
        BigDecimal.ONE);
  }
}
