package ai.tradepilot.analysis.indicator;

/**
 * Indicator values at one closed candle. Doubles are fine here: indicators are approximations used
 * for judgement; prices that reach an order are recomputed as {@code BigDecimal} and rounded to the
 * tick size by the signal module.
 *
 * @param close closing price
 * @param ema20 20-period exponential moving average of the close
 * @param ema50 50-period EMA
 * @param ema200 200-period EMA
 * @param ema50SlopePct change of EMA 50 over the slope window, in percent
 * @param rsi14 14-period relative strength index (0-100)
 * @param macd MACD line (EMA 12 minus EMA 26)
 * @param macdSignal 9-period EMA of the MACD line
 * @param macdHistogram MACD minus signal
 * @param adx14 14-period average directional index: trend strength, 0-100
 * @param plusDi14 positive directional indicator
 * @param minusDi14 negative directional indicator
 * @param atr14 14-period average true range, in price units
 * @param atrPct ATR as a percentage of the close
 * @param atrPercentile where today's ATR% sits among the last ~90 days (0-100)
 * @param bbWidth Bollinger band (20, 2) width as a percentage of the middle band
 * @param bbWidthPercentile where today's band width sits among the last ~90 days (0-100)
 * @param bbPercentB position of the close inside the bands (0 = lower band, 1 = upper band)
 * @param volumeRatio this candle's volume divided by the 20-candle average volume
 * @param swingHigh highest high of the swing lookback window
 * @param swingLow lowest low of the swing lookback window
 * @param rangeAtr this candle's high-low range in multiples of the previous ATR
 * @param gapAtr gap between this open and the previous close, in multiples of the previous ATR
 */
public record IndicatorSnapshot(
    double close,
    double ema20,
    double ema50,
    double ema200,
    double ema50SlopePct,
    double rsi14,
    double macd,
    double macdSignal,
    double macdHistogram,
    double adx14,
    double plusDi14,
    double minusDi14,
    double atr14,
    double atrPct,
    double atrPercentile,
    double bbWidth,
    double bbWidthPercentile,
    double bbPercentB,
    double volumeRatio,
    double swingHigh,
    double swingLow,
    double rangeAtr,
    double gapAtr) {}
