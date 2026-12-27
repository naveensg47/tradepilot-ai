package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.api.market.TimeRanges;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.autopilot.TradingProperties;
import ai.tradepilot.execution.autopilot.WalletEquity;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.execution.manager.TradeManager;
import ai.tradepilot.execution.precheck.PreTradeCheckRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.style.SignalTypes;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Real trades (Phase 2c, ADR-0024): the account's trading mode, the trades the autopilot sent, and
 * what the exchange shows right now, and a close by hand (ADR-0026). There is deliberately no
 * endpoint to place or loosen an order by hand: manual trading arrives in Phase 4 behind the same
 * discipline layer. Closing is allowed at any time because it only lowers risk.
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
  private final TradeManagementRepository plans;
  private final TradeManager manager;
  private final PreTradeCheckRepository checks;
  private final SignalTypes signalTypes;
  private final StrategyBasisReader strategies;

  /**
   * @param accounts trading modes
   * @param trades trade store
   * @param exchange the trading venue (live positions and orders)
   * @param wallet wallet balance
   * @param properties settlement asset
   * @param clock time source
   * @param plans the trade manager's state per trade
   * @param manager closes a trade by hand
   * @param checks the setup grade each trade was sized by (ADR-0064)
   * @param signalTypes each trade's type and planned targets (ADR-0114)
   * @param strategies the strategy each trade is based on (ADR-0129)
   */
  public TradesController(
      TradingAccountService accounts,
      TradeRepository trades,
      ExchangeGateway exchange,
      WalletEquity wallet,
      TradingProperties properties,
      Clock clock,
      TradeManagementRepository plans,
      TradeManager manager,
      PreTradeCheckRepository checks,
      SignalTypes signalTypes,
      StrategyBasisReader strategies) {
    this.accounts = accounts;
    this.trades = trades;
    this.exchange = exchange;
    this.wallet = wallet;
    this.properties = properties;
    this.clock = clock;
    this.plans = plans;
    this.manager = manager;
    this.checks = checks;
    this.signalTypes = signalTypes;
    this.strategies = strategies;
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
   * The account's real trades. With a range, the trades that finished in it, plus every trade still
   * running.
   *
   * @param principal signed-in user
   * @param from only from this moment on, inclusive (optional, ADR-0117)
   * @param to only before this moment (optional)
   * @param venue finished trades of this Delta account only, {@code TESTNET} or {@code LIVE}; both
   *     when left out (ADR-0153)
   * @param limit maximum rows, 1 to 200
   * @return trades, newest first
   */
  @GetMapping("/trades")
  public List<TradeView> trades(
      Principal principal,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(required = false) ExchangeVenue venue,
      @RequestParam(defaultValue = "50") int limit) {
    if (limit < 1 || limit > MAX_TRADES) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_TRADES);
    }
    List<ManagedTrade> recent =
        trades.recent(Accounts.of(principal), venue, TimeRanges.of(from, to), limit);
    Map<Long, ExchangeVenue> venues =
        trades.venuesOf(recent.stream().map(ManagedTrade::id).toList());
    List<Long> decisions = recent.stream().map(ManagedTrade::decisionId).distinct().toList();
    Map<Long, SignalTypes.SignalType> types = signalTypes.byDecision(decisions);
    Map<Long, StrategyBasis> bases = strategies.byDecision(decisions);
    return recent.stream()
        .map(t -> view(t, venues.get(t.id()), types.get(t.decisionId()), bases.get(t.decisionId())))
        .toList();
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
        view(
            t,
            trades.venueOf(id),
            signalTypes.byDecision(List.of(t.decisionId())).get(t.decisionId()),
            strategies.byDecision(List.of(t.decisionId())).get(t.decisionId())),
        trades.events(id).stream().map(TradeDetailView.Step::from).toList());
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
    if (accounts.designatedOwner().filter(user::equals).isEmpty()) {
      return empty(now, asset, "Only the designated exchange owner can view the wallet.");
    }
    if (!exchange.tradingConfigured()) {
      return empty(now, asset, "No Delta API key is set up yet (see docs/setup/credentials.md).");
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

  /**
   * Closes a trade by hand: an open position at market, a waiting entry by cancelling it.
   * Reconciliation records the close with its fills and fees a few seconds later.
   *
   * @param principal signed-in user
   * @param id trade id
   * @return what was done, in plain words
   * @throws ResponseStatusException 404 when it does not exist or belongs to another account, 409
   *     when it is already finished, 502 when Delta could not be reached
   */
  @PostMapping("/trades/{id}/close")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public CloseView close(Principal principal, @PathVariable long id) {
    UUID user = Accounts.of(principal);
    try {
      String done = manager.closeByHand(user, id);
      log.info("User {} closed trade {} by hand: {}", user, id, done);
      return new CloseView(done);
    } catch (NoSuchElementException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such trade");
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    } catch (ExchangeException e) {
      log.warn("Close of trade {} failed at the exchange: {}", id, e.getMessage());
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY,
          "Could not reach Delta. The stop-loss on Delta still protects the trade.");
    }
  }

  /**
   * A trade with the manager's state, the setup grade it was sized by, its Delta account, its trade
   * type with the planned targets (ADR-0114) and its strategy (ADR-0129).
   */
  private TradeView view(
      ManagedTrade t, ExchangeVenue venue, SignalTypes.SignalType type, StrategyBasis strategy) {
    return TradeView.from(
        t,
        plans.find(t.id()).orElse(null),
        checks.gradeOf(t.preTradeCheckId()).orElse(null),
        venue,
        type,
        strategy);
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

  /**
   * Answer of {@code POST /trades/{id}/close}.
   *
   * @param message what was done, in plain words
   */
  public record CloseView(String message) {}
}
