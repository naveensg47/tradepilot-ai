package ai.tradepilot.backtest.pastday;

/**
 * A past day with the trades of the rules (ADR-0200).
 *
 * @param market the market, with its days
 * @param chart its prices
 * @param rules what the strategies did
 */
public record PastDayView(DayMarket market, DayChart chart, DayResult rules) {}
