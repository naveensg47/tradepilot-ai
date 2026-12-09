/**
 * Which candle size each instrument's signals use (ADR-0025): 15 minutes, 1 hour or 4 hours. The
 * decision pipeline asks {@link ai.tradepilot.signal.timeframe.SignalTimeframeService} at every
 * candle close and ignores closes of the other sizes.
 */
package ai.tradepilot.signal.timeframe;
