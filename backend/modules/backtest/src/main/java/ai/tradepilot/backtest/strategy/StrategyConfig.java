package ai.tradepilot.backtest.strategy;

import ai.tradepilot.execution.manager.TradeManagerSettings;
import ai.tradepilot.risk.discipline.DisciplineSetting;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.signal.SignalSettings;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;

/**
 * Every rule that decides a trade, as one value: the signal rules (when to trade, where the stop
 * and targets go), the trade manager's rules (partial exit, break-even, trailing, time stop) and
 * the discipline limits (risk, daily loss, trades per day, breaks after losses, news blackout).
 *
 * <p>Two configs with the same values have the same {@link #fingerprint()}, so each distinct set of
 * rules is stored once as a strategy version and every backtest points at the version it used
 * (ADR-0027). Settings that do not change a trade (look-back sizes, timeframes, retries) are left
 * out on purpose.
 *
 * @param promptVersion the AI prompt live signals are judged with
 * @param minConviction lowest AI conviction (1-5) that may trade
 * @param minRewardToRisk smallest room to the opposing swing level, in R
 * @param maxRewardToRisk room counted when there is no opposing level, in R
 * @param stopBufferAtr stop distance beyond the swing level, in ATR
 * @param minStopAtr closest stop allowed, in ATR
 * @param maxStopAtr farthest stop allowed, in ATR
 * @param openRoomAtr room below which the opposing level is ignored, in ATR
 * @param partialFraction share of the position sold at target 1
 * @param breakEvenBufferPct break-even stop beyond the entry, percent of the entry
 * @param trailAtrMultiple trailing stop distance behind the best price, in ATR
 * @param minStopGapAtr smallest distance between a moved stop and the price, in ATR
 * @param timeStopBars candles allowed to reach target 1
 * @param riskPct risk per trade, percent of the balance
 * @param maxLeverage leverage cap
 * @param dailyLossPct daily loss limit, percent of the balance at the reset
 * @param maxTradesPerDay entries allowed per day
 * @param lossStreak losses in a row before a break
 * @param cooldownMinutes length of that break
 * @param blackoutBeforeMinutes no entries this long before a high-impact event
 * @param blackoutAfterMinutes no entries this long after it
 * @param style trading style the rules come from (ADR-0029), for example {@code SCALP}
 * @param targetPoints first target in price points (Scalp), or {@code null} for R-multiple targets
 */
public record StrategyConfig(
    String promptVersion,
    int minConviction,
    BigDecimal minRewardToRisk,
    BigDecimal maxRewardToRisk,
    BigDecimal stopBufferAtr,
    BigDecimal minStopAtr,
    BigDecimal maxStopAtr,
    BigDecimal openRoomAtr,
    BigDecimal partialFraction,
    BigDecimal breakEvenBufferPct,
    BigDecimal trailAtrMultiple,
    BigDecimal minStopGapAtr,
    int timeStopBars,
    BigDecimal riskPct,
    BigDecimal maxLeverage,
    BigDecimal dailyLossPct,
    int maxTradesPerDay,
    int lossStreak,
    int cooldownMinutes,
    int blackoutBeforeMinutes,
    int blackoutAfterMinutes,
    String style,
    BigDecimal targetPoints) {

  /**
   * Candles a replayed trade may stay open when live trades have no time stop (ADR-0116). The
   * replay needs an end for every trade, and 24 keeps new runs comparable with stored versions.
   */
  public static final int REPLAY_TIME_STOP_BARS = 24;

  /**
   * Version of the entry and level rules (ADR-0029: code candidates and swing-point stops). Part of
   * the fingerprint, so results from the older rules are never mixed with these.
   */
  public static final String RULES_VERSION = "rules-v2";

  /** Rejects missing values and the values no live setting could hold. */
  public StrategyConfig {
    Objects.requireNonNull(promptVersion, "promptVersion");
    Objects.requireNonNull(style, "style");
    if (targetPoints != null && targetPoints.signum() <= 0) {
      throw new IllegalArgumentException("targetPoints must be positive");
    }
    requireRange(partialFraction, "0", "1", "partialFraction");
    requireRange(trailAtrMultiple, "0.5", "10", "trailAtrMultiple");
    requireRange(breakEvenBufferPct, "0", "2", "breakEvenBufferPct");
    requireRange(minStopGapAtr, "0", "5", "minStopGapAtr");
    if (timeStopBars < 1 || timeStopBars > 500) {
      throw new IllegalArgumentException("timeStopBars must be 1-500");
    }
    // The signal and discipline records hold the other limits; building them validates them.
    toSignalSettings(
        BigDecimal.valueOf(10_000),
        minConviction,
        minRewardToRisk,
        maxRewardToRisk,
        stopBufferAtr,
        minStopAtr,
        maxStopAtr,
        openRoomAtr,
        riskPct,
        maxLeverage);
    disciplineOf(
        riskPct,
        maxLeverage,
        dailyLossPct,
        maxTradesPerDay,
        lossStreak,
        cooldownMinutes,
        blackoutBeforeMinutes,
        blackoutAfterMinutes);
  }

  /**
   * The rules in force now.
   *
   * @param promptVersion the live prompt version
   * @param signal live signal rules
   * @param manager live trade-manager rules
   * @param discipline the account's discipline limits
   * @param style the trading style whose rules {@code signal} already carries
   * @param targetPoints the style's point target for the instrument, or {@code null}
   * @return the config
   */
  public static StrategyConfig of(
      String promptVersion,
      SignalSettings signal,
      TradeManagerSettings manager,
      DisciplineSettings discipline,
      String style,
      BigDecimal targetPoints) {
    return new StrategyConfig(
        promptVersion,
        signal.minConviction(),
        signal.minRewardToRisk(),
        signal.maxRewardToRisk(),
        signal.stopBufferAtr(),
        signal.minStopAtr(),
        signal.maxStopAtr(),
        signal.openRoomAtr(),
        manager.partialFraction(),
        manager.breakEvenBufferPct(),
        manager.trailAtrMultiple(),
        manager.minStopGapAtr(),
        manager.timeStopsOn() ? manager.timeStopBars() : REPLAY_TIME_STOP_BARS,
        discipline.riskPct(),
        discipline.maxLeverage(),
        discipline.dailyLossPct(),
        discipline.maxTradesPerDay(),
        discipline.lossStreak(),
        discipline.cooldownMinutes(),
        discipline.blackoutBeforeMinutes(),
        discipline.blackoutAfterMinutes(),
        style,
        targetPoints);
  }

  /**
   * Returns a copy with the trader's "what if" changes applied; values left {@code null} keep their
   * current value.
   *
   * @param o the changes, may be {@code null}
   * @return the changed config
   * @throws IllegalArgumentException when a value is out of range
   */
  public StrategyConfig with(StrategyOverrides o) {
    if (o == null) {
      return this;
    }
    return new StrategyConfig(
        promptVersion,
        minConviction,
        pick(o.minRewardToRisk(), minRewardToRisk),
        maxRewardToRisk,
        stopBufferAtr,
        minStopAtr,
        maxStopAtr,
        openRoomAtr,
        pick(o.partialFraction(), partialFraction),
        breakEvenBufferPct,
        pick(o.trailAtrMultiple(), trailAtrMultiple),
        minStopGapAtr,
        o.timeStopBars() != null ? o.timeStopBars() : timeStopBars,
        pick(o.riskPct(), riskPct),
        maxLeverage,
        pick(o.dailyLossPct(), dailyLossPct),
        o.maxTradesPerDay() != null ? o.maxTradesPerDay() : maxTradesPerDay,
        lossStreak,
        cooldownMinutes,
        blackoutBeforeMinutes,
        blackoutAfterMinutes,
        style,
        targetPoints);
  }

  /**
   * The signal rules, sized against a reference balance.
   *
   * @param referenceEquity the balance the evaluator's size check uses
   * @return signal settings
   */
  public SignalSettings signalSettings(BigDecimal referenceEquity) {
    return toSignalSettings(
        referenceEquity,
        minConviction,
        minRewardToRisk,
        maxRewardToRisk,
        stopBufferAtr,
        minStopAtr,
        maxStopAtr,
        openRoomAtr,
        riskPct,
        maxLeverage);
  }

  /**
   * The trade manager's rules.
   *
   * @return manager settings (retry settings at their defaults; a backtest has no retries)
   */
  public TradeManagerSettings managerSettings() {
    TradeManagerSettings d = TradeManagerSettings.defaults();
    return new TradeManagerSettings(
        true,
        partialFraction,
        breakEvenBufferPct,
        trailAtrMultiple,
        minStopGapAtr,
        timeStopBars,
        d.maxExitAttempts(),
        d.pendingGiveUpAfter(),
        d.target2Fraction(),
        d.securedTrailAtrMultiple());
  }

  /**
   * The discipline limits.
   *
   * @return discipline settings; limits a backtest does not use keep their defaults
   */
  public DisciplineSettings disciplineSettings() {
    return disciplineOf(
        riskPct,
        maxLeverage,
        dailyLossPct,
        maxTradesPerDay,
        lossStreak,
        cooldownMinutes,
        blackoutBeforeMinutes,
        blackoutAfterMinutes);
  }

  /**
   * A short, stable id of these rules: the first 16 hex digits of a SHA-256 over every value in a
   * fixed order, with numbers written without trailing zeros (so 0.50 and 0.5 match).
   *
   * @return the fingerprint
   */
  public String fingerprint() {
    String canonical =
        String.join(
            "|",
            promptVersion,
            String.valueOf(minConviction),
            plain(minRewardToRisk),
            plain(maxRewardToRisk),
            plain(stopBufferAtr),
            plain(minStopAtr),
            plain(maxStopAtr),
            plain(openRoomAtr),
            plain(partialFraction),
            plain(breakEvenBufferPct),
            plain(trailAtrMultiple),
            plain(minStopGapAtr),
            String.valueOf(timeStopBars),
            plain(riskPct),
            plain(maxLeverage),
            plain(dailyLossPct),
            String.valueOf(maxTradesPerDay),
            String.valueOf(lossStreak),
            String.valueOf(cooldownMinutes),
            String.valueOf(blackoutBeforeMinutes),
            String.valueOf(blackoutAfterMinutes),
            RULES_VERSION,
            style,
            targetPoints == null ? "-" : plain(targetPoints));
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash).substring(0, 16);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is part of every JDK", e);
    }
  }

  /** Builds signal settings; shared by validation and {@link #signalSettings}. */
  private static SignalSettings toSignalSettings(
      BigDecimal referenceEquity,
      int minConviction,
      BigDecimal minRewardToRisk,
      BigDecimal maxRewardToRisk,
      BigDecimal stopBufferAtr,
      BigDecimal minStopAtr,
      BigDecimal maxStopAtr,
      BigDecimal openRoomAtr,
      BigDecimal riskPct,
      BigDecimal maxLeverage) {
    return new SignalSettings(
        minConviction,
        minRewardToRisk,
        maxRewardToRisk,
        stopBufferAtr,
        minStopAtr,
        maxStopAtr,
        openRoomAtr,
        referenceEquity,
        riskPct,
        maxLeverage,
        2500,
        24);
  }

  /** Builds discipline settings; the constructor validates every value. */
  private static DisciplineSettings disciplineOf(
      BigDecimal riskPct,
      BigDecimal maxLeverage,
      BigDecimal dailyLossPct,
      int maxTradesPerDay,
      int lossStreak,
      int cooldownMinutes,
      int blackoutBeforeMinutes,
      int blackoutAfterMinutes) {
    Map<DisciplineSetting, BigDecimal> map = new EnumMap<>(DisciplineSettings.defaults().values());
    map.put(DisciplineSetting.RISK_PCT, riskPct);
    map.put(DisciplineSetting.MAX_LEVERAGE, maxLeverage);
    map.put(DisciplineSetting.DAILY_LOSS_PCT, dailyLossPct);
    map.put(DisciplineSetting.MAX_TRADES_PER_DAY, BigDecimal.valueOf(maxTradesPerDay));
    map.put(DisciplineSetting.LOSS_STREAK, BigDecimal.valueOf(lossStreak));
    map.put(DisciplineSetting.COOLDOWN_MINUTES, BigDecimal.valueOf(cooldownMinutes));
    map.put(DisciplineSetting.BLACKOUT_BEFORE_MINUTES, BigDecimal.valueOf(blackoutBeforeMinutes));
    map.put(DisciplineSetting.BLACKOUT_AFTER_MINUTES, BigDecimal.valueOf(blackoutAfterMinutes));
    return new DisciplineSettings(map);
  }

  /** Returns {@code value} unless it is {@code null}. */
  private static BigDecimal pick(BigDecimal value, BigDecimal current) {
    return value != null ? value : current;
  }

  /** Writes a number without trailing zeros or exponent. */
  private static String plain(BigDecimal value) {
    return value.stripTrailingZeros().toPlainString();
  }

  /** Fails unless {@code min <= value <= max}. */
  private static void requireRange(BigDecimal value, String min, String max, String name) {
    Objects.requireNonNull(value, name);
    if (value.compareTo(new BigDecimal(min)) < 0 || value.compareTo(new BigDecimal(max)) > 0) {
      throw new IllegalArgumentException(name + " must be between " + min + " and " + max);
    }
  }
}
