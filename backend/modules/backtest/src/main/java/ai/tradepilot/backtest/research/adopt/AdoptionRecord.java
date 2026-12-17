package ai.tradepilot.backtest.research.adopt;

import java.time.Instant;

/**
 * One permanent line of the strategy adoption record (R14, table {@code strategy_adoption_record}):
 * an adoption or retirement, who made it, from which search and research rules, and why. Written
 * once, never changed.
 *
 * @param id record id ({@code null} before it is stored)
 * @param action {@code ADOPTED} or {@code RETIRED}
 * @param actor who made the change
 * @param adoptedStrategyId the adoption it is about
 * @param symbol instrument
 * @param style trading style
 * @param searchId the search behind it, or {@code null}
 * @param candidateId the strategy's id in that search, or {@code null}
 * @param playbookId the playbook, or {@code null}
 * @param rulesVersion research rules the search ran under, or {@code null}
 * @param reason why, in plain words
 * @param recordedAt when
 */
public record AdoptionRecord(
    Long id,
    String action,
    AdoptionActor actor,
    long adoptedStrategyId,
    String symbol,
    String style,
    Long searchId,
    String candidateId,
    String playbookId,
    String rulesVersion,
    String reason,
    Instant recordedAt) {

  /** An adoption. */
  public static final String ADOPTED = "ADOPTED";

  /** A retirement. */
  public static final String RETIRED = "RETIRED";
}
