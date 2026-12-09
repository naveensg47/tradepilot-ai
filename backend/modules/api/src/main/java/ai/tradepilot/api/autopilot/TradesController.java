package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.autopilot.TradingProperties;
import ai.tradepilot.execution.autopilot.WalletEquity;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Real trades (Phase 2c, ADR-0024): the account's trading mode, the trades the autopilot sent, and
 * what the exchange shows right now. There is deliberately no endpoint to place, move or cancel an
 * order by hand: manual trading arrives in Phase 4 behind the same discipline layer, and the kill
 * switch already closes everything.
 */
@RestController
@RequestMapping("/api/v1/autopilot")
public class TradesController {

  private static final Logger log = LoggerFactory.getLogger(TradesController.class);
  private static final int MAX_TRADES = 200;

  private final TradingAccountService accounts;
  private final TradeRepository trades;
  private final ExchangeGateway exchange;
  private final WalletEquity wallet;
  private final TradingProperties properties;
  private final Clock clock;

  /**
   * @param accounts trading modes
   * @param trades trade store
   * @param exchange the trading venue (live positions and orders)
   * @param wallet wallet balance
   * @param properties settlement asset
   * @param clock time source
   */
  public TradesController(
      TradingAccountService accounts,
      TradeRepository trades,
      ExchangeGateway exchange,
      WalletEquity wallet,
      TradingProperties properties,
      Clock clock) {
    this.accounts = accounts;
    this.trades = trades;
    this.exchange = exchange;
    this.wallet = wallet;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * The account's trading mode.
   *
   * @param principal signed-in user
   * @return mode and whether exchange orders are possible
   */
  @GetMapping("/mode")
  public TradingModeView mode(Principal principal) {
    return view(Accounts.of(principal));
  }

  /**
   * Switches between paper trades and real orders on the exchange, at once.
   *
   * @param principal signed-in user
   * @param body the new mode
   * @return the mode now in force
   * @throws ResponseStatusException 400 for an unknown mode, 409 when exchange orders are not
   *     possible (the reason is in the message)
   */
  @PutMapping("/mode")
  public TradingModeView setMode(Principal principal, @RequestBody ModeRequest body) {
    UUID user = Accounts.of(principal);
    TradingMode mode;
    try {
      mode = TradingMode.valueOf(String.valueOf(body.mode()));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mode must be PAPER or EXCHANGE");
    }
    try {
      accounts.setMode(user, mode);
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
    return view(user);
  }

  /**
   * The account's real trades.
   *
   * @param principal signed-in user
   * @param limit maximum rows, 1 to 200
   * @return trades, newest first
   */
  @GetMapping("/trades")
  public List<TradeView> trades(Principal principal, @RequestParam(defaultValue = "50") int limit) {
    if (limit < 1 || limit > MAX_TRADES) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_TRADES);
    }
    return trades.recent(Accounts.of(principal), limit).stream().map(TradeView::from).toList();
  }

  /**
   * One trade with every step it went through.
   *
   * @param principal signed-in user
   * @param id trade id
   * @return the trade and its audit log
   * @throws ResponseStatusException 404 when it does not exist or belongs to another account
   */
  @GetMapping("/trades/{id}")
  public TradeDetailView trade(Principal principal, @PathVariable long id) {
    UUID user = Accounts.of(principal);
    ManagedTrade t =
        trades
            .find(id)
            .filter(x -> x.userId().equals(user))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such trade"));
    return new TradeDetailView(
        TradeView.from(t), trades.events(id).stream().map(TradeDetailView.Step::from).toList());
  }

  /**
   * What the exchange shows right now: balance, positions and open orders. Only the account that
   * trades with the exchange key sees them (Phase 2 has one key).
   *
   * @param principal signed-in user
   * @return the live view, or an explanation when it cannot be read
   */
  @GetMapping("/exchange")
  public ExchangeAccountView exchangeAccount(Principal principal) {
    UUID user = Accounts.of(principal);
    Instant now = clock.instant();
    String asset = properties.settlementAsset();
    if (!exchange.tradingConfigured()) {
      return empty(now, asset, "No Delta API key is set up yet (see docs/setup/credentials.md).");
    }
    Optional<UUID> owner = accounts.exchangeAccount();
    if (owner.isPresent() && !owner.get().equals(user)) {
      return empty(now, asset, "Another account trades with the exchange key.");
    }
    try {
      String balance = Decimals.text(wallet.fresh());
      List<ExchangeAccountView.PositionRow> positions =
          exchange.getPositions().stream()
              .filter(Position::isOpen)
              .map(ExchangeAccountView.PositionRow::from)
              .toList();
      List<ExchangeAccountView.OrderRow> orders =
          exchange.getOpenOrders().stream().map(ExchangeAccountView.OrderRow::from).toList();
      return new ExchangeAccountView(
          now, exchange.isTestnet(), asset, balance, positions, orders, null);
    } catch (RuntimeException e) {
      log.warn("Could not read the exchange account: {}", e.getMessage());
      return empty(now, asset, "Could not reach Delta just now. Try again in a moment.");
    }
  }

  /** Builds the mode view. */
  private TradingModeView view(UUID user) {
    Optional<String> blocker = accounts.exchangeBlocker(user);
    return new TradingModeView(
        accounts.modeOf(user).name(),
        blocker.isEmpty(),
        blocker.orElse(null),
        exchange.isTestnet(),
        exchange.exchangeId());
  }

  /** An exchange view without data. */
  private ExchangeAccountView empty(Instant now, String asset, String why) {
    return new ExchangeAccountView(
        now, exchange.isTestnet(), asset, null, List.of(), List.of(), why);
  }

  /**
   * Body of {@code PUT /mode}.
   *
   * @param mode PAPER or EXCHANGE
   */
  public record ModeRequest(String mode) {}
}
