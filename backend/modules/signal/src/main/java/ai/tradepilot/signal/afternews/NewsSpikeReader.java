package ai.tradepilot.signal.afternews;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.IntPredicate;

/**
 * Reads what price did after a news spike (ADR-0078). Pure: it sees only the candles it is given,
 * so it is the same live, in tests and in a replay.
 *
 * <p>The spike is the 5 minute candle the news came out in. It only counts when its range is at
 * least {@link AfterNewsSettings#minSpikeRatio()} times the usual candle before the news; a quiet
 * release has nothing to trade. Then, at each later close:
 *
 * <ul>
 *   <li><b>Follow-through</b>: a candle closes beyond the spike's far end (its high after an up
 *       spike) with a strong body. Trade the second leg: stop beyond the lowest point since the
 *       spike (never past the spike's own start), first target one risk away, second target one
 *       spike size beyond the spike.
 *   <li><b>Reversal</b>: a candle closes back beyond where the spike started (below its low after
 *       an up spike) with a strong body. The market rejected the news move: trade the other way
 *       with the stop beyond the spike's far end, targets one and two risks away.
 * </ul>
 *
 * <p>Each kind fires once per release: only the first candle that qualifies counts.
 */
public final class NewsSpikeReader {

  private static final BigDecimal TWO = BigDecimal.TWO;

  /** Not instantiable. */
  private NewsSpikeReader() {}

  /**
   * Tells whether the spike was big enough to trade after.
   *
   * @param spike the candle the news came out in
   * @param before the candles before the news, for the usual range (empty means unknown)
   * @param settings the spike rule
   * @return {@code true} when the spike counts
   */
  public static boolean isSpike(Candle spike, List<Candle> before, AfterNewsSettings settings) {
    BigDecimal size = range(spike);
    if (size.signum() <= 0 || spike.close().compareTo(spike.open()) == 0 || before.isEmpty()) {
      return false;
    }
    BigDecimal usual =
        before.stream()
            .map(NewsSpikeReader::range)
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .divide(BigDecimal.valueOf(before.size()), MathContext.DECIMAL64);
    return usual.signum() == 0 || size.compareTo(usual.multiply(settings.minSpikeRatio())) >= 0;
  }

  /**
   * The setup made by the newest candle after the spike, if any.
   *
   * @param event the release's title
   * @param releasedAt when the news came out
   * @param spike the candle the news came out in (already checked with {@link #isSpike})
   * @param after the candles after the spike up to now, oldest first; the newest is judged
   * @param settings buffer and body rules
   * @return the setup, or empty
   */
  public static Optional<AfterNewsSetup> read(
      String event,
      Instant releasedAt,
      Candle spike,
      List<Candle> after,
      AfterNewsSettings settings) {
    if (after.isEmpty() || spike.close().compareTo(spike.open()) == 0) {
      return Optional.empty();
    }
    Direction with = spike.close().compareTo(spike.open()) > 0 ? Direction.LONG : Direction.SHORT;
    Direction against = with == Direction.LONG ? Direction.SHORT : Direction.LONG;
    int last = after.size() - 1;
    if (beyondSpike(with, spike, after.get(last), settings)
        && noEarlier(i -> beyondSpike(with, spike, after.get(i), settings), last)) {
      return Optional.of(followThroughPlan(event, releasedAt, with, spike, after, settings));
    }
    if (beyondSpike(against, spike, after.get(last), settings)
        && noEarlier(i -> beyondSpike(against, spike, after.get(i), settings), last)) {
      return Optional.of(reversalPlan(event, releasedAt, against, spike, after, settings));
    }
    return Optional.empty();
  }

  /** {@code true} when no candle before {@code last} satisfies the test. */
  private static boolean noEarlier(IntPredicate test, int last) {
    for (int i = 0; i < last; i++) {
      if (test.test(i)) {
        return false;
      }
    }
    return true;
  }

  /**
   * The candle closes beyond the spike by the buffer on side d (above its high for a long, below
   * its low for a short), with a strong body. In the spike's direction that is the follow-through;
   * against it, the spike's start is the far side, so it is the reversal.
   */
  private static boolean beyondSpike(Direction d, Candle spike, Candle c, AfterNewsSettings s) {
    BigDecimal buffer = range(spike).multiply(s.buffer());
    boolean beyond =
        d == Direction.LONG
            ? c.close().compareTo(spike.high().add(buffer)) > 0
            : c.close().compareTo(spike.low().subtract(buffer)) < 0;
    return beyond && strongBody(d, c, s);
  }

  /** The candle closed in direction d with a body of at least the minimum share of its range. */
  private static boolean strongBody(Direction d, Candle c, AfterNewsSettings s) {
    BigDecimal body = c.close().subtract(c.open());
    if (body.signum() * d.sign() <= 0) {
      return false;
    }
    BigDecimal span = range(c);
    return span.signum() > 0 && body.abs().compareTo(span.multiply(s.minBodyShare())) >= 0;
  }

  /**
   * Follow-through plan: stop beyond the lowest point since the spike (for a long), but never
   * further than the spike's own start; TP1 one risk away, TP2 one spike size past the spike.
   */
  private static AfterNewsSetup followThroughPlan(
      String event,
      Instant releasedAt,
      Direction d,
      Candle spike,
      List<Candle> after,
      AfterNewsSettings s) {
    Candle c = after.getLast();
    BigDecimal size = range(spike);
    BigDecimal buffer = size.multiply(s.buffer());
    boolean isLong = d == Direction.LONG;
    BigDecimal stop =
        isLong
            ? after.stream()
                .map(Candle::low)
                .reduce(BigDecimal::min)
                .orElseThrow()
                .max(spike.low())
                .subtract(buffer)
            : after.stream()
                .map(Candle::high)
                .reduce(BigDecimal::max)
                .orElseThrow()
                .min(spike.high())
                .add(buffer);
    BigDecimal risk = c.close().subtract(stop).abs();
    BigDecimal sign = BigDecimal.valueOf(d.sign());
    BigDecimal measured = (isLong ? spike.high() : spike.low()).add(size.multiply(sign));
    BigDecimal twoRisks = c.close().add(risk.multiply(TWO).multiply(sign));
    BigDecimal target2 = isLong ? measured.max(twoRisks) : measured.min(twoRisks);
    return new AfterNewsSetup(
        event,
        releasedAt,
        AfterNewsKind.FOLLOW_THROUGH,
        d,
        spike.high(),
        spike.low(),
        isLong,
        c.closeTime(),
        c.close(),
        stop,
        c.close().add(risk.multiply(sign)),
        target2);
  }

  /** Reversal plan: stop beyond the spike's far end, targets one and two risks away. */
  private static AfterNewsSetup reversalPlan(
      String event,
      Instant releasedAt,
      Direction d,
      Candle spike,
      List<Candle> after,
      AfterNewsSettings s) {
    Candle c = after.getLast();
    BigDecimal buffer = range(spike).multiply(s.buffer());
    boolean isLong = d == Direction.LONG;
    // A long reverses a down spike: the stop goes under the lowest point reached since the news.
    BigDecimal stop =
        isLong
            ? after.stream().map(Candle::low).reduce(spike.low(), BigDecimal::min).subtract(buffer)
            : after.stream().map(Candle::high).reduce(spike.high(), BigDecimal::max).add(buffer);
    BigDecimal risk = c.close().subtract(stop).abs();
    BigDecimal sign = BigDecimal.valueOf(d.sign());
    return new AfterNewsSetup(
        event,
        releasedAt,
        AfterNewsKind.REVERSAL,
        d,
        spike.high(),
        spike.low(),
        !isLong,
        c.closeTime(),
        c.close(),
        stop,
        c.close().add(risk.multiply(sign)),
        c.close().add(risk.multiply(TWO).multiply(sign)));
  }

  /** High minus low. */
  static BigDecimal range(Candle c) {
    return c.high().subtract(c.low());
  }
}
