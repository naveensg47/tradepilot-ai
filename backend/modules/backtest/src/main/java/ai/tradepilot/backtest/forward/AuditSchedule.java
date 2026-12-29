package ai.tradepilot.backtest.forward;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.style.TradingStyleService;
import org.springframework.stereotype.Service;

/** First close where a five-minute decision can be required. Earlier style history is unknown. */
@Service
class AuditSchedule {
  private final TradingStyleService styles;

  AuditSchedule(TradingStyleService styles) {
    this.styles = styles;
  }

  /** The current choice only takes effect on closes after the change. */
  long requiredAfter(String symbol) {
    for (var choice : styles.all()) {
      if (!symbol.equals(choice.symbol())) continue;
      return boundary(styles.settings().profile(choice.style()).candleSize(), choice.changedAt());
    }
    return Long.MAX_VALUE;
  }

  /** Never infer missing five-minute reads from a slower style. */
  static long boundary(Timeframe size, java.time.Instant changed) {
    if (size != Timeframe.M5) return Long.MAX_VALUE;
    return changed == null ? Long.MIN_VALUE : changed.getEpochSecond();
  }
}
