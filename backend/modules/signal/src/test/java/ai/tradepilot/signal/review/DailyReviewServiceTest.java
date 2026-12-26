package ai.tradepilot.signal.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.review.ReviewNotes;
import ai.tradepilot.analysis.review.ReviewWriter;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.DecisionRepository.OutcomeCount;
import ai.tradepilot.signal.feedback.CallFeedback;
import ai.tradepilot.signal.feedback.CallFeedbackService;
import ai.tradepilot.signal.feedback.Verdict;
import ai.tradepilot.signal.scorecard.CallResult;
import ai.tradepilot.signal.scorecard.Prediction;
import ai.tradepilot.signal.scorecard.ScoreLine;
import ai.tradepilot.signal.scorecard.Scorecard;
import ai.tradepilot.signal.scorecard.ScorecardService;
import ai.tradepilot.signal.tradereview.TradeLessons;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The nightly review (ADR-0043): run at 06:30 India time on Dec 12, it reviews Dec 11 India time,
 * i.e. Dec 10 18:30 UTC to Dec 11 18:30 UTC.
 */
class DailyReviewServiceTest {

  private static final java.util.UUID OWNER = java.util.UUID.randomUUID();

  static final ZoneId IST = ZoneId.of("Asia/Kolkata");
  static final Instant NOW = Instant.parse("2026-12-12T01:00:00Z");
  static final LocalDate DAY = LocalDate.of(2026, 12, 11);

  private final ScorecardService scorecard = mock(ScorecardService.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final ReviewWriter writer = mock(ReviewWriter.class);
  private final StubRepository reviews = new StubRepository();
  private final CallFeedbackService feedback = mock(CallFeedbackService.class);
  private final TradeLessons closedTrades = mock(TradeLessons.class);
  private DailyReviewService service;

  @BeforeEach
  void setUp() {
    service =
        new DailyReviewService(
            scorecard,
            decisions,
            writer,
            reviews,
            new ReviewSettings(true, IST, true),
            feedback,
            (user, from, to) ->
                List.of("BTCUSD LONG closed -12.40: stopped by the CPI spike [news]"),
            () -> List.of("Conviction 4-5 only averaged +0.40 R a call over 9 calls."),
            closedTrades,
            Clock.fixed(NOW, ZoneOffset.UTC),
            ExchangeOwner.of(OWNER));
    List<Prediction> calls =
        List.of(
            call("2026-12-11T18:45:00Z", "LONG", CallResult.WIN, "12"), // Dec 12 IST: not counted
            call("2026-12-11T10:00:00Z", "LONG", CallResult.WIN, "10"),
            call("2026-12-11T08:00:00Z", "SHORT", CallResult.LOSS, "-6"),
            call("2026-12-10T18:00:00Z", "SHORT", CallResult.LOSS, "-9")); // Dec 10 IST
    when(scorecard.lastDays(3))
        .thenReturn(new Scorecard(NOW, List.of(ScoreLine.of("ALL", calls)), calls));
    when(decisions.countOutcomes(any(), any()))
        .thenReturn(List.of(new OutcomeCount("XAUTUSD", "NO_SETUP", 40, null)));
  }

  @Test
  void reviewsYesterdayInTheTradersTimeZoneWithTheAisLessons() {
    when(writer.write(anyString()))
        .thenReturn(
            new ReviewNotes(
                "A mixed day: one long won, one short lost.",
                List.of("Longs above 3,700 worked.", "Shorts into support failed."),
                new AiCallInfo("claude-opus-5-5", 3000, 400, 5000),
                null));

    when(closedTrades.linesBetween(any(), any(), any())).thenReturn(List.of("BTCUSD Dec 11: x"));

    DailyReview r = service.reviewYesterdayIfMissing();

    assertThat(r.reviewDate()).isEqualTo(DAY);
    assertThat(r.windowStart()).isEqualTo(Instant.parse("2026-12-10T18:30:00Z"));
    assertThat(r.calls()).isEqualTo(2);
    assertThat(r.wins()).isEqualTo(1);
    assertThat(r.losses()).isEqualTo(1);
    assertThat(r.netPoints()).isEqualByComparingTo("4");
    assertThat(r.lessonsByAi()).isTrue();
    assertThat(r.lessons())
        .containsExactly("Longs above 3,700 worked.", "Shorts into support failed.");
    assertThat(r.aiInputTokens()).isEqualTo(3000);
    assertThat(r.ownerInputs()).as("IR-02: taught by the owner's inputs").isTrue();
    assertThat(r.inputsFrom()).isEqualTo(OWNER);
    assertThat(r.report())
        .startsWith("Yesterday (Fri Dec 11): 2 calls, 1 won, 1 lost, 0 missed, net +4 points.")
        .contains("A mixed day")
        .contains("Lessons for today:\n1. Longs above 3,700 worked.");
    ArgumentCaptor<String> facts = ArgumentCaptor.forClass(String.class);
    verify(writer).write(facts.capture());
    assertThat(facts.getValue())
        .contains("XAUTUSD: 2 calls, 1 won, 1 lost")
        .contains("XAUTUSD NO_SETUP: 40")
        .contains("15:30 XAUTUSD LONG")
        .contains("journal notes on trades")
        .contains("- BTCUSD LONG closed -12.40: stopped by the CPI spike [news]")
        .contains("trades that closed that day (UTC times):\n- BTCUSD Dec 11: x")
        .contains("Patterns over the last two weeks")
        .contains("- Conviction 4-5 only averaged +0.40 R a call over 9 calls.");
  }

  @Test
  void withoutAnExchangeOwnerNoPrivateInputIsRead() {
    DailyReviewService noOwner =
        new DailyReviewService(
            scorecard,
            decisions,
            writer,
            reviews,
            new ReviewSettings(true, IST, true),
            feedback,
            (user, from, to) ->
                List.of("BTCUSD LONG closed -12.40: stopped by the CPI spike [news]"),
            () -> List.of("Conviction 4-5 only averaged +0.40 R a call over 9 calls."),
            closedTrades,
            Clock.fixed(NOW, ZoneOffset.UTC),
            ExchangeOwner.none());
    when(writer.write(anyString())).thenReturn(ReviewNotes.unavailable("off", null));

    DailyReview r = noOwner.review(DAY);

    assertThat(r.facts()).doesNotContain("CPI spike", "Conviction 4-5");
    verify(feedback, never()).forReview(any(), any());
    assertThat(r.ownerInputs()).as("IR-02: calls and outcomes only").isFalse();
    assertThat(r.inputsFrom()).isNull();
  }

  @Test
  void withoutTheAiTheCodeWritesPlainNotes() {
    when(writer.write(anyString()))
        .thenReturn(ReviewNotes.unavailable("Daily AI budget of $5 used up", null));

    DailyReview r = service.review(DAY);

    assertThat(r.lessonsByAi()).isFalse();
    assertThat(r.summary()).isNull();
    assertThat(r.lessons())
        .contains("LONG calls: 1 won, 0 lost, +10 points.")
        .contains("SHORT calls: 0 won, 1 lost, -6 points.")
        .contains("Most reads without a trade ended as NO_SETUP (40 times).");
    assertThat(r.report())
        .contains("Notes for today (written without the AI)")
        .contains("(Daily AI budget of $5 used up)");
  }

  @Test
  void theTradersFeedbackIsInTheFactsAndInTheCodeNotes() {
    CallFeedback flagged =
        new CallFeedback(
            3L,
            "XAUTUSD",
            Instant.parse("2026-12-11T08:00:00Z"),
            "SIGNAL",
            "SHORT",
            "SWEEP",
            Verdict.BAD,
            "Shorted straight into the 3,684 support",
            NOW,
            NOW);
    when(feedback.forReview(Instant.parse("2026-12-10T18:30:00Z"), NOW))
        .thenReturn(List.of(flagged));
    when(writer.write(anyString())).thenReturn(ReviewNotes.unavailable("off", null));

    DailyReview r = service.review(DAY);

    assertThat(r.facts())
        .contains("The trader's own feedback on your reads")
        .contains("Fri Dec 11 13:30 XAUTUSD SHORT SWEEP: thumbs down - Shorted straight into");
    assertThat(r.lessons().get(0))
        .isEqualTo("The trader flagged a XAUTUSD call: Shorted straight into the 3,684 support");
  }

  @Test
  void aWrittenReviewIsNotWrittenAgain() {
    when(writer.write(anyString())).thenReturn(ReviewNotes.unavailable("off", null));
    service.reviewYesterdayIfMissing();

    service.reviewYesterdayIfMissing();

    verify(writer, org.mockito.Mockito.times(1)).write(anyString());
  }

  @Test
  void theLatestLessonsFeedTheReadsUnlessSwitchedOff() {
    when(writer.write(anyString())).thenReturn(new ReviewNotes("s", List.of("Lesson"), null, null));
    service.review(DAY);
    assertThat(service.latestForReads()).isPresent();

    DailyReviewService off =
        new DailyReviewService(
            scorecard,
            decisions,
            writer,
            reviews,
            new ReviewSettings(true, IST, false),
            feedback,
            (user, from, to) ->
                List.of("BTCUSD LONG closed -12.40: stopped by the CPI spike [news]"),
            () -> List.of("Conviction 4-5 only averaged +0.40 R a call over 9 calls."),
            closedTrades,
            Clock.fixed(NOW, ZoneOffset.UTC),
            ExchangeOwner.of(OWNER));
    assertThat(off.latestForReads()).isEmpty();
    verify(decisions, never()).countOutcomes(any());
  }

  /** One gold call. */
  private static Prediction call(String at, String direction, CallResult result, String points) {
    return new Prediction(
        1,
        "XAUTUSD",
        Instant.parse(at),
        direction,
        "BREAKOUT",
        3,
        BigDecimal.valueOf(3700),
        BigDecimal.valueOf(3694),
        BigDecimal.valueOf(3710),
        BigDecimal.valueOf(3720),
        BigDecimal.valueOf(3730),
        BigDecimal.valueOf(10),
        BigDecimal.valueOf(6),
        result,
        result == CallResult.WIN ? 1 : 0,
        new BigDecimal(points),
        BigDecimal.valueOf(11),
        Instant.parse(at).plusSeconds(1800));
  }

  /** Reviews kept in memory. */
  static final class StubRepository implements DailyReviewRepository {
    final List<DailyReview> rows = new ArrayList<>();

    @Override
    public DailyReview save(DailyReview review) {
      rows.removeIf(r -> r.reviewDate().equals(review.reviewDate()));
      rows.add(review);
      return review;
    }

    @Override
    public Optional<DailyReview> find(LocalDate day) {
      return rows.stream().filter(r -> r.reviewDate().equals(day)).findFirst();
    }

    @Override
    public Optional<DailyReview> latest() {
      return rows.stream().max(java.util.Comparator.comparing(DailyReview::reviewDate));
    }
  }
}
