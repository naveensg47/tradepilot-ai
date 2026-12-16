package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * The discipline layer's counting rules as pure functions (ADR-0027). The live engine and gate call
 * them with facts from the trade ledger; the backtest calls them with facts from its simulated
 * trades. One implementation means a backtest can never be more lenient than live trading.
 */
public final class DisciplineRules {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  /** Not instantiable. */
  private DisciplineRules() {}

  /**
   * The day's loss limit in money.
   *
   * @param equity equity at the last daily reset
   * @param s the account's settings
   * @return the limit, rounded to cents
   */
  public static BigDecimal lossLimit(BigDecimal equity, DisciplineSettings s) {
    return equity.multiply(s.dailyLossPct()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
  }

  /**
   * Has the day's realised loss reached the limit?
   *
   * @param pnlToday realised profit since the reset (negative for a loss)
   * @param lossLimit the limit from {@link #lossLimit}
   * @return {@code true} when trading must stop for the day
   */
  public static boolean lossLimitHit(BigDecimal pnlToday, BigDecimal lossLimit) {
    return lossLimit.signum() > 0 && pnlToday.negate().compareTo(lossLimit) >= 0;
  }

  /**
   * The day's gain, in money, at which a good day is protected (ADR-0068).
   *
   * @param equity equity at the last daily reset
   * @param s the account's settings
   * @return the gain, rounded to cents, or {@code null} when the rule is off
   */
  public static BigDecimal goodDayTarget(BigDecimal equity, DisciplineSettings s) {
    if (s.goodDayPct().signum() <= 0 || equity == null || equity.signum() <= 0) {
      return null;
    }
    return equity.multiply(s.goodDayPct()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
  }

  /**
   * Has the day's realised profit reached the good-day level?
   *
   * @param pnlToday realised profit since the reset (negative for a loss)
   * @param target the level from {@link #goodDayTarget}, or {@code null} when off
   * @return {@code true} when the rest of the day is protected
   */
  public static boolean goodDayReached(BigDecimal pnlToday, BigDecimal target) {
    return target != null && target.signum() > 0 && pnlToday.compareTo(target) >= 0;
  }

  /**
   * The settings for the rest of a protected good day traded at half size (ADR-0068): risk per
   * trade halved, never below the setting's minimum. Never stored, so the trader's own setting is
   * back at the next reset.
   *
   * @param s the settings in force
   * @return the copy with half the risk
   */
  public static DisciplineSettings halfSize(DisciplineSettings s) {
    BigDecimal half =
        s.riskPct()
            .divide(BigDecimal.TWO, 2, RoundingMode.DOWN)
            .max(DisciplineSetting.RISK_PCT.min());
    return s.with(DisciplineSetting.RISK_PCT, half);
  }

  /**
   * Are the day's trades used up?
   *
   * @param tradesToday entries since the reset
   * @param s the account's settings
   * @return {@code true} when no more entries are allowed today
   */
  public static boolean tradesUsed(int tradesToday, DisciplineSettings s) {
    return tradesToday >= s.maxTradesPerDay();
  }

  /**
   * Losses in a row, newest first.
   *
   * @param recent closed trades, newest first
   * @return how many of the newest trades in a row were losses
   */
  public static int lossStreak(List<TradeLedger.ClosedTrade> recent) {
    int streak = 0;
    for (TradeLedger.ClosedTrade t : recent) {
      if (!t.isLoss()) {
        break;
      }
      streak++;
    }
    return streak;
  }

  /**
   * When the cooldown after a losing streak ends.
   *
   * @param recent closed trades, newest first (at least {@code lossStreak} of them when available)
   * @param s the account's settings
   * @param now the current time
   * @return the end of the cooldown, or {@code null} when there is none now
   */
  public static Instant cooldownUntil(
      List<TradeLedger.ClosedTrade> recent, DisciplineSettings s, Instant now) {
    if (recent.isEmpty() || lossStreak(recent) < s.lossStreak()) {
      return null;
    }
    Instant until = recent.getFirst().closedAt().plus(Duration.ofMinutes(s.cooldownMinutes()));
    return now.isBefore(until) ? until : null;
  }

  /**
   * The risk a new trade may take: the setting (never above its hard cap), no more than the last
   * trade's risk when that trade lost (no size-up after a loss), and no more than requested.
   *
   * @param s the account's settings
   * @param lastClosed the newest closed trade, or {@code null}
   * @param requested risk the signal asks for, percent of equity
   * @return the allowed risk, percent of equity
   */
  public static BigDecimal allowedRisk(
      DisciplineSettings s, TradeLedger.ClosedTrade lastClosed, BigDecimal requested) {
    return allowedRisk(s, lastClosed, requested, BigDecimal.ONE);
  }

  /**
   * The risk a new trade may take when its size depends on the setup's quality (ADR-0064): the
   * setting (never above its hard cap) and the request, times the setup's share, and then no more
   * than the last trade's risk when that trade lost. The share is applied to the full risk, not to
   * the after-loss cap, so weaker setups after a loss do not shrink step by step.
   *
   * @param s the account's settings
   * @param lastClosed the newest closed trade, or {@code null}
   * @param requested risk the signal asks for, percent of equity, or {@code null}
   * @param share share of the full risk the setup may use, above 0 and at most 1
   * @return the allowed risk, percent of equity
   * @throws IllegalArgumentException when the share is not in (0, 1]
   */
  public static BigDecimal allowedRisk(
      DisciplineSettings s,
      TradeLedger.ClosedTrade lastClosed,
      BigDecimal requested,
      BigDecimal share) {
    if (share == null || share.signum() <= 0 || share.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("share must be above 0 and at most 1");
    }
    BigDecimal risk = s.riskPct().min(DisciplineSetting.RISK_PCT.max());
    if (requested != null) {
      risk = risk.min(requested);
    }
    if (share.compareTo(BigDecimal.ONE) < 0) {
      risk = risk.multiply(share).setScale(4, RoundingMode.DOWN).stripTrailingZeros();
    }
    if (lastClosed != null && lastClosed.isLoss() && lastClosed.riskPct() != null) {
      risk = risk.min(lastClosed.riskPct());
    }
    return risk;
  }
}
