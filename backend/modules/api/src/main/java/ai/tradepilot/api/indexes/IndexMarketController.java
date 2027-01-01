package ai.tradepilot.api.indexes;

import ai.tradepilot.indexes.CandleInterval;
import ai.tradepilot.indexes.IndexMarketData;
import ai.tradepilot.indexes.IndexMarketData.MarketState;
import ai.tradepilot.indexes.IndexSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Prices of Nifty 50 and Sensex for the Zerodha pages (ADR-0198): candles, the state of the day and
 * weekly options. Read only. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/indexes")
public class IndexMarketController {

  private final IndexMarketData data;

  /**
   * @param data market data
   */
  public IndexMarketController(IndexMarketData data) {
    this.data = data;
  }

  /**
   * Candles for the chart.
   *
   * @param market key of the index
   * @param interval {@code 1m}, {@code 5m}, {@code 15m}, {@code 1h} or {@code 1d}
   * @return the candles, oldest first
   */
  @GetMapping("/candles")
  public CandlesView candles(@RequestParam String market, @RequestParam String interval) {
    CandleInterval length =
        CandleInterval.of(interval).orElseThrow(() -> badRequest("Unknown interval"));
    List<CandleDto> candles =
        data.candles(find(market), length).stream()
            .map(c ->
                new CandleDto(
                    c.start().getEpochSecond(),
                    money(c.open()),
                    money(c.high()),
                    money(c.low()),
                    money(c.close())))
            .toList();
    Instant at = candles.isEmpty() ? null : Instant.ofEpochSecond(candles.getLast().time());
    return new CandlesView(market, interval, at, candles);
  }

  /**
   * The newest trading day of an index.
   *
   * @param market key of the index
   * @return its state
   */
  @GetMapping("/state")
  public StateView state(@RequestParam String market) {
    MarketState s = data.state(find(market));
    Double change =
        s.last() == null || s.previousClose() == null ? null : s.last() - s.previousClose();
    return new StateView(
        market,
        s.market().name(),
        s.open(),
        s.nextOpen(),
        money(s.last()),
        s.at(),
        money(change),
        change == null ? null : money(change / s.previousClose() * 100),
        money(s.dayOpen()),
        money(s.dayHigh()),
        money(s.dayLow()),
        money(s.openingHigh()),
        money(s.openingLow()),
        money(s.previousHigh()),
        money(s.previousLow()),
        money(s.previousClose()),
        money(s.average50()),
        money(s.vix()),
        s.vixAt());
  }

  /**
   * Weekly options near the price.
   *
   * @param market key of the index
   * @return the options; without strikes when prices could not be read
   */
  @GetMapping("/option-chain")
  public OptionChainView optionChain(@RequestParam String market) {
    IndexSettings.Market index = find(market);
    return data.optionChain(index)
        .map(c ->
            new OptionChainView(
                market,
                money(c.spot()),
                c.at(),
                c.expiry(),
                money(c.vix()),
                index.lotSize(),
                true,
                c.strikes().stream()
                    .map(s ->
                        new StrikeDto(
                            s.strike(),
                            money(s.call()),
                            money(s.put()),
                            money(s.callDayLoss()),
                            money(s.putDayLoss())))
                    .toList()))
        .orElseGet(() ->
            new OptionChainView(market, null, null, null, null, index.lotSize(), true, List.of()));
  }

  /** Finds an index or answers 400. */
  private IndexSettings.Market find(String key) {
    return data.market(key).orElseThrow(() -> badRequest("Unknown market"));
  }

  /** A request the caller must change. */
  private static ResponseStatusException badRequest(String reason) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
  }

  /** Two decimals, or null for an unknown number. */
  private static BigDecimal money(Double value) {
    return value == null ? null : BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
  }

  /**
   * Candles of one index.
   *
   * @param market key of the index
   * @param interval length of a candle
   * @param at start of the newest candle, or {@code null} when none could be read
   * @param candles oldest first
   */
  public record CandlesView(String market, String interval, Instant at, List<CandleDto> candles) {}

  /**
   * One candle.
   *
   * @param time its start in Unix seconds
   * @param open first price
   * @param high highest price
   * @param low lowest price
   * @param close last price
   */
  public record CandleDto(
      long time, BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal close) {}

  /**
   * The newest trading day; unknown numbers are {@code null}.
   *
   * @param market key of the index
   * @param name shown name
   * @param open whether the exchanges trade now
   * @param nextOpen when they open next, {@code null} while they trade
   * @param last newest price
   * @param at start of the newest one minute candle
   * @param changePoints points since the previous close
   * @param changePct percent since the previous close
   * @param dayOpen first price of the day
   * @param dayHigh highest price of the day
   * @param dayLow lowest price of the day
   * @param openingHigh highest price of the first 15 minutes
   * @param openingLow lowest price of the first 15 minutes
   * @param previousHigh high of the trading day before
   * @param previousLow low of the trading day before
   * @param previousClose close of the trading day before
   * @param average50 average close of 50 days
   * @param vix India VIX
   * @param vixAt start of its newest candle
   */
  public record StateView(
      String market,
      String name,
      boolean open,
      Instant nextOpen,
      BigDecimal last,
      Instant at,
      BigDecimal changePoints,
      BigDecimal changePct,
      BigDecimal dayOpen,
      BigDecimal dayHigh,
      BigDecimal dayLow,
      BigDecimal openingHigh,
      BigDecimal openingLow,
      BigDecimal previousHigh,
      BigDecimal previousLow,
      BigDecimal previousClose,
      BigDecimal average50,
      BigDecimal vix,
      Instant vixAt) {}

  /**
   * Weekly options near the price.
   *
   * @param market key of the index
   * @param spot index price used
   * @param at time of that price
   * @param expiry last trading day of the options
   * @param vix India VIX used
   * @param lotSize units in one lot
   * @param estimated whether the option prices are estimates
   * @param strikes strikes, lowest first
   */
  public record OptionChainView(
      String market,
      BigDecimal spot,
      Instant at,
      LocalDate expiry,
      BigDecimal vix,
      int lotSize,
      boolean estimated,
      List<StrikeDto> strikes) {}

  /**
   * One strike.
   *
   * @param strike strike
   * @param call price of the call in points
   * @param put price of the put in points
   * @param callDayLoss rupees one lot of the call loses in a day if the index stands still
   * @param putDayLoss the same for the put
   */
  public record StrikeDto(
      int strike, BigDecimal call, BigDecimal put, BigDecimal callDayLoss, BigDecimal putDayLoss) {}
}
