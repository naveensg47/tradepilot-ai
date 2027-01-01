package ai.tradepilot.backtest.aitest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.analysis.pasttest.InstructionVersion;
import ai.tradepilot.analysis.pasttest.PastAnswer;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.analysis.pasttest.PastReadException;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.ailed.AiLedRead;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A test runs step by step, inside the money left beside live trading (ADR-0137). */
class AiTestServiceTest {

  private static final UUID ME = UUID.randomUUID();
  private static final int DAYS = 66;
  private static final AiTestRequest TEN = new AiTestRequest(null, 10, List.of("live", "new"));

  /** Shared by the tests because it is slow to build; released afterwards because it is large. */
  private static PastMarket market;

  private final MemoryAiTests tests = new MemoryAiTests();
  private final FakeJudge judge = new FakeJudge();
  private final DailyAiBudget budget = mock(DailyAiBudget.class);
  private final AiLedRead live = mock(AiLedRead.class);
  private final AtomicReference<BigDecimal> liveSpent = new AtomicReference<>(BigDecimal.ZERO);
  private final PastInputsLoader inputs = mock(PastInputsLoader.class);
  private final SignalFinder signals = mock(SignalFinder.class);
  private AiTestService service;

  @BeforeAll
  static void buildMarket() {
    market = PastFixtures.market(PastFixtures.walk(DAYS, 11), PastFixtures.NO_COSTS);
  }

  @AfterAll
  static void releaseMarket() {
    market = null;
  }

  @BeforeEach
  void setUp() {
    PastMarketLoader loader = mock(PastMarketLoader.class);
    when(loader.load(eq(PastFixtures.GOLD), any(), any())).thenReturn(market);
    when(budget.status())
        .thenAnswer(i ->
            new AiBudgetStatus(
                BigDecimal.TEN,
                liveSpent.get().add(tests.spent()),
                0,
                BigDecimal.ZERO,
                new BigDecimal("0.05")));
    when(live.settings()).thenReturn(AiLedSettings.defaults());
    when(live.costOfRestToday(any(), any())).thenReturn(BigDecimal.ZERO);
    MarketHours hours = mock(MarketHours.class);
    when(hours.closedReason(any(), any())).thenReturn(Optional.empty());
    service =
        new AiTestService(
            tests,
            judge,
            loader,
            inputs,
            signals,
            budget,
            live,
            hours,
            new MarketDataProperties(
                true, List.of(PastFixtures.GOLD), List.of("5m"), 90, Duration.ofSeconds(15), 2),
            settings(),
            Clock.fixed(PastFixtures.START.plus(Duration.ofDays(DAYS)), ZoneOffset.UTC));
    service.destroy(); // steps are taken by hand
  }

  @AfterEach
  void tearDown() {
    service.destroy();
  }

  @Test
  void asksEveryVersionTheSameMomentsAndScoresTheAnswers() {
    begin(TEN);

    service.step();
    assertThat(tests.rows).hasSize(20);
    assertThat(judge.open).hasSize(3);
    assertThat(judge.open.values()).allMatch(g -> g.size() <= 5);

    judge.answer = true;
    service.step();
    service.step();
    service.step();

    assertThat(tests.test.status()).isEqualTo(AiTestStatus.DONE);
    assertThat(tests.count("ANSWERED")).isEqualTo(20);
    assertThat(tests.spent()).isEqualByComparingTo("0.60"); // 20 answers at 3 cents
    Scoreboard board = service.scoreboard(ME);
    assertThat(board.versions())
        .extracting(Scoreboard.VersionResult::answers)
        .containsExactly(10, 10, 0);
    assertThat(board.comparisons().getFirst().moments()).isEqualTo(10);
  }

  @Test
  void onlyTheVersionThatIsShownOtherMarketsGetsThem() {
    when(inputs.load(any(), any(), any()))
        .thenReturn(new PastInputs(PastFixtures.INSTRUMENT, fundingEveryHour(), List.of(), null));
    begin(new AiTestRequest(null, 10, List.of("live", "wide")));
    judge.answer = true;
    for (int i = 0; i < 5; i++) {
      service.step();
    }

    assertThat(judge.sentWith("live")).hasSize(10).allMatch(q -> q.request().derivatives() == null);
    assertThat(judge.sentWith("wide"))
        .hasSize(10)
        .allMatch(q -> q.request().derivatives().fundingRatePct().signum() > 0);
    verify(inputs, times(1)).load(any(), any(), any());
  }

  @Test
  void chartsAloneNeedNoOtherMarkets() {
    begin(TEN);
    service.step();

    verifyNoInteractions(inputs);
  }

  @Test
  void missingOtherMarketsEndTheTestBeforeAnythingIsAsked() {
    when(inputs.load(any(), any(), any())).thenThrow(new IllegalStateException("no prices"));
    begin(new AiTestRequest(null, 10, List.of("wide")));
    service.step();

    assertThat(tests.test.status()).isEqualTo(AiTestStatus.FAILED);
    assertThat(judge.asked()).isZero();
  }

  @Test
  void aNewVersionIsAskedAboutKnownMomentsFirst() {
    Instant known = Instant.parse("2026-08-20T10:15:00Z");
    tests.known = List.of(known, known.plus(Duration.ofDays(2)));
    begin(new AiTestRequest(null, 10, List.of("new")));
    service.step();

    assertThat(tests.rows.values())
        .extracting(r -> r.question.at())
        .hasSize(10)
        .doesNotHaveDuplicates()
        .containsAll(tests.known);
  }

  @Test
  void asksAboutSignalsOfStrategiesAsLiveTradingDoes() {
    when(inputs.load(any(), any(), any()))
        .thenReturn(new PastInputs(PastFixtures.INSTRUMENT, fundingEveryHour(), List.of(), null));
    AdoptedStrategy strategy =
        new AdoptedStrategy(
            5,
            PastFixtures.GOLD,
            TradingStyle.INTRADAY,
            SetupFamily.EMA_CROSS,
            Timeframe.H1,
            Map.of("fast", 9, "slow", 21),
            new BigDecimal("10"),
            new BigDecimal("20"),
            BigDecimal.ZERO,
            24,
            "abc",
            null);
    Instant at = Instant.parse("2026-08-20T10:00:00Z");
    when(signals.find(
            eq(ME), eq(PastFixtures.GOLD), any(), eq(10), any(), any(), any(), any(), any()))
        .thenAnswer(i -> {
          PastSignal signal = new PastSignal(strategy, Direction.LONG, 1.9);
          BiPredicate<PastSignal, Instant> usable = i.getArgument(6);
          assertThat(usable.test(signal, at)).isTrue();
          assertThat(usable.test(signal, at.plusSeconds(60))).as("no candle closed").isFalse();
          return List.of(new SignalFinder.Found(at, signal));
        });
    begin(new AiTestRequest(null, 10, null, true));
    judge.answer = true;
    service.step();
    service.step();
    service.step();

    var asked = judge.sentWith("signals").getFirst().request();
    assertThat(asked.timeframe()).isEqualTo(Timeframe.H1);
    assertThat(asked.candidate().direction()).isEqualTo(Direction.LONG);
    assertThat(asked.candidate().entry().subtract(asked.candidate().stop()))
        .isEqualByComparingTo("10");
    assertThat(asked.derivatives()).isNotNull();
    assertThat(asked.brief()).isNull();
    assertThat(tests.test.status()).isEqualTo(AiTestStatus.DONE);
    // The fake AI says "no trade", so the winner was turned down.
    Scoreboard.Veto veto = service.scoreboard(ME).veto();
    assertThat(veto.rejected()).isEqualTo(1);
    assertThat(veto.rejectedR()).isEqualTo(1.9);
    assertThat(service.scoreboard(ME).versions())
        .extracting(Scoreboard.VersionResult::answers)
        .containsOnly(0);
  }

  @Test
  void strategiesWithoutPastSignalsEndTheTest() {
    when(inputs.load(any(), any(), any()))
        .thenReturn(new PastInputs(PastFixtures.INSTRUMENT, List.of(), List.of(), null));
    begin(new AiTestRequest(null, 10, null, true));
    service.step();

    assertThat(tests.test.status()).isEqualTo(AiTestStatus.FAILED);
    assertThat(tests.test.note()).contains("no past signals left");
  }

  /** A small funding rate for the whole period. */
  private static List<Candle> fundingEveryHour() {
    return IntStream.range(0, DAYS * 24)
        .mapToObj(i ->
            PastFixtures.candle(
                Timeframe.H1, PastFixtures.START.plus(Duration.ofHours(i)), 0.01, 0.01, 0.01, 0.01))
        .toList();
  }

  @Test
  void neverSendsMoreThanTheMoneyLeftToday() {
    // Live reads may use $9 of $10; $8.45 is gone, so 55 cents are left: 5 answers at 10 cents.
    liveSpent.set(new BigDecimal("8.45"));
    begin(TEN);
    service.step();
    assertThat(judge.asked()).isEqualTo(5);
    assertThat(liveSpent.get().add(tests.spent())).isLessThanOrEqualTo(new BigDecimal("9"));

    // Live reads still ahead today are kept too, with some room.
    judge.answer = true;
    when(live.costOfRestToday(any(), any())).thenReturn(new BigDecimal("0.40"));
    service.step();
    assertThat(judge.asked()).isEqualTo(5);
    assertThat(tests.test.status()).isEqualTo(AiTestStatus.RUNNING);
    assertThat(tests.test.note()).contains("kept for live trading");
  }

  @Test
  void endsRatherThanCostMoreThanPromised() {
    judge.price = new BigDecimal("0.10");
    begin(TEN); // estimated 20 x $0.04 = $0.80, so $1.60 at most
    judge.answer = true;
    for (int i = 0; i < 8; i++) {
      service.step();
    }

    assertThat(tests.test.status()).isEqualTo(AiTestStatus.DONE);
    assertThat(tests.test.note()).contains("most it was allowed to cost");
    assertThat(tests.spent()).isLessThanOrEqualTo(new BigDecimal("1.60"));
    assertThat(tests.count("ANSWERED")).isEqualTo(16);
  }

  @Test
  void aCutOffSendKeepsCountingAndItsQuestionsAreAskedAgain() {
    begin(TEN);
    service.step();
    // The app stops between storing a group and hearing back from the AI service.
    tests.sent(1, null);
    BigDecimal before = tests.spent();

    service.step();

    assertThat(tests.groups.getFirst().ended).isTrue();
    assertThat(tests.groups.getFirst().cost).isPositive();
    assertThat(tests.spent()).isGreaterThan(before);
    assertThat(tests.count("ASKED") + tests.count("WAITING")).isEqualTo(20);
  }

  @Test
  void givesUpWhenTheAiCannotBeAsked() {
    begin(TEN);
    judge.refuse = new PastReadException("Claude API error 400 (billing)", false, null);
    for (int i = 0; i < 3; i++) {
      service.step();
    }

    assertThat(tests.test.status()).isEqualTo(AiTestStatus.FAILED);
    assertThat(tests.test.note()).contains("billing");
    assertThat(tests.spent()).as("a refused group costs nothing").isZero();
  }

  @Test
  void stoppingCancelsWhatIsOpenAndAsksNothingMore() {
    begin(TEN);
    service.step();
    int asked = judge.asked();

    service.stop(ME, 1);
    service.step();

    assertThat(judge.cancelled).hasSize(3);
    assertThat(judge.asked()).isEqualTo(asked);
    assertThat(tests.test.status()).isEqualTo(AiTestStatus.STOPPED);
  }

  @Test
  void unansweredQuestionsAreAskedAgain() {
    begin(TEN);
    judge.answer = true;
    judge.expireFirst = true;
    for (int i = 0; i < 6; i++) {
      service.step();
    }

    assertThat(tests.count("ANSWERED")).isEqualTo(20);
    assertThat(judge.asked()).isGreaterThan(20);
  }

  @Test
  void refusesWhatMakesNoSenseAndModelsThatMayRemember() {
    assertThatThrownBy(() -> service.resolve(new AiTestRequest(List.of("DOGE"), 10, null)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.resolve(new AiTestRequest(null, 11, null)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.resolve(new AiTestRequest(null, 10, List.of("x"))))
        .isInstanceOf(IllegalArgumentException.class);

    judge.model = "claude-unknown";
    assertThat(service.options().unavailable()).contains("may remember past prices");
    assertThatThrownBy(() -> service.start(ME, TEN)).isInstanceOf(IllegalStateException.class);
  }

  /** Stores a test like {@code start}, without the background worker. */
  private void begin(AiTestRequest request) {
    BigDecimal estimate = new BigDecimal("0.80");
    tests.create(
        ME,
        service.resolve(request),
        judge.model(),
        estimate,
        estimate.multiply(AiTestService.MAX_COST_FACTOR),
        Instant.EPOCH);
  }

  private static AiTestSettings settings() {
    AiTestSettings d = AiTestSettings.defaults();
    return new AiTestSettings(
        true,
        // Leaves the first weeks as history for the indicators.
        Map.of("claude-opus-5-5", LocalDate.of(2026, 8, 10)),
        List.of(10),
        d.minGap(),
        5,
        3,
        d.liveReserve(),
        d.estimatedDollarsPerRead(),
        d.maxHold(),
        d.randomEntries(),
        d.randomWithin());
  }

  /** Plays the AI service: ten cents at most, three cents in fact. */
  private static final class FakeJudge implements PastReadJudge {
    private final Map<String, List<PastQuestion>> open = new HashMap<>();
    private final List<String> cancelled = new ArrayList<>();
    private String model = "claude-opus-5-5";
    private BigDecimal price = new BigDecimal("0.03");
    private boolean answer;
    private boolean expireFirst;
    private PastReadException refuse;

    private final Map<String, List<PastQuestion>> byVersion = new HashMap<>();

    List<PastQuestion> sentWith(String tag) {
      return byVersion.getOrDefault(tag, List.of());
    }

    int asked() {
      return open.values().stream().mapToInt(List::size).sum();
    }

    @Override
    public boolean enabled() {
      return true;
    }

    @Override
    public String model() {
      return model;
    }

    @Override
    public List<InstructionVersion> versions() {
      return List.of(
          new InstructionVersion("live", "Live", "", true, false),
          new InstructionVersion("new", "New", "", false, false),
          new InstructionVersion("wide", "Wide", "", false, true));
    }

    @Override
    public InstructionVersion signalVersion() {
      return new InstructionVersion("signals", "Signals", "", true, true);
    }

    @Override
    public InstructionVersion indexDayVersion() {
      return new InstructionVersion("index", "Index", "", false, false);
    }

    @Override
    public BigDecimal worstCost(String tag, PastQuestion question) {
      return new BigDecimal("0.10");
    }

    @Override
    public String send(String tag, List<PastQuestion> questions) {
      if (refuse != null) {
        throw refuse;
      }
      String id = "g" + open.size();
      open.put(id, questions);
      byVersion.computeIfAbsent(tag, t -> new ArrayList<>()).addAll(questions);
      return id;
    }

    @Override
    public Optional<List<PastAnswer>> collect(String groupId) {
      if (!answer) {
        return Optional.empty();
      }
      boolean expire = expireFirst;
      expireFirst = false;
      return Optional.of(
          open.get(groupId).stream()
              .map(q ->
                  expire
                      ? PastAnswer.unusable(q.key(), "late", true, BigDecimal.ZERO)
                      : new PastAnswer(q.key(), noTrade(), 60, null, false, price))
              .toList());
    }

    @Override
    public void cancel(String groupId) {
      cancelled.add(groupId);
    }

    private static SetupJudgement noTrade() {
      return new SetupJudgement(false, null, SetupType.NONE, 1, "", "quiet", List.of(), null);
    }
  }
}
