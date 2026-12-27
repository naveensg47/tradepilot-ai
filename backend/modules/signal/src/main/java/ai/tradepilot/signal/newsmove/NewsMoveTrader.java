package ai.tradepilot.signal.newsmove;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.RecentTradesSource;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.impact.NewsKind;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRecordedEvent;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeHorizon;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Trades gold on the first move after a Fed, inflation or jobs release (ADR-0168). It finds the
 * release in the calendar beforehand, reads the real market's price just before and 5 seconds after
 * it, and sends a trade in the direction of the move through the same door as every other one. The
 * AI is not asked: its answer would take longer than the chance lasts.
 *
 * <p>Prices are single trades with the exchange's own time, not the mark price the rest of the app
 * uses, because the mark price is smoothed and follows a jump late.
 *
 * <p>It runs on the testnet only, risks at most {@link NewsMoveRule#MAX_RISK_PCT} percent, and
 * switches itself off after losing {@link NewsMoveSettings#parkAtR()} times what a trade risks.
 */
@Service
public class NewsMoveTrader implements DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(NewsMoveTrader.class);

  /** Only gives the signal its lifetime: an order not filled a minute later is cancelled. */
  private static final Timeframe FRAME = Timeframe.M1;

  /** Shown with the trade; the rule has no opinion of its own, so the middle of 1 to 5. */
  private static final int CONVICTION = 3;

  /** How far ahead a release is prepared; longer than the time between two looks. */
  private static final Duration PREPARE = Duration.ofSeconds(90);

  /** The price before the release is read this early. */
  private static final Duration READ_BEFORE = Duration.ofSeconds(2);

  /** Later than this after the planned moment (the computer slept), nothing is traded. */
  private static final Duration LATEST = Duration.ofSeconds(3);

  /** Readings shown on the card. */
  private static final int SHOWN = 5;

  private final NewsMoveRepository repository;
  private final NewsMoveSettings settings;
  private final EventCalendar calendar;
  private final RecentTradesSource trades;
  private final InstrumentCatalog instruments;
  private final ExchangeGateway exchange;
  private final MarketHours marketHours;
  private final PositionSizer sizer;
  private final SignalSettings signals;
  private final DecisionRepository decisions;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** A thread of its own, so another scheduled job can never make it miss the second. */
  private final ScheduledExecutorService timer =
      Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "news-move");
        t.setDaemon(true);
        return t;
      });

  /** The release already prepared, so each is traded at most once. */
  private Instant prepared;

  /** Trades read just before the prepared release. */
  private volatile List<TakerTrade> before = List.of();

  /**
   * @param repository the switch, the readings and facts about trades
   * @param settings the market and the limits
   * @param calendar when news comes out
   * @param trades the real market's newest trades
   * @param instruments contract specifications
   * @param exchange tells the testnet from the real exchange
   * @param marketHours when a market's trading pauses
   * @param sizer sizes the plan for the reference equity
   * @param signals risk and reference equity of a plan
   * @param decisions decision store
   * @param events publishes the signal
   * @param clock time source
   */
  public NewsMoveTrader(
      NewsMoveRepository repository,
      NewsMoveSettings settings,
      EventCalendar calendar,
      RecentTradesSource trades,
      InstrumentCatalog instruments,
      ExchangeGateway exchange,
      MarketHours marketHours,
      PositionSizer sizer,
      SignalSettings signals,
      DecisionRepository decisions,
      ApplicationEventPublisher events,
      Clock clock) {
    this.repository = repository;
    this.settings = settings;
    this.calendar = calendar;
    this.trades = trades;
    this.instruments = instruments;
    this.exchange = exchange;
    this.marketHours = marketHours;
    this.sizer = sizer;
    this.signals = signals;
    this.decisions = decisions;
    this.events = events;
    this.clock = clock;
  }

  /**
   * One of the tested releases.
   *
   * @param at when it comes out
   * @param kind which news
   */
  record Release(Instant at, NewsKind kind) {}

  /**
   * The rule as the News page shows it.
   *
   * @param enabled whether new trades may start
   * @param parkedItself whether it switched itself off because it lost too much
   * @param results results of all its closed trades
   * @param parkAtR losses, in multiples of a trade's risk, that park it
   * @param reviewAfter closed trades after which the trader should decide
   * @param readings what it saw at the newest releases, newest first
   */
  public record State(
      boolean enabled,
      boolean parkedItself,
      NewsMoveRepository.Results results,
      BigDecimal parkAtR,
      int reviewAfter,
      List<NewsMoveRepository.Reading> readings) {}

  /**
   * The switch, the results and the newest readings.
   *
   * @return the state
   */
  public State state() {
    NewsMoveRepository.Switch now = current();
    return new State(
        now.enabled(),
        now.parkedItself(),
        repository.resultsSince(Instant.EPOCH),
        settings.parkAtR(),
        settings.reviewAfter(),
        repository.latest(SHOWN));
  }

  /**
   * Starts or parks the rule. A running trade keeps its stop, target and time limit. Switching it
   * on again starts counting losses toward parking from zero.
   *
   * @param enabled {@code true} to let new trades start
   */
  public void switchTo(boolean enabled) {
    repository.save(new NewsMoveRepository.Switch(enabled, false, clock.instant()));
    log.info("News trades switched {}", enabled ? "on" : "off");
  }

  /** Looks for a tested release in the next minute and a half and sets the timer for it. */
  @Scheduled(fixedDelayString = "${tradepilot.news-move.look-every:20s}")
  public void prepare() {
    try {
      Instant now = clock.instant();
      Optional<Release> next = nextRelease(now);
      if (next.isEmpty() || next.get().at().equals(prepared) || !running()) {
        return;
      }
      Release release = next.get();
      prepared = release.at();
      before = List.of();
      log.info(
          "News trade ready for {} at {}: {} is read 5 seconds after it",
          release.kind().label(),
          release.at(),
          settings.symbol());
      at(release.at().minus(READ_BEFORE), this::readBefore);
      at(release.at().plus(NewsMoveRule.WAIT), () -> decide(release));
    } catch (RuntimeException e) {
      log.error("Could not look for the next news release", e);
    }
  }

  /** Stops the timer with the app. */
  @Override
  public void destroy() {
    timer.shutdownNow();
  }

  /**
   * Remembers the trades just before the release; the reading after it may no longer reach back.
   */
  void readBefore() {
    try {
      before = trades.recent(settings.symbol());
    } catch (RuntimeException e) {
      log.warn("Could not read the price before the news: {}", e.getMessage());
    }
  }

  /**
   * Reads the first move and trades it when nothing stands in the way. What was seen is stored
   * either way.
   *
   * @param release the news that just came out
   */
  void decide(Release release) {
    NewsMoveRepository.Reading reading;
    try {
      reading = read(release);
    } catch (RuntimeException e) {
      log.error("News trade at {} failed", release.at(), e);
      reading = nothing(release, "The price could not be read in time, so nothing was traded.");
    }
    log.info("News {} at {}: {}", release.kind(), release.at(), reading.note());
    try {
      repository.add(reading);
    } catch (RuntimeException e) {
      log.error("Could not store the news reading of {}", release.at(), e);
    }
  }

  /** Runs a step at a moment; at once when it has passed. */
  private void at(Instant moment, Runnable step) {
    long wait = Math.max(0, Duration.between(clock.instant(), moment).toMillis());
    timer.schedule(step, wait, TimeUnit.MILLISECONDS);
  }

  /** The first tested release that can still be prepared. */
  private Optional<Release> nextRelease(Instant now) {
    for (EconomicEvent e :
        calendar.between(now.plus(READ_BEFORE).plusSeconds(1), now.plus(PREPARE))) {
      Optional<NewsKind> kind = NewsMoveRule.tested(e);
      if (kind.isPresent()) {
        return Optional.of(new Release(e.eventTime(), kind.get()));
      }
    }
    return Optional.empty();
  }

  /** Reads the move and sends the trade. */
  private NewsMoveRepository.Reading read(Release release) {
    Instant due = release.at().plus(NewsMoveRule.WAIT);
    if (clock.instant().isAfter(due.plus(LATEST))) {
      return nothing(release, "The computer was busy or asleep, so the moment had passed.");
    }
    List<TakerTrade> now = trades.recent(settings.symbol());
    List<TakerTrade> all = new ArrayList<>(before);
    all.addAll(now);
    Optional<BigDecimal> first = NewsMoveRule.priceBefore(all, release.at());
    Optional<TakerTrade> newest =
        now.stream()
            // By the exchange's clock: a computer clock that is off must not pass an old price.
            .filter(t -> Duration.between(t.at(), due).abs().compareTo(LATEST) <= 0)
            .max(Comparator.comparing(TakerTrade::at));
    if (first.isEmpty() || newest.isEmpty()) {
      return nothing(release, "No fresh gold price at that moment, so nothing was traded.");
    }
    BigDecimal price = newest.get().price();
    BigDecimal move = NewsMoveRule.movePct(first.get(), price);
    Optional<Direction> direction = NewsMoveRule.direction(move);
    String note;
    boolean traded = false;
    if (direction.isEmpty()) {
      note = "The first move was too small to trade.";
    } else {
      Optional<String> blocker = blocker();
      if (blocker.isPresent()) {
        note = "No trade: " + blocker.get();
      } else {
        send(release, direction.get(), price, move);
        traded = true;
        note =
            "A %s was passed on to the safety checks."
                .formatted(direction.get() == Direction.LONG ? "buy" : "sell");
      }
    }
    return new NewsMoveRepository.Reading(
        release.at(), release.kind(), first.get(), price, move, traded, note);
  }

  /** A reading without prices. */
  private static NewsMoveRepository.Reading nothing(Release release, String why) {
    return new NewsMoveRepository.Reading(
        release.at(), release.kind(), null, null, null, false, why);
  }

  /** The switch as stored, or its start value. */
  private NewsMoveRepository.Switch current() {
    return repository
        .findSwitch()
        .orElseGet(() -> new NewsMoveRepository.Switch(settings.enabled(), false, Instant.EPOCH));
  }

  /** Whether the rule runs; it parks itself here once it has lost too much. */
  private boolean running() {
    NewsMoveRepository.Switch now = current();
    if (!now.enabled()) {
      return false;
    }
    NewsMoveRepository.Results since = repository.resultsSince(now.changedAt());
    if (since.r().compareTo(settings.parkAtR().negate()) > 0) {
      return true;
    }
    repository.save(new NewsMoveRepository.Switch(false, true, clock.instant()));
    log.warn(
        "News trades parked themselves: {} closed trades lost {} times the risk of one (limit {})",
        since.closed(),
        since.r().negate(),
        settings.parkAtR());
    return false;
  }

  /** Why the move may not become a trade now, or empty. The safety checks come after this. */
  private Optional<String> blocker() {
    if (!current().enabled()) {
      return Optional.of("news trades were switched off.");
    }
    if (!exchange.isTestnet()) {
      return Optional.of("news trades only run on the testnet account.");
    }
    Optional<String> closed = marketHours.closedReason(settings.symbol(), clock.instant());
    if (closed.isPresent()) {
      return closed;
    }
    return repository.marketTaken(settings.symbol())
        ? Optional.of("another gold trade is running.")
        : Optional.empty();
  }

  /** Stores the decision and publishes its signal. */
  private void send(Release release, Direction direction, BigDecimal price, BigDecimal move) {
    Instrument instrument = instruments.get(settings.symbol());
    TradeLevels levels = NewsMoveRule.levels(direction, price, instrument.tickSize());
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    PositionSize size =
        sizer.size(
            levels.entry(),
            levels.stop(),
            contractValue,
            signals.referenceEquity(),
            signals.riskPct().min(NewsMoveRule.MAX_RISK_PCT),
            signals.maxLeverage());
    TradeSignal signal =
        new TradeSignal(
                direction,
                SetupType.NEWS_FIRST_MOVE,
                CONVICTION,
                levels,
                size,
                signals.referenceEquity(),
                SignalTracking.created(),
                null)
            .withHorizon(new TradeHorizon(TradingStyle.SCALP, FRAME, null));
    Decision stored = decisions.save(decision(release, direction, price, move, signal));
    log.info(
        "NEWS TRADE -> signal #{} {} {}: entry {} stop {} target {}",
        stored.id(),
        stored.symbol(),
        direction,
        levels.entry(),
        levels.stop(),
        levels.target3());
    events.publishEvent(new SignalCreatedEvent(stored));
    events.publishEvent(new DecisionRecordedEvent(stored));
  }

  /**
   * The stored decision. Its candle key is this moment minus one candle and never a candle
   * boundary, as for the other fixed rules, so it cannot take the place of a candle's own decision.
   */
  private Decision decision(
      Release release, Direction direction, BigDecimal price, BigDecimal move, TradeSignal signal) {
    Instant now = clock.instant();
    Instant key = now.truncatedTo(ChronoUnit.SECONDS).minus(FRAME.duration());
    if (FRAME.floor(key).equals(key)) {
      key = key.minusSeconds(1);
    }
    String reason =
        "%s came out and gold moved %s%% in the first 5 seconds. On past releases a first move this size more often went on than turned back, so the trade goes with it. It closes after 2 hours at the latest."
            .formatted(
                release.kind().label(),
                (move.signum() > 0 ? "+" : "") + move.stripTrailingZeros().toPlainString());
    SetupJudgement judgement =
        new SetupJudgement(
            true,
            direction,
            SetupType.NEWS_FIRST_MOVE,
            CONVICTION,
            "The price turning back to the stop",
            "Fixed rule, the AI was not asked. " + reason,
            List.of("Gold at " + price.toPlainString() + " 5 seconds after the news"),
            reason);
    return new Decision(
        null,
        settings.symbol(),
        FRAME,
        key,
        now,
        price,
        null,
        null,
        null,
        null,
        DecisionOutcome.SIGNAL,
        null,
        null,
        judgement,
        null,
        null,
        signal);
  }
}
