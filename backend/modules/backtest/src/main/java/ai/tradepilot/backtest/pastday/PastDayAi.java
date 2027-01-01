package ai.tradepilot.backtest.pastday;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.pasttest.PastAnswer;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.analysis.pasttest.PastReadException;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import ai.tradepilot.backtest.aitest.AiTestOptions;
import ai.tradepilot.backtest.aitest.AiTestService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Lets the AI trade a past day (ADR-0200). Every moment of the day is one question that holds only
 * what was known then, so the AI cannot look ahead. All questions go out together at half price.
 *
 * <p>Money first, as in the test of the AI (ADR-0137): the user sees the cost and starts it, the
 * most it can cost is stored before sending, and it is sent only when that fits beside the live
 * reads still ahead today. Until then it waits.
 */
@Service
public class PastDayAi implements DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(PastDayAi.class);

  /** The AI service answers within a day; after this a run is given up. */
  private static final Duration GIVE_UP_AFTER = Duration.ofHours(30);

  private static final String NO_ROOM =
      "Waiting: today's AI money is kept for live trading. It is sent by itself when there is"
          + " room, usually at the weekend.";

  private final PastDayService days;
  private final PastDayRepository runs;
  private final PastReadJudge judge;
  private final AiTestService tests;
  private final Clock clock;

  private final AtomicBoolean queued = new AtomicBoolean();
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "past-day-ai");
        t.setDaemon(true);
        return t;
      });

  /**
   * @param days plays the days
   * @param runs stored runs
   * @param judge asks the AI
   * @param tests knows what the AI costs, what is left today and which days it cannot remember
   * @param clock time source
   */
  public PastDayAi(
      PastDayService days,
      PastDayRepository runs,
      PastReadJudge judge,
      AiTestService tests,
      Clock clock) {
    this.days = days;
    this.runs = runs;
    this.judge = judge;
    this.tests = tests;
    this.clock = clock;
  }

  /**
   * The AI's part of a day.
   *
   * @param userId the user
   * @param market key of the market
   * @param day the day
   * @return what it would cost, where it stands and what it did
   */
  public PastDayAiView view(UUID userId, String market, LocalDate day) {
    DayReplayer replayer = days.replayer(market, day);
    AiTestOptions options = tests.options();
    PastDayRun run = runs.newest(userId, market, day).orElse(null);
    boolean running = run != null && active(run);
    List<DayAnswer> answers = run == null ? List.of() : run.answers();
    return new PastDayAiView(
        unavailable(options, day).orElse(null),
        options.model(),
        running || unavailable(options, day).isPresent()
            ? List.of()
            : choices(replayer, market, day, options),
        options.freeTodayUsd(),
        run == null ? null : status(run),
        answers.stream().map(PastDayAi::read).toList(),
        answers.isEmpty() ? null : replayer.answers(market, day, answers));
  }

  /**
   * Starts asking. It costs money, so only the user may call for it.
   *
   * @param userId the user
   * @param market key of the market
   * @param day the day
   * @param everyMinutes one of the offered choices
   * @throws IllegalArgumentException for a choice that was not offered
   * @throws IllegalStateException when the AI cannot trade this day, or already did so this way
   */
  public void start(UUID userId, String market, LocalDate day, int everyMinutes) {
    DayReplayer replayer = days.replayer(market, day);
    AiTestOptions options = tests.options();
    unavailable(options, day)
        .ifPresent(why -> {
          throw new IllegalStateException(why);
        });
    if (runs.newest(userId, market, day).filter(PastDayAi::active).isPresent()) {
      throw new IllegalStateException("The AI is already working on this day.");
    }
    PastDayAiView.Choice choice =
        choices(replayer, market, day, options).stream()
            .filter(c -> c.everyMinutes() == everyMinutes)
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Pick one of the offered choices."));
    PastDayRun run =
        new PastDayRun(
            0,
            userId,
            market,
            day,
            everyMinutes,
            choice.questions(),
            PastDayRun.Status.WAITING,
            judge.model(),
            replayer.version(),
            null,
            choice.expectedUsd(),
            null,
            null,
            null,
            null);
    if (runs.create(run, clock.instant()).isEmpty()) {
      throw new IllegalStateException("The AI has already traded this day this way.");
    }
    log.info(
        "AI asked to trade {} {} every {} minutes, about ${}",
        market,
        day,
        everyMinutes,
        choice.expectedUsd());
    wake();
  }

  /**
   * Stops asking. Questions answered before are billed and shown.
   *
   * @param userId the user
   * @param market key of the market
   * @param day the day
   */
  public void stop(UUID userId, String market, LocalDate day) {
    runs.newest(userId, market, day)
        .filter(run -> runs.stop(run.id()))
        .ifPresent(run -> {
          log.info("AI stopped on {} {}", market, day);
          if (run.providerId() != null) {
            judge.cancel(run.providerId());
          }
        });
  }

  /** Sends and collects, away from the scheduler's thread. */
  @Scheduled(fixedDelay = 30_000, initialDelay = 45_000)
  public void wake() {
    if (worker.isShutdown() || !queued.compareAndSet(false, true)) {
      return;
    }
    worker.submit(() -> {
      queued.set(false);
      try {
        step();
      } catch (RuntimeException e) {
        log.error("Past days of the AI not checked; trying again soon", e);
      }
    });
  }

  /** Stops the worker on shutdown; the next start carries on. */
  @Override
  public void destroy() {
    worker.shutdownNow();
  }

  /** One step: take in answers, then send what waits. */
  void step() {
    runs.open().forEach(this::collect);
    for (PastDayRun run : runs.waiting()) {
      try {
        send(run);
      } catch (RuntimeException e) {
        log.warn("AI could not trade {} {}", run.market(), run.day(), e);
        // Nothing was sent: everything after the booking is handled in send itself.
        fail(run, BigDecimal.ZERO, "The prices of this day could not be loaded. Try again.");
      }
    }
  }

  /** Books the cost and sends one run, when today's money allows it. */
  private void send(PastDayRun run) {
    DayReplayer replayer = days.replayer(run.market(), run.day());
    List<PastQuestion> questions =
        replayer.moments(run.market(), run.day(), Duration.ofMinutes(run.everyMinutes())).stream()
            .map(at -> replayer.question(run.market(), run.day(), at))
            .toList();
    BigDecimal most =
        questions.stream()
            .map(q -> judge.worstCost(run.version(), q))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    if (most.compareTo(tests.options().freeTodayUsd()) > 0) {
      runs.note(run.id(), NO_ROOM);
      return;
    }
    if (questions.isEmpty() || !runs.reserve(run.id(), most, clock.instant())) {
      return; // stopped meanwhile
    }
    try {
      runs.sent(run.id(), judge.send(run.version(), questions));
    } catch (PastReadException e) {
      // When it may have arrived it may be billed, so it keeps counting at its highest cost.
      fail(
          run,
          e.maybeSent() ? null : BigDecimal.ZERO,
          "The AI could not be asked: " + e.getMessage() + ".");
    }
  }

  /** Takes in the answers of one run when they are there. */
  private void collect(PastDayRun run) {
    if (run.providerId() == null) {
      // The app stopped while sending. It may have arrived, so its cost keeps counting.
      fail(run, null, "The app stopped while asking the AI. Try again.");
      return;
    }
    Optional<List<PastAnswer>> found = Optional.empty();
    try {
      found = judge.collect(run.providerId());
    } catch (PastReadException e) {
      log.warn("Answers about {} {} not in: {}", run.market(), run.day(), e.getMessage());
    }
    if (found.isEmpty()) {
      if (run.sentAt().plus(GIVE_UP_AFTER).isBefore(clock.instant())) {
        fail(run, null, "The AI did not answer within a day.");
      }
      return;
    }
    List<DayAnswer> answers =
        found.get().stream()
            .map(a ->
                new DayAnswer(
                    Instant.ofEpochSecond(Long.parseLong(a.key())), a.judgement(), a.problem()))
            .sorted((a, b) -> a.at().compareTo(b.at()))
            .toList();
    BigDecimal cost =
        found.get().stream().map(PastAnswer::costDollars).reduce(BigDecimal.ZERO, BigDecimal::add);
    boolean usable = answers.stream().anyMatch(a -> a.judgement() != null);
    runs.end(
        run.id(),
        usable ? PastDayRun.Status.DONE : PastDayRun.Status.FAILED,
        cost,
        answers,
        usable ? null : "The AI gave no usable answer.",
        clock.instant());
    log.info("AI traded {} {}: {} answer(s), ${}", run.market(), run.day(), answers.size(), cost);
  }

  private void fail(PastDayRun run, BigDecimal cost, String why) {
    runs.end(run.id(), PastDayRun.Status.FAILED, cost, List.of(), why, clock.instant());
  }

  private static boolean active(PastDayRun run) {
    return run.status() == PastDayRun.Status.WAITING || run.status() == PastDayRun.Status.ASKED;
  }

  /** What each way of asking costs. */
  private List<PastDayAiView.Choice> choices(
      DayReplayer replayer, String market, LocalDate day, AiTestOptions options) {
    return replayer.steps().stream()
        .map(every -> {
          List<Instant> moments = replayer.moments(market, day, Duration.ofMinutes(every));
          if (moments.isEmpty()) {
            return null;
          }
          BigDecimal count = BigDecimal.valueOf(moments.size());
          // Questions of one day are about equally long, so the last one stands for all.
          BigDecimal most =
              judge.worstCost(
                  replayer.version(), replayer.question(market, day, moments.getLast()));
          return new PastDayAiView.Choice(
              every,
              moments.size(),
              dollars(options.dollarsPerRead().multiply(count)),
              dollars(most.multiply(count)));
        })
        .filter(java.util.Objects::nonNull)
        .toList();
  }

  private static BigDecimal dollars(BigDecimal value) {
    return value.setScale(2, RoundingMode.CEILING);
  }

  /** Why the AI cannot trade a day, in plain words. */
  private static Optional<String> unavailable(AiTestOptions options, LocalDate day) {
    if (options.unavailable() != null) {
      return Optional.of(options.unavailable());
    }
    return day.isBefore(options.cleanFrom())
        ? Optional.of(
            "%s may remember this day from its training. Pick %s or later."
                .formatted(options.model(), options.cleanFrom()))
        : Optional.empty();
  }

  private static PastDayAiView.Run status(PastDayRun run) {
    return new PastDayAiView.Run(
        run.status(),
        run.everyMinutes(),
        run.questions(),
        run.expectedUsd(),
        run.costUsd(),
        run.sentAt(),
        run.note());
  }

  /** An answer for the screen. */
  private static PastDayAiView.Read read(DayAnswer answer) {
    SetupJudgement j = answer.judgement();
    if (j == null) {
      return new PastDayAiView.Read(answer.at(), "FAILED", answer.problem(), List.of());
    }
    List<PastDayAiView.Waiting> waiting =
        j.readyTrades().stream()
            .map(r -> new PastDayAiView.Waiting(FuturesDesk.side(r.direction()), r.trigger()))
            .toList();
    String action =
        j.trade() ? FuturesDesk.side(j.direction()) : waiting.isEmpty() ? "NONE" : "WAIT";
    return new PastDayAiView.Read(
        answer.at(), action, j.summary() == null ? j.reasoning() : j.summary(), waiting);
  }
}
