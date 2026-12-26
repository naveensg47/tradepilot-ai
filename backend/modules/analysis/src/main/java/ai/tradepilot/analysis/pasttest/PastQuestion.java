package ai.tradepilot.analysis.pasttest;

import ai.tradepilot.analysis.judge.SetupRequest;
import java.util.Objects;

/**
 * One question about a past moment (ADR-0137).
 *
 * @param key the caller's id, given back with the answer; letters, digits, dash and underscore
 * @param request what was known at that moment, built like a live read
 */
public record PastQuestion(String key, SetupRequest request) {

  /** Rejects a question without a key or facts. */
  public PastQuestion {
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(request, "request");
  }
}
