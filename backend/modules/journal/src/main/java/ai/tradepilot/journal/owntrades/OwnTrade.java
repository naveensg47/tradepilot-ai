package ai.tradepilot.journal.owntrades;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/**
 * One whole trade: from the first fill until the position was back at zero.
 *
 * @param contract the market
 * @param buy whether it was a buy (long)
 * @param openedAt first fill
 * @param closedAt last fill
 * @param entryPrice average price of the fills that built the position
 * @param exitPrice average price of the fills that closed it
 * @param largestValue largest value of the position in dollars
 * @param gross result before any cost
 * @param fees trading fees and liquidation fees paid
 * @param liquidationFee part of {@code fees} that Delta charged for closing it by force
 * @param funding funding received (positive) or paid
 * @param liquidated whether Delta closed it by force
 * @param addedWhileLosing whether more was bought or sold while the trade was behind
 * @param stopSeen whether a stop or target order was set; {@code null} when Order History does not
 *     cover the trade
 * @param stopPrice trigger price of its stop-loss; the one furthest from the entry when it had
 *     several, {@code null} when none was on the losing side or the file does not say
 * @param balance account balance just before the entry; {@code null} when Asset History does not
 *     cover it
 */
public record OwnTrade(
    String contract,
    boolean buy,
    Instant openedAt,
    Instant closedAt,
    BigDecimal entryPrice,
    BigDecimal exitPrice,
    BigDecimal largestValue,
    BigDecimal gross,
    BigDecimal fees,
    BigDecimal liquidationFee,
    BigDecimal funding,
    boolean liquidated,
    boolean addedWhileLosing,
    Boolean stopSeen,
    BigDecimal stopPrice,
    BigDecimal balance) {

  /** Returns the result after fees and funding. */
  public BigDecimal net() {
    return gross.subtract(fees).add(funding);
  }

  /** Returns whether it made money after all costs. */
  public boolean win() {
    return net().signum() > 0;
  }

  /** Returns the position value divided by the balance, or {@code null} without a balance. */
  public Double timesBalance() {
    return shareOfBalance(largestValue);
  }

  /**
   * Returns an amount as a share of the balance.
   *
   * @param amount dollars
   * @return 0.5 for half the balance, or {@code null} without a balance
   */
  public Double shareOfBalance(BigDecimal amount) {
    return balance == null ? null : amount.doubleValue() / balance.doubleValue();
  }

  /** Returns how long the trade was open. */
  public Duration held() {
    return Duration.between(openedAt, closedAt);
  }
}
