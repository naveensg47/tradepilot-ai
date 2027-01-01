package ai.tradepilot.backtest.pastday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.pasttest.PastAnswer;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.analysis.pasttest.PastReadException;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import ai.tradepilot.backtest.aitest.AiTestOptions;
import ai.tradepilot.backtest.aitest.AiTestService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The AI trades a past day only when asked, inside today's money, and is paid once (ADR-0200). */
class PastDayAiTest {

  private static final UUID ME = UUID.randomUUID();
  private static final LocalDate DAY = LocalDate.of(2026, 12, 30);
  private static final Instant NOON = Instant.parse("2026-12-30T12:00:00Z");
  private static final Instant ONE = NOON.plusSeconds(3600);

  private final PastReadJudge judge = mock(PastReadJudge.class);
  private final AiTestService tests = mock(AiTestService.class);
  private final DayReplayer replayer = mock(DayReplayer.class);
  private final MemoryRuns runs = new MemoryRuns();
  private PastDayAi ai;

  @BeforeEach
  void setUp() {
    Clock clock = Clock.fixed(Instant.parse("2027-01-01T10:00:00Z"), ZoneOffset.UTC);
    when(replayer.markets()).thenReturn(List.of(new DayMarket("X", "X", "DELTA", List.of(DAY))));
    when(replayer.steps()).thenReturn(List.of(60));
    when(replayer.version()).thenReturn("v1");
    when(replayer.moments(eq("X"), eq(DAY), any())).thenReturn(List.of(NOON, ONE));
    when(replayer.question(eq("X"), eq(DAY), any()))
        .thenAnswer(c ->
            PastQuestion.ofText(
                Long.toString(c.<Instant>getArgument(2).getEpochSecond()), "facts"));
    when(judge.model()).thenReturn("m");
    when(judge.worstCost(any(), any())).thenReturn(new BigDecimal("0.10"));
    when(judge.send(any(), any())).thenReturn("p1");
    money("5", null);
    ai = new PastDayAi(new PastDayService(List.of(replayer), clock), runs, judge, tests, clock);
    ai.destroy(); // steps are taken by hand
  }

  @Test
  void lookingCostsNothingAndShowsThePrice() {
    PastDayAiView view = ai.view(ME, "X", DAY);

    assertThat(view.choices())
        .containsExactly(
            new PastDayAiView.Choice(60, 2, new BigDecimal("0.04"), new BigDecimal("0.20")));
    assertThat(view.run()).isNull();
    ai.step();
    verify(judge, never()).send(any(), any());
  }

  @Test
  void isAskedOnceAndItsAnswersAreKept() {
    start();
    ai.step();
    assertThat(runs.reserved).isEqualByComparingTo("0.20");
    assertThat(ai.view(ME, "X", DAY).run().status()).isEqualTo(PastDayRun.Status.ASKED);
    assertThatThrownBy(this::start).hasMessageContaining("already working");

    when(judge.collect("p1"))
        .thenReturn(
            Optional.of(
                List.of(
                    answer(ONE),
                    PastAnswer.unusable(
                        Long.toString(NOON.getEpochSecond()), "late", true, BigDecimal.ZERO))));
    ai.step();

    PastDayAiView done = ai.view(ME, "X", DAY);
    assertThat(done.run().status()).isEqualTo(PastDayRun.Status.DONE);
    assertThat(done.run().costUsd()).isEqualByComparingTo("0.02");
    assertThat(done.reads())
        .extracting(PastDayAiView.Read::action)
        .containsExactly("FAILED", "NONE");
    verify(replayer).answers(eq("X"), eq(DAY), anyList());
    assertThatThrownBy(this::start).hasMessageContaining("already traded");
  }

  @Test
  void waitsWhileLiveTradingNeedsTheMoney() {
    money("0.15", null);
    start();
    ai.step();
    verify(judge, never()).send(any(), any());
    assertThat(ai.view(ME, "X", DAY).run().note()).contains("kept for live trading");

    money("0.20", null);
    ai.step();
    verify(judge).send(eq("v1"), anyList());
  }

  @Test
  void aRunThatMayHaveArrivedKeepsCountingAndARefusedOneDoesNot() {
    when(judge.send(anyString(), anyList()))
        .thenThrow(new PastReadException("no answer", true, null))
        .thenThrow(new PastReadException("refused", false, null));
    start();
    ai.step();
    assertThat(runs.rows.getFirst().costUsd()).isEqualByComparingTo("0.20");
    start(); // a failed one may be tried again
    ai.step();
    assertThat(runs.rows.getLast().costUsd()).isZero();
    assertThat(runs.rows.getLast().note()).contains("refused");
  }

  @Test
  void refusesDaysTheModelMayRememberAndChoicesItDidNotOffer() {
    assertThatThrownBy(() -> ai.start(ME, "X", DAY, 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ai.start(ME, "X", DAY.minusDays(1), 60))
        .isInstanceOf(IllegalArgumentException.class);
    when(tests.options()).thenReturn(options("5", null, DAY.plusDays(1)));
    assertThat(ai.view(ME, "X", DAY).unavailable()).contains("may remember");
    assertThatThrownBy(this::start).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void stoppingCancelsAndStillTakesInWhatWasAnswered() {
    start();
    ai.step();
    ai.stop(ME, "X", DAY);
    verify(judge).cancel("p1");
    when(judge.collect("p1")).thenReturn(Optional.of(List.of(answer(NOON))));
    ai.step();
    PastDayAiView view = ai.view(ME, "X", DAY);
    assertThat(view.run().status()).isEqualTo(PastDayRun.Status.STOPPED);
    assertThat(view.reads()).hasSize(1);
  }

  private void start() {
    ai.start(ME, "X", DAY, 60);
  }

  private void money(String free, String unavailable) {
    when(tests.options()).thenReturn(options(free, unavailable, LocalDate.of(2026, 7, 1)));
  }

  private static AiTestOptions options(String free, String unavailable, LocalDate cleanFrom) {
    return new AiTestOptions(
        unavailable,
        "m",
        cleanFrom,
        List.of(),
        List.of(),
        List.of(),
        new BigDecimal("0.018"),
        BigDecimal.TWO,
        new BigDecimal(free));
  }

  private static PastAnswer answer(Instant at) {
    return new PastAnswer(
        Long.toString(at.getEpochSecond()),
        FuturesDeskTest.none(List.of()),
        50,
        null,
        false,
        new BigDecimal("0.02"));
  }

  /** Runs kept in a list. */
  private static final class MemoryRuns implements PastDayRepository {
    private final List<PastDayRun> rows = new ArrayList<>();
    private final List<Long> ended = new ArrayList<>();
    private BigDecimal reserved;

    @Override
    public Optional<Long> create(PastDayRun run, Instant at) {
      boolean taken =
          rows.stream()
              .anyMatch(r ->
                  r.status() != PastDayRun.Status.FAILED
                      && r.status() != PastDayRun.Status.STOPPED);
      if (taken) {
        return Optional.empty();
      }
      rows.add(copy(run, rows.size(), run.status(), null, null, null, null, List.of()));
      return Optional.of((long) rows.size() - 1);
    }

    @Override
    public Optional<PastDayRun> newest(UUID userId, String market, LocalDate day) {
      return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getLast());
    }

    @Override
    public List<PastDayRun> waiting() {
      return rows.stream().filter(r -> r.status() == PastDayRun.Status.WAITING).toList();
    }

    @Override
    public List<PastDayRun> open() {
      return rows.stream().filter(r -> r.sentAt() != null && !ended.contains(r.id())).toList();
    }

    @Override
    public boolean reserve(long id, BigDecimal reservedUsd, Instant at) {
      reserved = reservedUsd;
      PastDayRun r = rows.get((int) id);
      set(copy(r, id, PastDayRun.Status.ASKED, null, null, at, null, List.of()));
      return true;
    }

    @Override
    public void sent(long id, String providerId) {
      PastDayRun r = rows.get((int) id);
      set(copy(r, id, r.status(), providerId, null, r.sentAt(), null, List.of()));
    }

    @Override
    public void note(long id, String note) {
      PastDayRun r = rows.get((int) id);
      set(copy(r, id, r.status(), null, null, null, note, List.of()));
    }

    @Override
    public boolean stop(long id) {
      PastDayRun r = rows.get((int) id);
      set(
          copy(
              r, id, PastDayRun.Status.STOPPED, r.providerId(), null, r.sentAt(), null, List.of()));
      return true;
    }

    @Override
    public void end(
        long id,
        PastDayRun.Status status,
        BigDecimal costUsd,
        List<DayAnswer> answers,
        String note,
        Instant at) {
      PastDayRun r = rows.get((int) id);
      ended.add(id);
      set(
          copy(
              r,
              id,
              r.status() == PastDayRun.Status.STOPPED ? r.status() : status,
              r.providerId(),
              costUsd == null ? reserved : costUsd,
              r.sentAt(),
              note,
              answers));
    }

    private void set(PastDayRun run) {
      rows.set((int) run.id(), run);
    }

    private static PastDayRun copy(
        PastDayRun r,
        long id,
        PastDayRun.Status status,
        String provider,
        BigDecimal cost,
        Instant sent,
        String note,
        List<DayAnswer> answers) {
      return new PastDayRun(
          id,
          r.userId(),
          r.market(),
          r.day(),
          r.everyMinutes(),
          r.questions(),
          status,
          r.model(),
          r.version(),
          provider,
          r.expectedUsd(),
          cost,
          sent,
          note,
          answers);
    }
  }
}
