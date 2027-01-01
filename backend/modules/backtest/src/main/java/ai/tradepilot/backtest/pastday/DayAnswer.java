package ai.tradepilot.backtest.pastday;

import ai.tradepilot.analysis.judge.SetupJudgement;
import java.time.Instant;

/**
 * The AI's answer at one moment of a past day (ADR-0200).
 *
 * @param at the moment it was asked about
 * @param judgement its read, or {@code null} without a usable answer
 * @param problem why there is no usable answer, or {@code null}
 */
public record DayAnswer(Instant at, SetupJudgement judgement, String problem) {}
