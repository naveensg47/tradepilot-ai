package ai.tradepilot.notification.feed;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.notification.Alert;
import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.notification.AlertType;
import ai.tradepilot.signal.basis.StrategyName;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Words the two messages about a new strategy's trial (ADR-0157): it is over and the strategy
 * trades from now on, or it goes on because practice went badly. Both share the "Strategy check"
 * switch.
 *
 * <p>Where the orders go is looked up when the message is written, so it never says "testnet" while
 * the real account is in use.
 */
@Component
public class TrialAlertComposer {

  private final AlertSettings settings;
  private final TradingAccountService accounts;
  private final ExchangeGateway exchange;

  /**
   * @param settings instrument names
   * @param accounts whether the account sends orders or only practises
   * @param exchange tells the testnet from the real account
   */
  public TrialAlertComposer(
      AlertSettings settings, TradingAccountService accounts, ExchangeGateway exchange) {
    this.settings = settings;
    this.accounts = accounts;
    this.exchange = exchange;
  }

  /**
   * "Trial over": the strategy trades from now on.
   *
   * @param row the ended trial
   * @return the alert
   */
  public Alert passed(TrialRow row) {
    return new Alert(
        AlertType.STRATEGY_HEALTH,
        "🎓 Trial over: " + who(row) + "\n\nPractice: " + practice(row) + "\n" + whatNow(row));
  }

  /**
   * "Trial goes on": the days are over, but practice lost too much.
   *
   * @param row the running trial
   * @return the alert
   */
  public Alert extended(TrialRow row) {
    return new Alert(
        AlertType.STRATEGY_HEALTH,
        "⏳ Trial goes on: "
            + who(row)
            + "\n\nPractice went badly: "
            + practice(row)
            + "\nIt keeps practising and places no orders. It starts by itself once practice has"
            + " recovered, and you get a message then. You can start or stop it on the Strategies"
            + " page.");
  }

  /** For example "Copper Bison" and below it "Bitcoin swing strategy (Breakout)". */
  private String who(TrialRow row) {
    TradingStyle style = TradingStyle.valueOf(row.style());
    String market =
        "%s %s strategy"
            .formatted(settings.nameOf(row.symbol()), style.name().toLowerCase(Locale.ROOT));
    String kind =
        row.family() == null
            ? ""
            : " (" + StrategyName.of(SetupFamily.valueOf(row.family())).name() + ")";
    String name = StrategyNickname.of(style, row.strategyId());
    return (name == null ? "" : name + "\n") + market + kind;
  }

  /** The practice trades in plain words, without the unit R. */
  private static String practice(TrialRow row) {
    String running =
        row.open() == 0
            ? ""
            : row.open() == 1 ? " 1 is still running." : " " + row.open() + " are still running.";
    if (row.closed() == 0) {
      return (row.open() == 0 ? "it found no trade." : "no trade has finished yet.") + running;
    }
    String result =
        String.format(
            Locale.ENGLISH, "%.1f times the amount risked on one trade", Math.abs(row.totalR()));
    String total =
        Math.abs(row.totalR()) < 0.05
            ? "about break-even"
            : (row.totalR() > 0 ? "a gain of " : "a loss of ") + result;
    return "%d of %d %s won, %s, after costs.%s"
        .formatted(
            row.wins(), row.closed(), row.closed() == 1 ? "trade" : "trades", total, running);
  }

  /** What the strategy does from now on, by where this account's orders go. */
  private String whatNow(TrialRow row) {
    if (accounts.modeOf(row.userId()) != TradingMode.EXCHANGE) {
      return "It is in use from now on, but your account is set to practice, so no orders are sent.";
    }
    return exchange.isTestnet()
        ? "From now on it places orders on the Delta testnet by itself, while the autopilot is on."
        : "From now on it can place real-money orders on Delta, while the autopilot is on and only"
            + " when the AI agrees.";
  }
}
