package ai.tradepilot.signal.review;

import java.util.List;

/**
 * Patterns over the last weeks of calls that the nightly review should weigh, such as "conviction
 * 4-5 calls averaged +0.4 R against -0.2 R" (ADR-0058). Implemented by the "what if" report.
 */
@FunctionalInterface
public interface ReviewPatterns {

  /**
   * Returns the patterns, strongest first.
   *
   * @return plain-language findings; empty when there is too little data
   */
  List<String> findingsForReview();
}
