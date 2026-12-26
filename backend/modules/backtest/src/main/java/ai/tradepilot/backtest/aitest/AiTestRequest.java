package ai.tradepilot.backtest.aitest;

import java.util.List;

/**
 * What to test (ADR-0137).
 *
 * @param symbols markets; {@code null} or empty means all
 * @param moments how many past moments, shared between the markets; {@code null} means the smallest
 *     size
 * @param versions tags of the instructions to compare; {@code null} or empty means all
 */
public record AiTestRequest(List<String> symbols, Integer moments, List<String> versions) {}
