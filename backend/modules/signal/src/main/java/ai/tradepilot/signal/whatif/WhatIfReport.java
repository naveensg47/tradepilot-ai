package ai.tradepilot.signal.whatif;

import java.time.Instant;
import java.util.List;

/**
 * The "what if" report over a period.
 *
 * @param since start of the period
 * @param days length of the period in days
 * @param finishedCalls calls that ended (won, lost or flat); only these are replayed
 * @param openCalls calls still waiting or live
 * @param missedCalls calls whose entry never came
 * @param minCalls fewest finished calls a group needs before a finding is drawn from it
 * @param scenarios every rule replayed, "every call" first
 * @param findings plain-language proposals, strongest first; empty when there is too little data
 */
public record WhatIfReport(
    Instant since,
    int days,
    int finishedCalls,
    int openCalls,
    int missedCalls,
    int minCalls,
    List<Scenario> scenarios,
    List<String> findings) {

  /** Copies the lists. */
  public WhatIfReport {
    scenarios = List.copyOf(scenarios);
    findings = List.copyOf(findings);
  }
}
