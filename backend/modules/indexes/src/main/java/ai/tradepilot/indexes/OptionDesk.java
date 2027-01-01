package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Chooses the options of a paper trade and prices them, all from the index and India VIX. */
final class OptionDesk {

  /** Spreads are this share of the index wide, rounded to 100 points. */
  private static final double INTRADAY_WIDTH = 0.01;

  private static final double SWING_WIDTH = 0.02;

  private final IndexOptionSettings settings;
  private final TradingDays tradingDays;

  /**
   * @param settings option contracts and volatility
   * @param tradingDays exchange calendar
   */
  OptionDesk(IndexOptionSettings settings, TradingDays tradingDays) {
    this.settings = settings;
    this.tradingDays = tradingDays;
  }

  /**
   * The options a new trade holds, at the prices really paid or got.
   *
   * @param market key of the index
   * @param type kind of trade
   * @param side which way the index should go
   * @param spot index price
   * @param vix India VIX
   * @param at the moment
   * @return one option for a scalp, two for the spreads
   */
  List<OptionLeg> open(
      String market, PaperType type, Side side, double spot, double vix, Instant at) {
    IndexOptionSettings.Contract contract = settings.contract(market);
    LocalDate day = at.atZone(TradingDays.INDIA).toLocalDate();
    LocalDate expiry =
        tradingDays.expiry(day, contract.expiryDay(), type == PaperType.SWING ? 1 : 0);
    int strike = (int) Math.round(spot / contract.strikeStep()) * contract.strikeStep();
    boolean up = side == Side.BUY;
    return switch (type) {
      case SCALP -> List.of(leg(Side.BUY, up, strike, expiry, spot, vix, at));
      // Sold on the side the price moves away from; the bought one further out caps the loss.
      case INTRADAY ->
          List.of(
              leg(Side.SELL, !up, strike, expiry, spot, vix, at),
              leg(
                  Side.BUY,
                  !up,
                  strike + (up ? -1 : 1) * width(spot, INTRADAY_WIDTH),
                  expiry,
                  spot,
                  vix,
                  at));
      case SWING ->
          List.of(
              leg(Side.BUY, up, strike, expiry, spot, vix, at),
              leg(
                  Side.SELL,
                  up,
                  strike + (up ? 1 : -1) * width(spot, SWING_WIDTH),
                  expiry,
                  spot,
                  vix,
                  at));
    };
  }

  /** The most a trade can lose, in points. */
  static double risk(PaperType type, List<OptionLeg> legs) {
    double paid = 0;
    for (OptionLeg leg : legs) {
      paid += (leg.side() == Side.BUY ? 1 : -1) * leg.entry().doubleValue();
    }
    return type == PaperType.INTRADAY
        ? Math.abs(legs.getFirst().strike() - legs.getLast().strike()) + paid
        : paid;
  }

  /** The options at the prices closing them now would bring. */
  List<OptionLeg> closing(List<OptionLeg> legs, double spot, double vix, Instant at) {
    return legs.stream()
        .map(l ->
            l.at(
                OptionCosts.filled(
                    value(l.strike(), l.call(), l.expiry(), spot, vix, at), l.side() == Side.SELL)))
        .toList();
  }

  /** The options at what they are worth on expiry. */
  static List<OptionLeg> expired(List<OptionLeg> legs, double index) {
    return legs.stream().map(l -> l.at(OptionCosts.points(l.atExpiry(index)))).toList();
  }

  /** One new option. */
  private OptionLeg leg(
      Side side, boolean call, int strike, LocalDate expiry, double spot, double vix, Instant at) {
    double value = value(strike, call, expiry, spot, vix, at);
    BigDecimal entry = OptionCosts.filled(value, side == Side.BUY);
    return new OptionLeg(side, call, strike, expiry, entry, entry);
  }

  /** Estimated worth of an option at a moment. */
  private double value(
      int strike, boolean call, LocalDate expiry, double spot, double vix, Instant at) {
    LocalDate day = at.atZone(TradingDays.INDIA).toLocalDate();
    double years =
        OptionPricer.years(tradingDays.between(day, expiry), IndexMarketData.minuteOf(at));
    return OptionPricer.price(spot, strike, vix / 100 * settings.vixShare(), years, call);
  }

  /** Width of a spread in points. */
  private static int width(double spot, double share) {
    return (int) Math.max(1, Math.round(spot * share / 100)) * 100;
  }
}
