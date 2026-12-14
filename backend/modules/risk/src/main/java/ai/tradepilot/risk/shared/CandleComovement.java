package ai.tradepilot.risk.shared;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * {@link Comovement} from the stored hourly candles (ADR-0061): the Pearson correlation of the two
 * markets' hourly returns over the lookback, on the hours both have. Each pair is measured at most
 * once per refresh period; a failed read gives no correlation, so the cap is then not applied.
 */
@Component
public class CandleComovement implements Comovement {

  private static final Logger log = LoggerFactory.getLogger(CandleComovement.class);

  /** Fewer common hours than this give no answer. */
  static final int MIN_HOURS = 12;

  private final CandleRepository candles;
  private final SharedRiskSettings settings;
  private final Clock clock;
  private final Map<String, Measured> cache = new ConcurrentHashMap<>();

  /** A measured value and when it was taken. */
  private record Measured(OptionalDouble value, Instant at) {}

  /**
   * @param candles stored candles
   * @param settings lookback and refresh
   * @param clock time source
   */
  public CandleComovement(CandleRepository candles, SharedRiskSettings settings, Clock clock) {
    this.candles = candles;
    this.settings = settings;
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public OptionalDouble correlation(String a, String b) {
    String key = a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    Instant now = clock.instant();
    Measured m = cache.get(key);
    if (m != null && m.at().plus(settings.refresh()).isAfter(now)) {
      return m.value();
    }
    OptionalDouble value;
    try {
      int hours = (int) settings.lookback().toHours() + 1;
      value =
          correlation(
              candles.findLatest(a, Timeframe.H1, now, hours),
              candles.findLatest(b, Timeframe.H1, now, hours));
      log.info(
          "Hourly correlation {} / {} over {} h: {}",
          a,
          b,
          hours - 1,
          value.isPresent() ? "%.2f".formatted(value.getAsDouble()) : "too little data");
    } catch (RuntimeException e) {
      log.warn("Correlation {} / {} not measured: {}", a, b, e.getMessage());
      value = OptionalDouble.empty();
    }
    cache.put(key, new Measured(value, now));
    return value;
  }

  /**
   * The correlation of two candle series' returns, on the hours both have (pure, for tests).
   *
   * @param a one market's candles, oldest first
   * @param b the other's
   * @return the correlation, or empty with fewer than {@link #MIN_HOURS} common returns
   */
  static OptionalDouble correlation(List<Candle> a, List<Candle> b) {
    Map<Instant, Double> ra = returns(a);
    Map<Instant, Double> rb = returns(b);
    double sx = 0;
    double sy = 0;
    double sxx = 0;
    double syy = 0;
    double sxy = 0;
    int n = 0;
    for (Map.Entry<Instant, Double> e : ra.entrySet()) {
      Double y = rb.get(e.getKey());
      if (y == null) {
        continue;
      }
      double x = e.getValue();
      sx += x;
      sy += y;
      sxx += x * x;
      syy += y * y;
      sxy += x * y;
      n++;
    }
    if (n < MIN_HOURS) {
      return OptionalDouble.empty();
    }
    double cov = sxy - sx * sy / n;
    double vx = sxx - sx * sx / n;
    double vy = syy - sy * sy / n;
    if (vx <= 0 || vy <= 0) {
      return OptionalDouble.empty();
    }
    return OptionalDouble.of(cov / Math.sqrt(vx * vy));
  }

  /** Each candle's log return from the one before it, keyed by its open time. */
  private static Map<Instant, Double> returns(List<Candle> list) {
    Map<Instant, Double> out = new HashMap<>();
    for (int i = 1; i < list.size(); i++) {
      double before = list.get(i - 1).close().doubleValue();
      double after = list.get(i).close().doubleValue();
      if (before > 0 && after > 0) {
        out.put(list.get(i).openTime(), Math.log(after / before));
      }
    }
    return out;
  }
}
