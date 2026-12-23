package ai.tradepilot.signal.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.ask.ChartAnswer;
import ai.tradepilot.analysis.ask.ChartAnswerer;
import ai.tradepilot.analysis.ask.ChartQuestionRequest;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.marketdata.MarketDataProperties;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The limits of "Ask the AI", what is sent along and what is stored (ADR-0125). */
class AskServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
  private static final UUID ME = UUID.randomUUID();
  private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
  private static final AiCallInfo CALL = new AiCallInfo("claude-opus-5-5", 5000, 300, 3000);

  private final ChartFacts facts = mock(ChartFacts.class);
  private final ChartAnswerer ai = mock(ChartAnswerer.class);
  private final DailyAiBudget budget = mock(DailyAiBudget.class);
  private final MarketDataProperties markets = mock(MarketDataProperties.class);
  private final InMemoryQuestions stored = new InMemoryQuestions();

  @BeforeEach
  void setUp() {
    when(markets.symbols()).thenReturn(List.of("BTCUSD", "XAUTUSD"));
    when(facts.write(any(), any(), any(), any()))
        .thenReturn(new ChartFacts.Written("the facts", new BigDecimal("3631.5")));
    when(ai.answer(any())).thenReturn(answer("Sellers wait at 3640.", "0.026"));
    spentByReads("1.00");
  }

  @Test
  void answersAndStoresTheQuestionWithItsCost() {
    ChartQuestion q = service("0.50").ask(ME, "xautusd", "  Why wait\nfor 3638? ", INDIA);

    assertThat(q.question()).isEqualTo("Why wait for 3638?");
    assertThat(q.answer()).isEqualTo("Sellers wait at 3640.");
    assertThat(stored.rows)
        .singleElement()
        .satisfies(r -> {
          assertThat(r.symbol()).isEqualTo("XAUTUSD");
          assertThat(r.price()).isEqualByComparingTo("3631.5");
          assertThat(r.costDollars()).isEqualByComparingTo("0.026");
          assertThat(r.inputTokens()).isEqualTo(5000);
        });
    verify(facts).write(ME, "XAUTUSD", NOW, INDIA);
  }

  @Test
  void sendsTheRecentQuestionsOldestFirst() {
    stored.rows.add(row("XAUTUSD", "too old", NOW.minus(Duration.ofHours(2)), "0.02"));
    stored.rows.add(row("XAUTUSD", "first", NOW.minusSeconds(600), "0.02"));
    stored.rows.add(row("BTCUSD", "other chart", NOW.minusSeconds(500), "0.02"));
    stored.rows.add(row("XAUTUSD", "second", NOW.minusSeconds(60), "0.02"));

    service("0.50").ask(ME, "XAUTUSD", "And if it breaks?", INDIA);

    ArgumentCaptor<ChartQuestionRequest> sent = ArgumentCaptor.forClass(ChartQuestionRequest.class);
    verify(ai).answer(sent.capture());
    assertThat(sent.getValue().earlier())
        .extracting(ChartQuestionRequest.Turn::question)
        .containsExactly("first", "second");
    assertThat(sent.getValue().question()).isEqualTo("And if it breaks?");
  }

  @Test
  void refusesOnceTheAllowanceIsSpentWithoutCallingTheAi() {
    stored.rows.add(row("BTCUSD", "a", NOW.minusSeconds(600), "0.50"));

    assertRefused(service("0.50"), AskRefusedException.Reason.LIMIT);
    verifyNoInteractions(ai);
  }

  @Test
  void yesterdaysQuestionsDoNotCount() {
    stored.rows.add(row("BTCUSD", "a", NOW.minus(Duration.ofHours(11)), "0.50"));

    assertThat(service("0.50").ask(ME, "BTCUSD", "Why?", INDIA).answer()).isNotBlank();
  }

  @Test
  void aBilledCallWithoutAnAnswerStillCounts() {
    when(ai.answer(any()))
        .thenReturn(ChartAnswer.unavailable("cut off", CALL, new BigDecimal("0.08")));

    assertRefused(service("0.50"), AskRefusedException.Reason.UNAVAILABLE);
    assertThat(stored.rows).singleElement().satisfies(r -> assertThat(r.answer()).isNull());
    assertThat(service("0.50").conversation(ME, "XAUTUSD")).isEmpty();
  }

  @Test
  void aFailedCallIsNotStored() {
    when(ai.answer(any()))
        .thenReturn(
            ChartAnswer.unavailable(
                "Claude request failed", new AiCallInfo("m", 0, 0, 5), BigDecimal.ZERO));

    assertRefused(service("0.50"), AskRefusedException.Reason.UNAVAILABLE);
    assertThat(stored.rows).isEmpty();
  }

  @Test
  void thePaidAnswerIsShownEvenWhenStoringFails() {
    stored.failing = true;

    assertThat(service("0.50").ask(ME, "XAUTUSD", "Why?", INDIA).answer()).isNotBlank();
  }

  @Test
  void rejectsEmptyLongAndUnknown() {
    AskService service = service("0.50");
    assertThatThrownBy(() -> service.ask(ME, "XAUTUSD", " \n ", INDIA))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.ask(ME, "XAUTUSD", "x".repeat(301), INDIA))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.ask(ME, "ETHUSD", "Why?", INDIA))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(ai);
  }

  @Test
  void answersOneQuestionAtATime() throws Exception {
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    when(ai.answer(any()))
        .thenAnswer(i -> {
          started.countDown();
          release.await(5, TimeUnit.SECONDS);
          return answer("ok", "0.02");
        });
    AskService service = service("0.50");
    CompletableFuture<ChartQuestion> first =
        CompletableFuture.supplyAsync(() -> service.ask(ME, "XAUTUSD", "Why?", INDIA));
    assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

    assertRefused(service, AskRefusedException.Reason.BUSY);
    release.countDown();
    assertThat(first.get(5, TimeUnit.SECONDS).answer()).isEqualTo("ok");
    assertThat(stored.rows).hasSize(1);
  }

  @Test
  void countsTheQuestionsLeftByTheTighterLimit() {
    assertThat(service("0.30").questionsLeft()).as("estimate of $0.03 each").isEqualTo(10);

    stored.rows.add(row("BTCUSD", "a", NOW.minusSeconds(60), "0.05"));
    assertThat(service("0.30").questionsLeft()).as("today's average").isEqualTo(5);

    spentByReads("4.90");
    assertThat(service("0.30").questionsLeft()).as("little left of the AI cap").isEqualTo(2);

    spentByReads("5.00");
    assertThat(service("0.30").questionsLeft()).isZero();
  }

  /** Sets what the whole app spent on AI today. */
  private void spentByReads(String dollars) {
    when(budget.status())
        .thenReturn(
            new AiBudgetStatus(
                new BigDecimal("5"), new BigDecimal(dollars), 40, new BigDecimal("0.03")));
  }

  /** Asks a question and checks the refusal. */
  private static void assertRefused(AskService service, AskRefusedException.Reason reason) {
    assertThatThrownBy(() -> service.ask(ME, "XAUTUSD", "Why?", INDIA))
        .isInstanceOfSatisfying(
            AskRefusedException.class, e -> assertThat(e.reason()).isEqualTo(reason));
  }

  private AskService service(String allowance) {
    return new AskService(
        new AskSettings(
            true, new BigDecimal(allowance), new BigDecimal("0.03"), Duration.ofHours(1), 3),
        facts,
        ai,
        stored,
        budget,
        markets,
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private static ChartAnswer answer(String text, String cost) {
    return new ChartAnswer(text, "A close above 3642.", CALL, new BigDecimal(cost), null);
  }

  private static ChartQuestion row(String symbol, String question, Instant at, String cost) {
    return new ChartQuestion(
        null,
        ME,
        symbol,
        at,
        null,
        question,
        "answer",
        null,
        "v1",
        "m",
        1,
        1,
        new BigDecimal(cost));
  }

  /** The repository kept in memory. */
  private static final class InMemoryQuestions implements ChartQuestionRepository {
    private final List<ChartQuestion> rows = new ArrayList<>();
    private boolean failing;

    @Override
    public void save(ChartQuestion question) {
      if (failing) {
        throw new IllegalStateException("database down");
      }
      rows.add(question);
    }

    @Override
    public List<ChartQuestion> answered(UUID userId, String symbol, Instant since, int limit) {
      return rows.stream()
          .filter(r -> r.userId().equals(userId) && r.symbol().equals(symbol))
          .filter(r -> r.answer() != null && !r.askedAt().isBefore(since))
          .sorted(Comparator.comparing(ChartQuestion::askedAt).reversed())
          .limit(limit)
          .toList();
    }

    @Override
    public Spent spentSince(Instant since) {
      List<ChartQuestion> in = rows.stream().filter(r -> !r.askedAt().isBefore(since)).toList();
      return new Spent(
          in.size(),
          in.stream().map(ChartQuestion::costDollars).reduce(BigDecimal.ZERO, BigDecimal::add));
    }
  }
}
