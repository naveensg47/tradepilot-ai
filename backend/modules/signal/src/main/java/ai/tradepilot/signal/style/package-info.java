/**
 * Trading styles (ADR-0029): the trader picks Scalp, Intraday or Swing per instrument, and the
 * style sets the candle size, the stop and target rules and how picky the entry rules are. The
 * decision pipeline asks {@link ai.tradepilot.signal.style.TradingStyleService} at every candle
 * close and ignores closes of the other sizes. Risk limits and the kill switch do not depend on the
 * style.
 */
package ai.tradepilot.signal.style;
