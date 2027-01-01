package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One paper trade in weekly options. Nothing about it reaches a broker.
 *
 * @param id database id, or {@code null} before it is stored
 * @param market key of the index
 * @param type scalp, intraday or swing
 * @param side which way the index should go
 * @param reason why it was opened, in plain words
 * @param signalAt end of the candle that called for it
 * @param openedAt when it was opened
 * @param closeBy when it ends at the latest
 * @param units units in its one lot
 * @param entryIndex index price at the start
 * @param stopIndex index price that ends it with a loss, or {@code null}
 * @param targetIndex index price that ends it with a win, or {@code null}
 * @param legs its options
 * @param maxLoss most it can lose, in rupees before charges
 * @param checkedTo prices up to this moment have been looked at
 * @param closedAt when it ended, or {@code null}
 * @param exitIndex index price at the end, or {@code null}
 * @param exitReason why it ended, or {@code null}
 * @param gross rupees won or lost before charges, so far or in the end
 * @param charges rupees of charges, those of closing included
 * @param by the adopted strategy that opened it (ADR-0201), or {@code null} for the built-in rule
 */
public record PaperTrade(
    Long id,
    String market,
    PaperType type,
    Side side,
    String reason,
    Instant signalAt,
    Instant openedAt,
    Instant closeBy,
    int units,
    BigDecimal entryIndex,
    BigDecimal stopIndex,
    BigDecimal targetIndex,
    List<OptionLeg> legs,
    BigDecimal maxLoss,
    Instant checkedTo,
    Instant closedAt,
    BigDecimal exitIndex,
    ExitReason exitReason,
    BigDecimal gross,
    BigDecimal charges,
    By by) {

  /**
   * An adopted strategy.
   *
   * @param id its fingerprint
   * @param name its name, for example "Copper Falcon"
   */
  public record By(String id, String name) {}

  /** A trade of a built-in rule (ADR-0198). */
  public PaperTrade(
      Long id,
      String market,
      PaperType type,
      Side side,
      String reason,
      Instant signalAt,
      Instant openedAt,
      Instant closeBy,
      int units,
      BigDecimal entryIndex,
      BigDecimal stopIndex,
      BigDecimal targetIndex,
      List<OptionLeg> legs,
      BigDecimal maxLoss,
      Instant checkedTo,
      Instant closedAt,
      BigDecimal exitIndex,
      ExitReason exitReason,
      BigDecimal gross,
      BigDecimal charges) {
    this(
        id,
        market,
        type,
        side,
        reason,
        signalAt,
        openedAt,
        closeBy,
        units,
        entryIndex,
        stopIndex,
        targetIndex,
        legs,
        maxLoss,
        checkedTo,
        closedAt,
        exitIndex,
        exitReason,
        gross,
        charges,
        null);
  }

  /** The same trade, opened by an adopted strategy. */
  PaperTrade by(By strategy) {
    return new PaperTrade(
        id,
        market,
        type,
        side,
        reason,
        signalAt,
        openedAt,
        closeBy,
        units,
        entryIndex,
        stopIndex,
        targetIndex,
        legs,
        maxLoss,
        checkedTo,
        closedAt,
        exitIndex,
        exitReason,
        gross,
        charges,
        strategy);
  }

  /**
   * @return name of the rule that opened it
   */
  public String strategy() {
    return by == null ? type.strategy() : by.name();
  }

  /** Why a trade ended. */
  public enum ExitReason {
    /** The index reached the target. */
    TARGET,
    /** The index reached the stop. */
    STOP,
    /** Its time was up. */
    TIME,
    /** The options ran out. */
    EXPIRY,

    /** Closed by the trader, only on a past day played as a game (ADR-0203). */
    HAND
  }

  /**
   * @return rupees won or lost after charges
   */
  public BigDecimal net() {
    return gross.subtract(charges);
  }

  /**
   * @return whether it is still running
   */
  public boolean open() {
    return closedAt == null;
  }

  /** The trade revalued at new option prices, with everything up to a moment looked at. */
  PaperTrade valued(List<OptionLeg> now, Instant seen) {
    return with(now, seen, null, null, null);
  }

  /** The trade ended at these option prices. */
  PaperTrade ended(List<OptionLeg> last, Instant at, double index, ExitReason why) {
    return with(last, at, at, OptionCosts.points(index), why);
  }

  /** Copies the trade with new prices, and books its result from them. */
  private PaperTrade with(
      List<OptionLeg> now, Instant seen, Instant end, BigDecimal index, ExitReason why) {
    BigDecimal points = now.stream().map(OptionLeg::gain).reduce(BigDecimal.ZERO, BigDecimal::add);
    return new PaperTrade(
        id,
        market,
        type,
        side,
        reason,
        signalAt,
        openedAt,
        closeBy,
        units,
        entryIndex,
        stopIndex,
        targetIndex,
        now,
        maxLoss,
        seen,
        end,
        index,
        why,
        points.multiply(BigDecimal.valueOf(units)),
        OptionCosts.charges(now, units, why == ExitReason.EXPIRY),
        by);
  }
}
