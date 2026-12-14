/**
 * Trade-map replay (ADR-0063, Phase A): every ready trade the AI left on its trade map, replayed on
 * real-market 1-minute candles with the live arming rules ({@link
 * ai.tradepilot.signal.ailed.ArmedTrade}) and the backtest's fees and slippage. It answers "would
 * the AI's own plans have made money after costs?" without a single AI call, which the live
 * scorecard alone cannot do on testnet fills.
 *
 * <p>{@link ai.tradepilot.backtest.mapreplay.MapReplayEngine} and {@link
 * ai.tradepilot.backtest.mapreplay.MapReplaySummary} are pure; {@link
 * ai.tradepilot.backtest.mapreplay.MapReplayService} loads the ideas and candles.
 */
package ai.tradepilot.backtest.mapreplay;
