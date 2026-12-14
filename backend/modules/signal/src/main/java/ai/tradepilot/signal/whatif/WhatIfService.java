package ai.tradepilot.signal.whatif;

import ai.tradepilot.signal.review.ReviewPatterns;
import ai.tradepilot.signal.scorecard.Prediction;
import ai.tradepilot.signal.scorecard.Scorecard;
import ai.tradepilot.signal.scorecard.ScorecardService;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Builds the "what if" report from the prediction scorecard and the trades actually placed
 * (ADR-0058). Reads only; no AI call, so it costs nothing to run as often as wanted.
 */
@Service
public class WhatIfService implements ReviewPatterns {

  private static final Logger log = LoggerFactory.getLogger(WhatIfService.class);

  private final ScorecardService scorecard;
  private final TakenCalls taken;
  private final WhatIfSettings settings;

  /**
   * @param scorecard every call with its result
   * @param taken which calls were traded
   * @param settings minimum calls per finding
   */
  public WhatIfService(ScorecardService scorecard, TakenCalls taken, WhatIfSettings settings) {
    this.scorecard = scorecard;
    this.taken = taken;
    this.settings = settings;
  }

  /**
   * The report over the last days.
   *
   * @param days 1 to 90
   * @return the report
   * @throws IllegalArgumentException for days outside 1 to 90
   */
  public WhatIfReport lastDays(int days) {
    Scorecard card = scorecard.lastDays(days);
    List<Prediction> calls = card.predictions();
    Set<Long> traded = taken.decisionIdsSince(card.since());
    WhatIfReport report =
        WhatIfCalculator.compute(calls, traded, settings.minCalls(), card.since(), days);
    log.info(
        "What-if report {}d: {} finished call(s), {} traded decision(s), {} finding(s)",
        days,
        report.finishedCalls(),
        traded.size(),
        report.findings().size());
    return report;
  }

  /** {@inheritDoc} Over {@code tradepilot.what-if.review-days}. */
  @Override
  public List<String> findingsForReview() {
    WhatIfReport report = lastDays(settings.reviewDays());
    return report.finishedCalls() < report.minCalls() ? List.of() : report.findings();
  }
}
