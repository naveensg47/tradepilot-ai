package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.context.macro.PastMacro;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * What can be rebuilt of a past moment beside the charts (ADR-0141): funding, open interest, the
 * dollar, yields and crude. Added only for versions of the instructions that are tested with them.
 *
 * @param instrument the market, for its contract size
 * @param funding hourly funding rates in percent, oldest first
 * @param openInterest hourly open interest in coins or ounces, oldest first
 * @param macro the other markets, or {@code null} when live reads of this market do not get them
 */
record PastInputs(
    Instrument instrument, List<Candle> funding, List<Candle> openInterest, PastMacro macro) {

  /** The exchange reports the change of open interest over this time. */
  private static final Duration CHANGE = Duration.ofHours(6);

  /** Hours older than this are a gap in the history, not the latest value. */
  private static final Duration GAP = Duration.ofHours(3);

  /**
   * The read of a past moment with everything known then.
   *
   * @param read the read from charts alone
   * @param at the moment
   * @return the same read with funding, open interest and the other markets
   */
  SetupRequest addTo(SetupRequest read, Instant at) {
    List<String> lines = macro == null ? List.of() : macro.lines(at);
    return new SetupRequest(
        read.symbol(),
        read.timeframe(),
        read.candleOpenTime(),
        read.regime(),
        read.indicators(),
        derivatives(read, at),
        read.recentCandles(),
        read.news(),
        read.candidate(),
        read.priceAction(),
        read.brief(),
        lines.isEmpty() ? null : String.join("\n", lines) + "\n");
  }

  /** Funding and open interest as the exchange showed them, or {@code null} without either. */
  private DerivativesStats derivatives(SetupRequest read, Instant at) {
    BigDecimal rate = known(funding, at);
    BigDecimal open = known(openInterest, at);
    if (rate == null && open == null) {
      return null;
    }
    BigDecimal price = read.recentCandles().getLast().close();
    BigDecimal before = known(openInterest, at.minus(CHANGE));
    return new DerivativesStats(
        read.symbol(),
        rate,
        open == null ? null : open.divide(instrument.contractValue(), 0, RoundingMode.HALF_UP),
        open == null ? null : dollars(open, price),
        open == null || before == null ? null : dollars(open.subtract(before), price),
        price,
        at);
  }

  private static BigDecimal dollars(BigDecimal amount, BigDecimal price) {
    return amount.multiply(price).setScale(0, RoundingMode.HALF_UP);
  }

  /** The close of the last hour that had ended by a moment, or {@code null} in a gap. */
  private static BigDecimal known(List<Candle> hours, Instant at) {
    int low = 0;
    int high = hours.size();
    while (low < high) {
      int mid = (low + high) >>> 1;
      if (hours.get(mid).closeTime().isAfter(at)) {
        high = mid;
      } else {
        low = mid + 1;
      }
    }
    if (low == 0) {
      return null;
    }
    Candle last = hours.get(low - 1);
    return last.closeTime().isBefore(at.minus(GAP)) ? null : last.close();
  }
}
