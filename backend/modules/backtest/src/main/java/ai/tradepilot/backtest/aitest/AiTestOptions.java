package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.pasttest.InstructionVersion;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * What the user can choose and what it would cost, before starting a test (ADR-0137).
 *
 * @param unavailable why no test can be started, in plain words, or {@code null}
 * @param model the model that answers
 * @param cleanFrom first day tested; earlier days were part of the model's training
 * @param symbols markets
 * @param versions versions of the instructions, the live one first
 * @param sizes how many past moments can be asked about
 * @param dollarsPerRead expected cost of one answer, measured once enough are in
 * @param maxCostFactor a test ends rather than cost more than its estimate times this
 * @param freeTodayUsd what a test could use today without touching live trading
 */
public record AiTestOptions(
    String unavailable,
    String model,
    LocalDate cleanFrom,
    List<String> symbols,
    List<InstructionVersion> versions,
    List<Size> sizes,
    BigDecimal dollarsPerRead,
    BigDecimal maxCostFactor,
    BigDecimal freeTodayUsd) {

  /**
   * One choice of size.
   *
   * @param moments past moments
   * @param provablePct smallest lead over chance, in points, this many forecasts would show
   */
  public record Size(int moments, double provablePct) {}
}
