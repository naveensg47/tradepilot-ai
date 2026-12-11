package ai.tradepilot.backtest.research.search;

/**
 * How a strategy did in one kind of market over the whole history (ADR-0032), so the trader sees
 * where its edge comes from: "made 14R in trends, lost 6R sideways".
 *
 * @param market {@code TRENDING}, {@code RANGING} or {@code CHAOTIC} at the signal candle
 * @param trades trades whose signal came in that market
 * @param totalR sum of their results, after fees
 * @param avgR mean result per trade; zero without trades
 * @param winRatePct winners in percent; zero without trades
 */
public record RegimeSplit(
    String market, int trades, double totalR, double avgR, double winRatePct) {}
