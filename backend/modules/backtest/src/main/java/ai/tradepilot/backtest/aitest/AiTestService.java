package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.analysis.pasttest.InstructionVersion;
import ai.tradepilot.analysis.pasttest.PastAnswer;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.analysis.pasttest.PastReadException;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.ailed.AiLedRead;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Runs a test of the AI on past markets (ADR-0137): prepare, ask in groups, score, until every
 * question is answered.
 *
 * <p>A test is a row in the database that is moved on one step a minute, so a restart simply
 * carries on. Money first: a group is stored at the most it can cost before it is sent, and it is
 * sent only while that fits beside the live reads still ahead today. Otherwise the test waits. It
 * cannot place an order or change the live instructions; it has no access to either.
 */
@Service
public class AiTestService implements DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(AiTestService.class);

  /** A test ends rather than cost more than its estimate times this. */
  static final BigDecimal MAX_COST_FACTOR = BigDecimal.TWO;

  /** Answers needed before their average replaces the configured estimate. */
  private static final int MEASURED_AFTER = 40;

  /** Groups that may fail to reach the AI service before the test gives up. */
  private static final int MAX_UNSENT = 3;

  /** The AI service answers within a day; after this a group is given up. */
  private static final Duration GIVE_UP_AFTER = Duration.ofDays(3);

  /** Longest a waiting trade may wait for its price, plus some slack. */
  private static final Duration WAITING_TRADES = Duration.ofHours(12);

  private final AiTestRepository tests;
  private final PastReadJudge judge;
  private final PastMarketLoader loader;
  private final PastInputsLoader inputsLoader;
  private final SignalFinder signals;
  private final DailyAiBudget budget;
  private final AiLedRead liveReads;
  private final MarketHours hours;
  private final MarketDataProperties marketData;
  private final AiTestSettings settings;
  private final Clock clock;
  private final ReadScorer scorer;

  /** Loaded markets of the running test; used by the worker thread only. */
  private final Map<String, PastMarket> markets = new HashMap<>();

  /** Their funding and other markets, loaded only when a version is shown them. */
  private final Map<String, PastInputs> inputs = new HashMap<>();

  private final AtomicBoolean queued = new AtomicBoolean();
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ai-test");
        t.setDaemon(true);
        return t;
      });

  /**
   * @param tests stored tests
   * @param judge asks the AI
   * @param loader loads past candles
   * @param inputsLoader loads past funding and other markets
   * @param signals finds past signals of the user's strategies
   * @param budget today's AI spending
   * @param liveReads the live reads still ahead today
   * @param hours when each market can be traded
   * @param marketData markets followed
   * @param settings sizes and limits
   * @param clock time source
   */
  public AiTestService(
      AiTestRepository tests,
      PastReadJudge judge,
      PastMarketLoader loader,
      PastInputsLoader inputsLoader,
      SignalFinder signals,
      DailyAiBudget budget,
      AiLedRead liveReads,
      MarketHours hours,
      MarketDataProperties marketData,
      AiTestSettings settings,
      Clock clock) {
    this.tests = tests;
    this.judge = judge;
    this.loader = loader;
    this.inputsLoader = inputsLoader;
    this.signals = signals;
    this.budget = budget;
    this.liveReads = liveReads;
    this.hours = hours;
    this.marketData = marketData;
    this.settings = settings;
    this.clock = clock;
    this.scorer = new ReadScorer(settings, this::open);
  }

  /** What can be tested and what it would cost. */
  public AiTestOptions options() {
    LocalDate from = settings.cleanFrom(judge.model()).orElse(null);
    return new AiTestOptions(
        unavailable().orElse(null),
        judge.model(),
        from,
        marketData.symbols(),
        judge.versions(),
        settings.sizes().stream()
            .map(n -> new AiTestOptions.Size(n, Scoreboard.provablePct(n)))
            .toList(),
        dollarsPerRead(),
        MAX_COST_FACTOR,
        freeToday().max(BigDecimal.ZERO).setScale(2, RoundingMode.DOWN));
  }

  /**
   * Starts a test.
   *
   * @param userId who starts it
   * @param request what to test
   * @return the stored test
   * @throws IllegalArgumentException when the request makes no sense
   * @throws IllegalStateException when tests are not possible now
   * @throws AiTestBusyException when one is running
   */
  public AiTest start(UUID userId, AiTestRequest request) {
    unavailable()
        .ifPresent(why -> {
          throw new IllegalStateException(why);
        });
    AiTestRequest resolved = resolve(request);
    if (tests.active().isPresent()) {
      throw new AiTestBusyException();
    }
    BigDecimal estimated =
        dollarsPerRead()
            .multiply(BigDecimal.valueOf((long) resolved.moments() * resolved.versions().size()))
            .setScale(2, RoundingMode.CEILING);
    long id;
    try {
      id =
          tests.create(
              userId,
              resolved,
              judge.model(),
              estimated,
              estimated.multiply(MAX_COST_FACTOR),
              clock.instant());
    } catch (DuplicateKeyException e) {
      throw new AiTestBusyException(); // a second click won the race
    }
    log.info("AI test {} started: {}, about ${}", id, resolved, estimated.toPlainString());
    wake();
    return tests.find(userId, id).orElseThrow();
  }

  /**
   * Stops a running test; answers already in keep counting.
   *
   * @param userId who started it
   * @param id the test
   * @return the test, or empty when the user has no such test
   */
  public Optional<AiTest> stop(UUID userId, long id) {
    Optional<AiTest> test = tests.find(userId, id);
    if (test.isEmpty()) {
      return test;
    }
    if (tests.finish(id, AiTestStatus.STOPPED, "Stopped by you.", clock.instant())) {
      log.info("AI test {} stopped by the user", id);
      tests.openGroups().stream()
          .filter(g -> g.testId() == id && g.providerId() != null)
          .forEach(g -> judge.cancel(g.providerId()));
    }
    return tests.find(userId, id);
  }

  /**
   * The newest tests.
   *
   * @param userId who started them
   * @param limit how many
   * @return newest first
   */
  public List<AiTest> recent(UUID userId, int limit) {
    return tests.recent(userId, limit);
  }

  /**
   * What all of a user's answers from today's model say.
   *
   * @param userId the user
   * @return the scoreboard
   */
  public Scoreboard scoreboard(UUID userId) {
    return Scoreboard.of(
        judge.versions(),
        tests.scored(userId, judge.model()),
        tests.signalScores(userId, judge.model(), judge.signalVersion().tag()));
  }

  /** Moves the running test on, away from the scheduler's thread; loading candles takes a while. */
  @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
  public void wake() {
    if (!queued.compareAndSet(false, true)) {
      return;
    }
    worker.submit(() -> {
      queued.set(false);
      try {
        step();
      } catch (RuntimeException e) {
        log.error("AI test step failed; trying again in a minute", e);
      }
    });
  }

  /** Stops the worker on shutdown; the next start carries on. */
  @Override
  public void destroy() {
    worker.shutdownNow();
  }

  /** One step: take in answers, then prepare or ask on. */
  void step() {
    List<AiTestGroup> open = tests.openGroups();
    for (AiTestGroup group : open) {
      takeIn(group);
    }
    Optional<AiTest> active = tests.active();
    if (active.isEmpty()) {
      if (tests.openGroups().isEmpty()) {
        markets.clear();
        inputs.clear();
      }
      return;
    }
    AiTest test = active.get();
    if (!test.model().equals(judge.model())) {
      end(test, AiTestStatus.FAILED, "The AI model was changed while the test was running.");
      return;
    }
    if (test.status() == AiTestStatus.PREPARING) {
      try {
        prepare(test);
      } catch (RuntimeException e) {
        log.error("AI test {} could not be prepared", test.id(), e);
        end(test, AiTestStatus.FAILED, "The past prices could not be loaded. Try again later.");
        return;
      }
    }
    try {
      tests.active().filter(t -> t.status() == AiTestStatus.RUNNING).ifPresent(this::ask);
    } catch (RuntimeException e) {
      tests.note(test.id(), "The next questions could not be prepared; trying again");
      throw e;
    }
  }

  /** Draws the moments of a new test. */
  private void prepare(AiTest test) {
    Instant from = cleanStart();
    Instant to = clock.instant().minus(settings.maxHold()).minus(WAITING_TRADES);
    List<String> symbols = test.request().symbols();
    Random random = new Random(test.id());
    List<Drawn> drawn = new ArrayList<>();
    for (int i = 0; i < symbols.size(); i++) {
      String symbol = symbols.get(i);
      PastMarket market = market(symbol, line -> tests.note(test.id(), line));
      if (test.request().versions().stream().anyMatch(this::shownOtherMarkets)) {
        inputs(market, line -> tests.note(test.id(), line));
      }
      if (test.request().asksAboutSignals()) {
        drawn.addAll(drawSignals(test, market, i, random));
        continue;
      }
      tests.note(test.id(), "Choosing past moments of " + symbol);
      int count = share(test.request(), i);
      // Moments other versions answered come first, so old and new can be compared for less money.
      List<Instant> known =
          new ArrayList<>(
              tests.newTo(test.userId(), symbol, test.model(), test.request().versions()));
      Collections.shuffle(known, random);
      known = known.subList(0, Math.min(count, known.size()));
      known.forEach(at -> drawn.add(new Drawn(symbol, at)));
      MomentPicker.pick(
              from,
              to,
              count - known.size(),
              settings.minGap(),
              tests.usedMoments(symbol, test.model()),
              at -> open(symbol, at) && market.read(at).isPresent(),
              random)
          .forEach(at -> drawn.add(new Drawn(symbol, at)));
    }
    if (drawn.isEmpty()) {
      end(
          test,
          AiTestStatus.FAILED,
          test.request().asksAboutSignals()
              ? "Your strategies have no past signals left that were not asked yet."
              : "There are no past moments left that were not asked yet.");
      return;
    }
    // Shuffled, so a test that ends early still covers the whole period.
    Collections.shuffle(drawn, random);
    List<AiTestQuestion> questions = new ArrayList<>();
    for (Drawn d : drawn) {
      for (String version : test.request().versions()) {
        questions.add(new AiTestQuestion(0, test.id(), d.symbol(), d.at(), version, d.signal()));
      }
    }
    tests.begin(test.id(), questions);
    log.info("AI test {}: {} moments, {} questions", test.id(), drawn.size(), questions.size());
  }

  /**
   * A drawn moment.
   *
   * @param symbol the market
   * @param at the candle close
   * @param signal the strategy's signal there, or {@code null}
   */
  private record Drawn(String symbol, Instant at, PastSignal signal) {

    /** A moment for the AI's own read. */
    Drawn(String symbol, Instant at) {
      this(symbol, at, null);
    }
  }

  /** A market's share of the moments; the rest of an uneven split goes to the first markets. */
  private static int share(AiTestRequest request, int index) {
    int markets = request.symbols().size();
    return request.moments() / markets + (index < request.moments() % markets ? 1 : 0);
  }

  /** Draws past signals of the user's strategies on one market (ADR-0142). */
  private List<Drawn> drawSignals(AiTest test, PastMarket market, int index, Random random) {
    String symbol = market.symbol();
    tests.note(test.id(), "Finding past signals of your strategies on " + symbol);
    return signals
        .find(
            test.userId(),
            symbol,
            cleanStart(),
            share(test.request(), index),
            settings.minGap(),
            tests.usedSignals(symbol, test.model()),
            (signal, at) -> open(symbol, at) && market.signal(signal, at).isPresent(),
            random,
            line -> tests.note(test.id(), line))
        .stream()
        .map(f -> new Drawn(symbol, f.at(), f.signal()))
        .toList();
  }

  /** Sends groups while money and the number of open groups allow it. */
  private void ask(AiTest test) {
    int open = (int) tests.openGroups().stream().filter(g -> g.testId() == test.id()).count();
    while (open < settings.groupsAtOnce()) {
      List<AiTestQuestion> waiting = tests.waiting(test.id());
      if (waiting.isEmpty()) {
        if (open == 0) {
          end(test, AiTestStatus.DONE, null);
        } else {
          tests.note(test.id(), "Waiting for the last answers");
        }
        return;
      }
      Optional<AiTest> fresh = tests.find(test.userId(), test.id());
      if (fresh.isEmpty() || !fresh.get().status().active()) {
        return; // stopped meanwhile
      }
      BigDecimal left = fresh.get().maxUsd().subtract(fresh.get().spentUsd());
      BigDecimal today = freeToday();
      Group group = group(waiting, left.min(today));
      if (group.questions().isEmpty()) {
        if (group.dropped()) {
          continue; // the first questions could not be rebuilt; look at the next ones
        }
        if (open > 0) {
          tests.note(test.id(), "Waiting for answers");
        } else if (left.compareTo(today) < 0) {
          end(test, AiTestStatus.DONE, "Ended early: it reached the most it was allowed to cost.");
        } else {
          tests.note(
              test.id(),
              "Waiting: today's AI budget is kept for live trading. The test carries on by itself"
                  + " when there is room, usually at the weekend.");
        }
        return;
      }
      if (!send(test, group)) {
        return;
      }
      open++;
    }
    tests.note(test.id(), "Waiting for answers");
  }

  /**
   * Questions to send together.
   *
   * @param version their instructions
   * @param asked the stored questions
   * @param questions the same with their facts
   * @param worst the most they can cost
   * @param dropped {@code true} when some could not be rebuilt and were given up
   */
  private record Group(
      String version,
      List<AiTestQuestion> asked,
      List<PastQuestion> questions,
      BigDecimal worst,
      boolean dropped) {}

  /** The next questions with the same instructions that fit the money left. */
  private Group group(List<AiTestQuestion> waiting, BigDecimal money) {
    String version = waiting.getFirst().version();
    List<AiTestQuestion> asked = new ArrayList<>();
    List<PastQuestion> questions = new ArrayList<>();
    BigDecimal worst = BigDecimal.ZERO;
    boolean dropped = false;
    for (AiTestQuestion q : waiting) {
      if (!q.version().equals(version)) {
        continue;
      }
      if (asked.size() == settings.groupSize()) {
        break;
      }
      PastMarket market = market(q.symbol(), line -> {});
      var facts = q.signal() == null ? market.read(q.at()) : market.signal(q.signal(), q.at());
      if (facts.isEmpty()) {
        tests.failed(q.id(), "The past prices of this moment are incomplete");
        dropped = true;
        continue;
      }
      SetupRequest shown =
          shownOtherMarkets(version)
              ? inputs(market, line -> {}).addTo(facts.get(), q.at())
              : facts.get();
      PastQuestion question = new PastQuestion("q" + q.id(), shown);
      BigDecimal more = worst.add(judge.worstCost(version, question));
      if (more.compareTo(money) > 0) {
        break;
      }
      worst = more;
      asked.add(q);
      questions.add(question);
    }
    return new Group(version, asked, questions, worst, dropped);
  }

  /** Stores a group, then sends it; {@code false} when it did not arrive. */
  private boolean send(AiTest test, Group group) {
    long id = tests.openGroup(test.id(), group.asked(), group.worst(), clock.instant());
    try {
      tests.sent(id, judge.send(group.version(), group.questions()));
      log.info(
          "AI test {}: {} question(s) with {} sent, at most ${}",
          test.id(),
          group.questions().size(),
          group.version(),
          group.worst().setScale(2, RoundingMode.HALF_UP).toPlainString());
      return true;
    } catch (PastReadException e) {
      log.warn("AI test {}: group {} not sent: {}", test.id(), id, e.getMessage());
      // When it may have arrived it may be billed, so it keeps counting at its highest cost.
      tests.closeGroup(id, e.maybeSent() ? group.worst() : BigDecimal.ZERO, clock.instant());
      if (tests.unsentGroups(test.id()) >= MAX_UNSENT) {
        end(test, AiTestStatus.FAILED, "The AI could not be asked: " + e.getMessage() + ".");
      } else {
        tests.note(test.id(), "The AI could not be reached; trying again");
      }
      return false;
    }
  }

  /** Scores a group's answers when they are in. */
  private void takeIn(AiTestGroup group) {
    Instant now = clock.instant();
    if (group.providerId() == null) {
      // The app stopped while sending. It may have arrived, so its cost keeps counting.
      log.warn("AI test {}: group {} was cut off while sending", group.testId(), group.id());
      tests.closeGroup(group.id(), group.reservedUsd(), now);
      return;
    }
    Optional<List<PastAnswer>> answers = Optional.empty();
    try {
      answers = judge.collect(group.providerId());
    } catch (PastReadException e) {
      log.warn("AI test {}: answers of group {} not in: {}", group.testId(), group.id(), e);
    }
    if (answers.isEmpty()) {
      if (Duration.between(group.sentAt(), now).compareTo(GIVE_UP_AFTER) > 0) {
        log.warn("AI test {}: group {} given up", group.testId(), group.id());
        tests.closeGroup(group.id(), group.reservedUsd(), now);
      }
      return;
    }
    Map<String, AiTestQuestion> asked =
        tests.questionsOf(group.id()).stream()
            .collect(Collectors.toMap(q -> "q" + q.id(), Function.identity()));
    BigDecimal cost = BigDecimal.ZERO;
    for (PastAnswer answer : answers.get()) {
      cost = cost.add(answer.costDollars());
      AiTestQuestion question = asked.get(answer.key());
      if (question != null) {
        store(question, answer);
      }
    }
    tests.closeGroup(group.id(), cost, now);
    log.info(
        "AI test {}: {} answer(s) in for ${}",
        group.testId(),
        answers.get().size(),
        cost.setScale(2, RoundingMode.HALF_UP).toPlainString());
  }

  /** Scores and stores one answer; one that may be asked again is left for the group's end. */
  private void store(AiTestQuestion question, PastAnswer answer) {
    if (!answer.usable()) {
      if (!answer.askAgain()) {
        tests.failed(question.id(), answer.problem());
      }
      return;
    }
    PastSignal signal = question.signal();
    if (signal != null) {
      boolean agreed = market(question.symbol(), line -> {}).agrees(signal, answer.judgement());
      tests.signalAnswered(
          question.id(), answer.judgement(), new SignalScore(agreed, signal.resultR()));
      return;
    }
    scorer
        .score(
            market(question.symbol(), line -> {}),
            question.at(),
            answer.chanceHigherPct(),
            answer.judgement())
        .ifPresentOrElse(
            score -> tests.answered(question.id(), answer.judgement(), score),
            () -> tests.failed(question.id(), "The prices after this moment are incomplete"));
  }

  /** A market of the running test, loaded once. */
  private PastMarket market(String symbol, Consumer<String> progress) {
    PastMarket known = markets.get(symbol);
    if (known == null) {
      known = loader.load(symbol, cleanStart(), progress);
      markets.put(symbol, known);
    }
    return known;
  }

  /** Funding and other markets of a market, loaded once. */
  private PastInputs inputs(PastMarket market, Consumer<String> progress) {
    PastInputs known = inputs.get(market.symbol());
    if (known == null) {
      known = inputsLoader.load(market, cleanStart(), progress);
      inputs.put(market.symbol(), known);
    }
    return known;
  }

  /** Whether a version of the instructions is shown more than the charts. */
  private boolean shownOtherMarkets(String version) {
    return Stream.concat(judge.versions().stream(), Stream.of(judge.signalVersion()))
        .anyMatch(v -> v.tag().equals(version) && v.otherMarkets());
  }

  private void end(AiTest test, AiTestStatus status, String note) {
    if (tests.finish(test.id(), status, note, clock.instant())) {
      log.info("AI test {} is {}{}", test.id(), status, note == null ? "" : ": " + note);
    }
  }

  /** Whether the autopilot could take a trade at a moment. */
  private boolean open(String symbol, Instant at) {
    return hours.closedReason(symbol, at).isEmpty();
  }

  /** The first moment the model cannot have seen in training. */
  private Instant cleanStart() {
    return settings
        .cleanFrom(judge.model())
        .orElseThrow(() -> new IllegalStateException("No clean dates for " + judge.model()))
        .atStartOfDay(ZoneOffset.UTC)
        .toInstant();
  }

  /**
   * What a test may still use today: the live reads' share of the cap, less what is spent and less
   * the live reads still ahead today with some room.
   */
  private BigDecimal freeToday() {
    AiBudgetStatus status = budget.status();
    BigDecimal kept =
        liveReads.costOfRestToday(clock.instant(), this::open).multiply(settings.liveReserve());
    return status
        .limitDollars()
        .multiply(liveReads.settings().budgetShare())
        .subtract(status.spentDollars())
        .subtract(kept);
  }

  /** Expected cost of one answer: measured, or the configured guess. */
  private BigDecimal dollarsPerRead() {
    return tests
        .averageCost(judge.model(), MEASURED_AFTER)
        .orElse(settings.estimatedDollarsPerRead())
        .setScale(4, RoundingMode.HALF_UP);
  }

  /** Why no test can be started, in plain words. */
  private Optional<String> unavailable() {
    if (!settings.enabled()) {
      return Optional.of("Tests of the AI are switched off.");
    }
    if (!judge.enabled()) {
      return Optional.of("The AI has no key, so it cannot be tested.");
    }
    Optional<LocalDate> from = settings.cleanFrom(judge.model());
    if (from.isEmpty()) {
      return Optional.of(
          "It is not known up to which date %s was trained, so it may remember past prices."
              .formatted(judge.model()));
    }
    if (!cleanStart()
        .isBefore(clock.instant().minus(settings.maxHold()).minus(Duration.ofDays(14)))) {
      return Optional.of(
          "%s was trained too recently: there are too few days it cannot remember."
              .formatted(judge.model()));
    }
    return Optional.empty();
  }

  /** Fills in what the request leaves out and checks the rest. */
  AiTestRequest resolve(AiTestRequest request) {
    AiTestRequest r = request == null ? new AiTestRequest(null, null, null) : request;
    List<String> symbols =
        r.symbols() == null || r.symbols().isEmpty()
            ? marketData.symbols()
            : r.symbols().stream().map(s -> s.trim().toUpperCase(Locale.ROOT)).distinct().toList();
    for (String symbol : symbols) {
      if (!marketData.symbols().contains(symbol)) {
        throw new IllegalArgumentException("Unknown instrument: " + symbol);
      }
    }
    int moments = r.moments() == null ? settings.sizes().getFirst() : r.moments();
    if (!settings.sizes().contains(moments)) {
      throw new IllegalArgumentException("moments must be one of " + settings.sizes());
    }
    if (r.asksAboutSignals()) {
      return new AiTestRequest(symbols, moments, List.of(judge.signalVersion().tag()), true);
    }
    List<String> known = judge.versions().stream().map(InstructionVersion::tag).toList();
    List<String> versions =
        r.versions() == null || r.versions().isEmpty()
            ? known
            : r.versions().stream().distinct().toList();
    for (String version : versions) {
      if (!known.contains(version)) {
        throw new IllegalArgumentException("Unknown version of the instructions: " + version);
      }
    }
    return new AiTestRequest(symbols, moments, versions);
  }
}
