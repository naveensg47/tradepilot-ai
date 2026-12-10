/**
 * Setup rules shared by research and live trading (ADR-0030, ADR-0031): candles as primitive
 * arrays, indicators computed once per series, and the entry rule of every setup family. The
 * strategy search finds a family and its numbers; the live pipeline then fires on the same rule, so
 * an adopted strategy trades the way it was tested.
 */
package ai.tradepilot.analysis.setup;
