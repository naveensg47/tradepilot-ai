package ai.tradepilot.backtest.aitest;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.strategy.AdoptedStrategy;

/**
 * A past signal of a found strategy and what the trade made (ADR-0142).
 *
 * @param strategy the strategy, with its fixed stop and target
 * @param direction buy or sell
 * @param resultR what the trade made after costs, in multiples of the risk
 */
public record PastSignal(AdoptedStrategy strategy, Direction direction, double resultR) {}
