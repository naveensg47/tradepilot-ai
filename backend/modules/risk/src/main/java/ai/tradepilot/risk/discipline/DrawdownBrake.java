package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;

/**
 * The drawdown brake (ADR-0110) as a pure function, so the live engine and tests read the same
 * rule. It walks the account's closed trades in the order they closed and keeps a running realised
 * balance:
 *
 * <ol>
 *   <li>While trading normally, the best balance so far is the <b>peak</b>. When the balance falls
 *       {@code brakePct} percent below the peak, <b>Recovery mode</b> starts.
 *   <li>In Recovery mode the lowest balance is the <b>low</b>. When the balance climbs back to
 *       halfway between the low and the peak (half of the fall won back), Recovery mode ends.
 *   <li>After it ends, the balance at that moment is the new peak. The brake starts again only on a
 *       fresh fall of {@code brakePct} from there, so it never flips on and off around one level.
 * </ol>
 *
 * <p>Balances come from realised trades only, anchored on today's balance: the balance after a
 * trade is today's balance minus the profit of every later trade. A deposit or withdrawal moves
 * every point by the same amount, so it never starts or ends the brake by itself.
 *
 * <p>Because the state is rebuilt from the ledger each time, nothing is held in memory and a
 * restart never ends Recovery mode early. Only trades in the {@link #LOOKBACK} count, so a fall
 * from a peak months ago does not brake today.
 */
public final class DrawdownBrake {

  /** How far back closed trades count for the peak. */
  public static final Duration LOOKBACK = Duration.ofDays(90);

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  /** Not instantiable. */
  private DrawdownBrake() {}

  /**
   * Walks the closed trades and says whether Recovery mode is on now.
   *
   * @param pnls realised profit of each closed trade in the order they closed (negative for a loss)
   * @param balanceNow the account's balance now
   * @param brakePct fall from the peak, in percent, that starts Recovery mode; 0 or less is off
   * @return where the account stands; {@link Drawdown#OFF} when the rule is off or the balance is
   *     unknown
   */
  public static Drawdown evaluate(
      List<BigDecimal> pnls, BigDecimal balanceNow, BigDecimal brakePct) {
    if (brakePct == null || brakePct.signum() <= 0 || balanceNow == null) {
      return Drawdown.OFF;
    }
    BigDecimal total = BigDecimal.ZERO;
    for (BigDecimal p : pnls) {
      total = total.add(p);
    }
    // Balance before the first trade in the window; every later balance is start + running total.
    BigDecimal start = balanceNow.subtract(total);
    BigDecimal balance = start;
    BigDecimal peak = start;
    BigDecimal low = start;
    boolean braking = false;
    for (BigDecimal p : pnls) {
      balance = balance.add(p);
      if (braking) {
        low = low.min(balance);
        if (balance.compareTo(recoverAt(peak, low)) >= 0) {
          braking = false;
          peak = balance;
        }
      } else {
        peak = peak.max(balance);
        if (fallPct(peak, balance).compareTo(brakePct) >= 0) {
          braking = true;
          low = balance;
        }
      }
    }
    BigDecimal fall = fallPct(peak, balanceNow);
    return new Drawdown(
        brakePct,
        braking,
        money(peak),
        money(balanceNow),
        fall,
        braking ? money(low) : null,
        braking ? money(recoverAt(peak, low)) : null);
  }

  /** The balance halfway back from the low to the peak. */
  private static BigDecimal recoverAt(BigDecimal peak, BigDecimal low) {
    return low.add(peak.subtract(low).divide(BigDecimal.TWO, 8, RoundingMode.HALF_UP));
  }

  /** How far {@code balance} is below {@code peak}, in percent of the peak; zero at or above it. */
  static BigDecimal fallPct(BigDecimal peak, BigDecimal balance) {
    if (peak.signum() <= 0 || balance.compareTo(peak) >= 0) {
      return BigDecimal.ZERO;
    }
    return peak.subtract(balance).multiply(HUNDRED).divide(peak, 2, RoundingMode.HALF_UP);
  }

  /** Rounds to cents. */
  private static BigDecimal money(BigDecimal amount) {
    return amount.setScale(2, RoundingMode.HALF_UP);
  }

  /**
   * Where the account stands against its best balance (ADR-0110). The wording built from it never
   * promises a recovery: it only says what the autopilot does after a fall.
   *
   * @param brakePct fall in percent that starts Recovery mode; {@code null} when the rule is off
   * @param recovering {@code true} while Recovery mode halves the risk per trade
   * @param peak best realised balance the fall is measured from
   * @param balance balance now
   * @param fallPct how far the balance is below the peak now, in percent
   * @param low lowest balance since Recovery mode started; {@code null} when not recovering
   * @param recoverAt balance at which Recovery mode ends; {@code null} when not recovering
   */
  public record Drawdown(
      BigDecimal brakePct,
      boolean recovering,
      BigDecimal peak,
      BigDecimal balance,
      BigDecimal fallPct,
      BigDecimal low,
      BigDecimal recoverAt) {

    /** The rule is off. */
    public static final Drawdown OFF = new Drawdown(null, false, null, null, null, null, null);

    /** Returns {@code true} when the rule is on. */
    public boolean on() {
      return brakePct != null;
    }
  }
}
