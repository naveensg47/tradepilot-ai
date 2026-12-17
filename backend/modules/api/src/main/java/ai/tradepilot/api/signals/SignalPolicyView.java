package ai.tradepilot.api.signals;

import ai.tradepilot.risk.quality.SetupQualitySettings;
import ai.tradepilot.signal.ailed.AiLedSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The signal policy in effect (U11): how often the AI reads each market and how setup quality sizes
 * a trade. Read only: the values come from the server's settings file, so the screen shows what is
 * actually used instead of a hard-coded "half size".
 *
 * @param aiReads when the AI reads the market itself (ADR-0037, ADR-0053)
 * @param setupQuality sizing by setup quality (ADR-0064)
 */
public record SignalPolicyView(AiReads aiReads, SetupQuality setupQuality) {

  /**
   * When the AI reads the market.
   *
   * @param enabled {@code false} when the AI never reads on its own
   * @param symbols markets it reads
   * @param everyMinutes usual gap between reads
   * @param fastEveryMinutes gap during the fast windows (market opens)
   * @param fastWindows names of the fast windows, for example "London open"
   * @param everyMinutesBySymbol markets read on their own gap, outside the fast windows
   */
  public record AiReads(
      boolean enabled,
      List<String> symbols,
      long everyMinutes,
      long fastEveryMinutes,
      List<String> fastWindows,
      Map<String, Long> everyMinutesBySymbol) {}

  /**
   * How setup quality sizes a trade.
   *
   * @param enabled {@code false} when every trade gets the full per-trade risk
   * @param minConviction AI conviction (1-5) an A+ setup needs
   * @param minScore checklist score (0-100) an A+ setup needs
   * @param needBigPicture whether an A+ setup also needs the 1h and 4h trends on its side
   * @param standardSharePct percent of the per-trade risk a standard (weaker) setup gets
   */
  public record SetupQuality(
      boolean enabled,
      int minConviction,
      int minScore,
      boolean needBigPicture,
      BigDecimal standardSharePct) {}

  /**
   * Builds the view from the two settings records.
   *
   * @param ai the AI read settings
   * @param quality the setup quality settings
   * @return the view
   */
  public static SignalPolicyView of(AiLedSettings ai, SetupQualitySettings quality) {
    Map<String, Long> bySymbol = new TreeMap<>();
    ai.everyBySymbol().forEach((symbol, step) -> bySymbol.put(symbol, step.toMinutes()));
    return new SignalPolicyView(
        new AiReads(
            ai.enabled(),
            ai.symbols(),
            ai.every().toMinutes(),
            ai.fastEvery().toMinutes(),
            ai.fastWindows().stream().map(w -> w.name()).toList(),
            bySymbol),
        new SetupQuality(
            quality.enabled(),
            quality.minConviction(),
            quality.minScore(),
            quality.needBigPicture(),
            quality
                .weakerShare()
                .multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)));
  }
}
