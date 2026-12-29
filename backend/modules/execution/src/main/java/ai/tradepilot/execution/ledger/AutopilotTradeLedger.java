package ai.tradepilot.execution.ledger;

import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.autopilot.WalletEquity;
import ai.tradepilot.execution.precheck.PaperTradeLedger;
import ai.tradepilot.risk.discipline.TradeLedger;
import ai.tradepilot.risk.results.TradeResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * The ledger the discipline layer reads (Composite pattern): paper trades plus real trades. Each
 * trade lives in exactly one of them, because every discipline check records the mode it was made
 * in.
 *
 * <p>Profit is counted per mode (IR-17, ADR-0076, Naveen's decision of 16 Dec 2026): the daily loss
 * limit and the good day read only the current mode's realised profit, against that mode's equity,
 * so a paper loss never stops real trading and a paper win never halves real size. Trade count,
 * losing streak and open trades still add both modes up, so switching modes never resets them; and
 * a protection already triggered today (a locked day, a protected good day) stays until midnight
 * after a switch, so a switch can never be used to escape one.
 *
 * <p>Equity depends on the mode: an account trading on the exchange uses its real wallet balance
 * (minus profit closed since {@code at}, to get the balance at that moment); a paper account uses
 * the paper equity. If the wallet cannot be read, the last balance read is used, and before any
 * read the balance recorded with the newest trade (ADR-0110 amendment), so the discipline engine
 * never stops evaluating. Only an account that never traded there falls back to the paper equity.
 */
@Component
@Primary
public class AutopilotTradeLedger implements TradeLedger {

  private static final Logger log = LoggerFactory.getLogger(AutopilotTradeLedger.class);

  private final PaperTradeLedger paper;
  private final ExchangeTradeLedger exchange;
  private final TradingAccountService accounts;
  private final WalletEquity wallet;

  /**
   * @param paper paper trades
   * @param exchange real trades
   * @param accounts each account's mode
   * @param wallet exchange wallet balance
   */
  public AutopilotTradeLedger(
      PaperTradeLedger paper,
      ExchangeTradeLedger exchange,
      TradingAccountService accounts,
      WalletEquity wallet) {
    this.paper = paper;
    this.exchange = exchange;
    this.accounts = accounts;
    this.wallet = wallet;
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal equityAt(UUID userId, Instant at) {
    if (accounts.modeOf(userId) != TradingMode.EXCHANGE) {
      return paper.equityAt(userId, at);
    }
    BigDecimal balance;
    try {
      balance = wallet.current();
    } catch (RuntimeException e) {
      balance = wallet.lastKnown();
      String using = "the last balance read";
      if (balance == null) {
        balance = exchange.recordedBalance(userId).orElse(null);
        using = balance == null ? "paper equity" : "the balance recorded with the newest trade";
      }
      log.warn("Wallet balance unavailable ({}); using {}", e.getMessage(), using);
      if (balance == null) {
        return paper.equityAt(userId, at);
      }
    }
    return balance.subtract(exchange.realizedPnlSince(userId, at));
  }

  /** {@inheritDoc} An exchange account's balance is known once the wallet was read. */
  @Override
  public boolean equityKnown(UUID userId) {
    return accounts.modeOf(userId) != TradingMode.EXCHANGE || wallet.lastKnown() != null;
  }

  /** {@inheritDoc} The current mode's trades only (IR-17). */
  @Override
  public BigDecimal realizedPnlSince(UUID userId, Instant since) {
    return current(userId).realizedPnlSince(userId, since);
  }

  /** {@inheritDoc} The current mode's trades only (IR-17). */
  @Override
  public BigDecimal peakRealizedPnlSince(UUID userId, Instant since) {
    return current(userId).peakRealizedPnlSince(userId, since);
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal lowestRealizedPnlSince(UUID userId, Instant since) {
    return current(userId).lowestRealizedPnlSince(userId, since);
  }

  /** {@inheritDoc} The current mode's trades only (IR-17), like the daily loss limit. */
  @Override
  public List<BigDecimal> closedPnlsSince(UUID userId, Instant since) {
    return current(userId).closedPnlsSince(userId, since);
  }

  /** {@inheritDoc} The current mode's trades only (IR-17). */
  @Override
  public List<TradeResult> recentResults(UUID userId, String symbol, int limit) {
    return current(userId).recentResults(userId, symbol, limit);
  }

  /** The ledger of the account's current mode. */
  private TradeLedger current(UUID userId) {
    return accounts.modeOf(userId) == TradingMode.EXCHANGE ? exchange : paper;
  }

  /** {@inheritDoc} */
  @Override
  public int entriesSince(UUID userId, Instant since) {
    return paper.entriesSince(userId, since) + exchange.entriesSince(userId, since);
  }

  /** {@inheritDoc} Merges both, newest first. */
  @Override
  public List<ClosedTrade> recentClosed(UUID userId, int limit) {
    List<ClosedTrade> all = new ArrayList<>(paper.recentClosed(userId, limit));
    all.addAll(exchange.recentClosed(userId, limit));
    all.sort(Comparator.comparing(ClosedTrade::closedAt).reversed());
    return all.size() > limit ? List.copyOf(all.subList(0, limit)) : List.copyOf(all);
  }

  /** {@inheritDoc} The newer one of both. */
  @Override
  public Optional<ClosedTrade> lastTrendTrade(UUID userId) {
    return Stream.of(paper.lastTrendTrade(userId), exchange.lastTrendTrade(userId))
        .flatMap(Optional::stream)
        .max(Comparator.comparing(ClosedTrade::closedAt));
  }

  /** {@inheritDoc} */
  @Override
  public List<String> openSymbols(UUID userId) {
    List<String> all = new ArrayList<>(paper.openSymbols(userId));
    all.addAll(exchange.openSymbols(userId));
    return List.copyOf(all);
  }

  /** {@inheritDoc} */
  @Override
  public List<OpenTrade> openTrades(UUID userId) {
    List<OpenTrade> all = new ArrayList<>(paper.openTrades(userId));
    all.addAll(exchange.openTrades(userId));
    return List.copyOf(all);
  }
}
