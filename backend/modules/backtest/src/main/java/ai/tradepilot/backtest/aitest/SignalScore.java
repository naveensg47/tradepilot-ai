package ai.tradepilot.backtest.aitest;

/**
 * The AI's verdict on one past signal, beside what the trade made (ADR-0142).
 *
 * @param agreed whether live trading would have taken the trade after this verdict
 * @param resultR what the trade made after costs, in multiples of the risk
 */
public record SignalScore(boolean agreed, double resultR) {}
