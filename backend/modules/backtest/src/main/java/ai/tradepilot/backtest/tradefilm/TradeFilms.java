package ai.tradepilot.backtest.tradefilm;

import ai.tradepilot.backtest.mapreplay.MapReplayService;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Puts the film of a finished trade together (ADR-0206): the candles around it in the trade's own
 * prices, and everything the app thought and did, in time order.
 */
@Service
public class TradeFilms {

  private static final Logger log = LoggerFactory.getLogger(TradeFilms.class);

  /** Most candles a film should play; a longer trade gets longer candles. */
  private static final int MAX_CANDLES = 360;

  /** Candles shown before the film starts, so the first frame is not empty. */
  private static final int BACKGROUND = 60;

  /** More reads than this are cut to those where the AI changed its mind. */
  private static final int MAX_READS = 12;

  private static final Duration MIN_LEAD = Duration.ofMinutes(30);
  private static final Duration MAX_LEAD = Duration.ofHours(6);
  private static final Duration MIN_TAIL = Duration.ofMinutes(20);
  private static final Duration MAX_TAIL = Duration.ofHours(6);

  private static final List<Timeframe> SIZES =
      List.of(Timeframe.M1, Timeframe.M5, Timeframe.M15, Timeframe.H1, Timeframe.H4);

  private final TradeFilmSource source;
  private final StrategyBasisReader strategies;
  private final MapReplayService minutes;
  private final CandleRepository stored;
  private final Clock clock;

  /**
   * @param source what was stored about the trade
   * @param strategies what a trade was based on
   * @param minutes one minute candles of the real market, fetched when missing
   * @param stored the app's own candles
   * @param clock time source
   */
  public TradeFilms(
      TradeFilmSource source,
      StrategyBasisReader strategies,
      MapReplayService minutes,
      CandleRepository stored,
      Clock clock) {
    this.source = source;
    this.strategies = strategies;
    this.minutes = minutes;
    this.stored = stored;
    this.clock = clock;
  }

  /**
   * The film of one trade.
   *
   * @param userId the account
   * @param tradeId trade id
   * @return the film, or empty when the account has no such trade
   * @throws IllegalStateException when the trade never opened or has not ended
   */
  public Optional<TradeFilm> film(UUID userId, long tradeId) {
    return source.trade(userId, tradeId).map(this::film);
  }

  /** Builds the film of a known trade. */
  private TradeFilm film(FilmedTrade t) {
    if (t.openedAt() == null || t.closedAt() == null) {
      throw new IllegalStateException("Only a trade that opened and ended has a film.");
    }
    Duration held = Duration.between(t.openedAt(), t.closedAt());
    Instant from = t.openedAt().minus(clamp(held, MIN_LEAD, MAX_LEAD));
    Instant end = t.closedAt().plus(clamp(held.dividedBy(4), MIN_TAIL, MAX_TAIL));
    Instant to = end.isAfter(clock.instant()) ? clock.instant() : end;

    List<FilmStep> steps = new ArrayList<>(source.steps(t));
    steps.addAll(reads(t, from, steps));
    rule(t).ifPresent(steps::add);
    // Stable: steps of one moment keep the order they were stored in.
    steps.sort(Comparator.comparing(FilmStep::at));

    Timeframe wanted = size(Duration.between(from, to));
    for (Timeframe size : SIZES.subList(SIZES.indexOf(wanted), SIZES.size())) {
      List<TradeFilm.Bar> bars = candles(t, size, from, to);
      if (!bars.isEmpty()) {
        log.info(
            "Film of trade {}: {} candle(s) of {}, {} step(s)",
            t.id(),
            bars.size(),
            size.code(),
            steps.size());
        return new TradeFilm(
            from, size.duration().toSeconds(), bars, steps, note(t, size != wanted));
      }
    }
    log.info("Film of trade {}: no candles stored, {} step(s)", t.id(), steps.size());
    return new TradeFilm(from, wanted.duration().toSeconds(), List.of(), steps, null);
  }

  /** The AI's reads around the trade; over a long trade only those where its view changed. */
  private List<FilmStep> reads(FilmedTrade t, Instant from, List<FilmStep> steps) {
    // The read that made the plan can be older than the film.
    Instant start =
        steps.stream()
            .filter(s -> s.kind() == FilmStep.Kind.PLAN)
            .map(FilmStep::at)
            .filter(from::isAfter)
            .findFirst()
            .orElse(from);
    List<FilmStep> all = source.reads(t.symbol(), start, t.closedAt());
    if (all.size() <= MAX_READS) {
      return all;
    }
    List<FilmStep> changes = new ArrayList<>();
    for (FilmStep read : all) {
      if (changes.isEmpty() || !changes.getLast().code().equals(read.code())) {
        changes.add(read);
      }
    }
    return changes;
  }

  /** Why a strategy or fixed rule took the trade; the AI's own trades have a read or a plan. */
  private Optional<FilmStep> rule(FilmedTrade t) {
    StrategyBasis basis = strategies.byDecision(List.of(t.decisionId())).get(t.decisionId());
    if (basis == null
        || basis.origin() != StrategyBasis.Origin.ADOPTED
            && basis.origin() != StrategyBasis.Origin.FIXED_RULE) {
      return Optional.empty();
    }
    String text = basis.name() + ". " + basis.meaning();
    return Optional.of(
        new FilmStep(
            t.openedAt().minusSeconds(1),
            FilmStep.Kind.RULE,
            null,
            basis.reason() == null ? text : text + " " + basis.reason()));
  }

  /**
   * Candles of one size with the background before the film, in the trade's prices.
   *
   * @return empty when they do not reach back to the start of the trade
   */
  private List<TradeFilm.Bar> candles(FilmedTrade t, Timeframe size, Instant from, Instant to) {
    Instant start = from.minus(size.duration().multipliedBy(BACKGROUND));
    List<Candle> found =
        size == Timeframe.M1
            ? oneMinute(t.symbol(), start, to)
            : stored.findRange(t.symbol(), size, start, to);
    if (found.isEmpty() || found.getFirst().openTime().isAfter(t.openedAt())) {
      return List.of();
    }
    double shift = t.priceShift().doubleValue();
    return found.stream()
        .map(c ->
            new TradeFilm.Bar(
                c.openTime().getEpochSecond(),
                c.open().doubleValue() + shift,
                c.high().doubleValue() + shift,
                c.low().doubleValue() + shift,
                c.close().doubleValue() + shift))
        .toList();
  }

  /** The one minute history, or nothing when it cannot be loaded (the exchange may be down). */
  private List<Candle> oneMinute(String symbol, Instant from, Instant to) {
    try {
      return minutes.oneMinuteCandles(symbol, from, to);
    } catch (RuntimeException e) {
      log.warn("Film: one minute history of {} unavailable ({})", symbol, e.getMessage());
      return List.of();
    }
  }

  /** What to say about the prices, or null. */
  private static String note(FilmedTrade t, boolean longer) {
    List<String> notes = new ArrayList<>();
    if (longer) {
      notes.add("Shorter candles of this time are no longer stored.");
    }
    if (t.priceShift().signum() != 0) {
      notes.add(
          "The candles are real market prices, moved by the %s points the testnet was apart."
              .formatted(t.priceShift().abs().stripTrailingZeros().toPlainString()));
    }
    return notes.isEmpty() ? null : String.join(" ", notes);
  }

  /** The shortest candle that keeps the film within its length. */
  static Timeframe size(Duration span) {
    return SIZES.stream()
        .filter(s -> span.dividedBy(s.duration()) <= MAX_CANDLES)
        .findFirst()
        .orElse(SIZES.getLast());
  }

  /** A duration kept between two others. */
  private static Duration clamp(Duration d, Duration min, Duration max) {
    return d.compareTo(min) < 0 ? min : d.compareTo(max) > 0 ? max : d;
  }
}
