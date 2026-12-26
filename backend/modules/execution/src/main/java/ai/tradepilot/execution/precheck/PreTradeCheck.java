package ai.tradepilot.execution.precheck;

import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.Veto;
import ai.tradepilot.risk.quality.SetupGrade;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The discipline layer's verdict on one signal for one account.
 *
 * <p><b>Table {@code pre_trade_check}</b> (Flyway V10). Why it exists: discipline has the final
 * say, so every signal is checked against each account's limits before any order, and the verdict
 * is kept with every reason. The Autopilot page shows these as "taken" or "blocked, because...",
 * the discipline counters count allowed checks as trades, and the go-live gate proves no trade ever
 * bypassed a rule.
 *
 * @param id database id, {@code null} before it is saved
 * @param decisionId the decision ({@code analysis_run}) whose signal was checked
 * @param userId account
 * @param symbol instrument (from the signal, not stored twice)
 * @param direction long or short (from the signal)
 * @param checklistScore the signal's score (from the signal), may be {@code null}
 * @param allowed {@code true} when there was no veto
 * @param state account state at check time
 * @param vetoes every reason the trade was refused
 * @param allowedRiskPct most risk the trade may take
 * @param checkedAt when the check ran
 * @param tradingMode the account's mode at check time: an allowed check in paper mode is a paper
 *     trade, in exchange mode it leads to a real trade (Phase 2c)
 * @param setupGrade the setup's grade for sizing (ADR-0064, V35); {@code null} for checks made
 *     before it existed
 * @param resultsShare share of the usual size the market's recent results left (ADR-0138, V75): 1
 *     when nothing was cut, {@code null} for checks made before it existed
 */
public record PreTradeCheck(
    Long id,
    long decisionId,
    UUID userId,
    String symbol,
    String direction,
    Integer checklistScore,
    boolean allowed,
    DisciplineState state,
    List<Veto> vetoes,
    BigDecimal allowedRiskPct,
    Instant checkedAt,
    TradingMode tradingMode,
    SetupGrade setupGrade,
    BigDecimal resultsShare) {

  /** Copies the vetoes. */
  public PreTradeCheck {
    vetoes = List.copyOf(vetoes);
    tradingMode = tradingMode == null ? TradingMode.PAPER : tradingMode;
  }

  /**
   * A check without a setup grade, as before ADR-0064.
   *
   * @param id database id, {@code null} before it is saved
   * @param decisionId the decision whose signal was checked
   * @param userId account
   * @param symbol instrument
   * @param direction long or short
   * @param checklistScore the signal's score, may be {@code null}
   * @param allowed {@code true} when there was no veto
   * @param state account state at check time
   * @param vetoes every reason the trade was refused
   * @param allowedRiskPct most risk the trade may take
   * @param checkedAt when the check ran
   * @param tradingMode the account's mode at check time
   */
  public PreTradeCheck(
      Long id,
      long decisionId,
      UUID userId,
      String symbol,
      String direction,
      Integer checklistScore,
      boolean allowed,
      DisciplineState state,
      List<Veto> vetoes,
      BigDecimal allowedRiskPct,
      Instant checkedAt,
      TradingMode tradingMode) {
    this(
        id,
        decisionId,
        userId,
        symbol,
        direction,
        checklistScore,
        allowed,
        state,
        vetoes,
        allowedRiskPct,
        checkedAt,
        tradingMode,
        null,
        null);
  }
}
