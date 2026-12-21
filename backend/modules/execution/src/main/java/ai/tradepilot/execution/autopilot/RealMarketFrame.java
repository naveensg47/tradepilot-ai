package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.marketdata.live.RealMarketPrices;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Translates between the real market, where the AI plans, and the testnet, where orders go
 * (ADR-0113).
 *
 * <p>Before ADR-0113 a plan was moved to the testnet's price once, at entry, and from then on the
 * testnet's own price decided stops and targets. The gap between the two markets drifts (by up to
 * about 0.12% on 2026-12-21), so the testnet stopped out trades the real market never touched. Now
 * a testnet trade stores the gap at entry ({@code trade.price_shift}) and is judged on the real
 * market's live price moved by that same gap: the trade's stop and targets keep their exact
 * distance from the real market, whatever the testnet does. The exchange's own stop and take-profit
 * sit {@code backstop-pct} further out, so they still protect the trade if this app is down.
 *
 * <p>On the real account there is no shift and nothing changes: the exchange's price is the real
 * market, and its own stop and take-profit decide.
 */
@Component
public class RealMarketFrame {

  private static final Logger log = LoggerFactory.getLogger(RealMarketFrame.class);
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  private final Function<String, Optional<BigDecimal>> realPrices;
  private final LivePriceBook exchangePrices;
  private final TradeRepository trades;
  private final RealMarketExitSettings settings;
  private final Map<Long, Optional<BigDecimal>> shifts = new ConcurrentHashMap<>();

  /**
   * @param realPrices the real market's newest prices (absent when live prices are off)
   * @param exchangePrices the exchange's newest prices
   * @param trades where each trade's shift is stored
   * @param settings on/off and the backstop distance
   */
  @Autowired
  public RealMarketFrame(
      ObjectProvider<RealMarketPrices> realPrices,
      LivePriceBook exchangePrices,
      TradeRepository trades,
      RealMarketExitSettings settings) {
    this(
        symbol -> {
          RealMarketPrices p = realPrices.getIfAvailable();
          return p == null ? Optional.<BigDecimal>empty() : p.fresh(symbol);
        },
        exchangePrices,
        trades,
        settings);
  }

  /**
   * Explicit constructor, used by tests.
   *
   * @param realPrices the real market's fresh price per instrument
   * @param exchangePrices the exchange's newest prices
   * @param trades where each trade's shift is stored
   * @param settings on/off and the backstop distance
   */
  public RealMarketFrame(
      Function<String, Optional<BigDecimal>> realPrices,
      LivePriceBook exchangePrices,
      TradeRepository trades,
      RealMarketExitSettings settings) {
    this.realPrices = realPrices;
    this.exchangePrices = exchangePrices;
    this.trades = trades;
    this.settings = settings;
  }

  /**
   * A frame with no real-market prices and the feature off: everything is judged on the exchange's
   * prices, as before ADR-0113. For tests and callers that do not need it.
   *
   * @param exchangePrices the exchange's newest prices
   * @param trades trade store
   * @return the frame
   */
  public static RealMarketFrame exchangeOnly(LivePriceBook exchangePrices, TradeRepository trades) {
    return new RealMarketFrame(
        symbol -> Optional.empty(), exchangePrices, trades, RealMarketExitSettings.off());
  }

  /**
   * The real market's newest price, when fresh.
   *
   * @param symbol instrument
   * @return the price, or empty when none is fresh or the feature is off
   */
  public Optional<BigDecimal> realPrice(String symbol) {
    return realPrices.apply(symbol);
  }

  /**
   * The exchange's price minus the real market's, right now.
   *
   * @param symbol instrument
   * @return the gap, or empty when either price is missing
   */
  public Optional<BigDecimal> gapNow(String symbol) {
    Optional<BigDecimal> real = realPrice(symbol);
    Optional<BigDecimal> exchange = exchangePrices.price(symbol);
    if (real.isEmpty() || exchange.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(exchange.get().subtract(real.get()));
  }

  /**
   * Whether this trade's stop and targets are judged on the real market: the feature is on, the
   * trade is on the testnet and its shift was recorded.
   *
   * @param t the trade
   * @return {@code true} when the app (not the exchange) decides its exits
   */
  public boolean judgedOnRealMarket(ManagedTrade t) {
    return settings.enabled() && shiftOf(t).isPresent();
  }

  /**
   * Whether new testnet trades should be judged on the real market.
   *
   * @return {@code true} when the feature is on
   */
  public boolean enabled() {
    return settings.enabled();
  }

  /**
   * The price to manage a trade on: the real market's price moved by the trade's shift when it is
   * judged on the real market and that price is fresh, else the exchange's own price.
   *
   * @param t the trade
   * @return the price in the trade's (exchange) terms, or empty before the first price
   */
  public Optional<BigDecimal> priceFor(ManagedTrade t) {
    if (judgedOnRealMarket(t)) {
      Optional<BigDecimal> real = realPrice(t.symbol());
      if (real.isPresent()) {
        return Optional.of(real.get().add(shiftOf(t).orElseThrow()));
      }
    }
    return exchangePrices.price(t.symbol());
  }

  /**
   * Moves a price read from the real market (a candle's high or low, a swing) into the trade's
   * terms on the exchange.
   *
   * @param t the trade
   * @param realLevel a real-market price
   * @return the same level on the exchange
   */
  public BigDecimal toExchange(ManagedTrade t, BigDecimal realLevel) {
    return shiftOf(t).map(realLevel::add).orElse(realLevel);
  }

  /**
   * The stop to put on the exchange for a stop the app watches: further out by {@code backstop-pct}
   * for a trade judged on the real market, else the stop itself.
   *
   * @param t the trade
   * @param stop the stop the app watches
   * @param tick price increment
   * @return the exchange stop
   */
  public BigDecimal exchangeStop(ManagedTrade t, BigDecimal stop, BigDecimal tick) {
    if (!judgedOnRealMarket(t)) {
      return stop;
    }
    return backstop(t.direction(), stop, -1, tick);
  }

  /**
   * Stop for a new order, before the trade has a shift stored: further out by {@code backstop-pct}
   * when it will be judged on the real market.
   *
   * @param direction long or short
   * @param stop the stop the app will watch
   * @param tick price increment
   * @return the exchange stop
   */
  public BigDecimal newOrderStop(Direction direction, BigDecimal stop, BigDecimal tick) {
    return backstop(direction, stop, -1, tick);
  }

  /**
   * Take-profit for a new order: further out by {@code backstop-pct} when it will be judged on the
   * real market.
   *
   * @param direction long or short
   * @param target the final target the app will watch
   * @param tick price increment
   * @return the exchange take-profit
   */
  public BigDecimal newOrderTarget(Direction direction, BigDecimal target, BigDecimal tick) {
    return backstop(direction, target, 1, tick);
  }

  /**
   * Stores a new trade's shift and remembers it.
   *
   * @param tradeId the trade
   * @param shift testnet price minus real-market price
   */
  public void record(long tradeId, BigDecimal shift) {
    trades.recordPriceShift(tradeId, shift);
    shifts.put(tradeId, Optional.of(shift));
  }

  /**
   * Forgets the cached shifts of trades that are no longer live.
   *
   * @param liveTradeIds ids of the trades still live
   */
  public void retain(Collection<Long> liveTradeIds) {
    shifts.keySet().retainAll(liveTradeIds);
  }

  /** The trade's stored shift, cached: only testnet trades from ADR-0113 on have one. */
  private Optional<BigDecimal> shiftOf(ManagedTrade t) {
    if (t.id() == null) {
      return Optional.empty();
    }
    return shifts.computeIfAbsent(
        t.id(),
        id ->
            trades.venueOf(id) == ExchangeVenue.TESTNET
                ? trades.priceShiftOf(id)
                : Optional.empty());
  }

  /**
   * A level moved {@code backstop-pct} of itself in the trade's favour ({@code side} 1, a target)
   * or against it ({@code side} -1, a stop), rounded to the tick on the far side.
   */
  private BigDecimal backstop(Direction direction, BigDecimal level, int side, BigDecimal tick) {
    if (!settings.enabled() || settings.backstopPct().signum() <= 0) {
      return level;
    }
    BigDecimal away =
        level
            .multiply(settings.backstopPct())
            .divide(HUNDRED, 12, RoundingMode.HALF_UP)
            .multiply(BigDecimal.valueOf((long) side * direction.sign()));
    BigDecimal raw = level.add(away);
    if (tick == null || tick.signum() <= 0) {
      return raw;
    }
    RoundingMode mode = away.signum() >= 0 ? RoundingMode.CEILING : RoundingMode.FLOOR;
    BigDecimal moved = raw.divide(tick, 0, mode).multiply(tick);
    log.debug(
        "{} backstop for {}: {} -> {}", side > 0 ? "Target" : "Stop", direction, level, moved);
    return moved;
  }
}
