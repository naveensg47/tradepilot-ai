package ai.tradepilot.analysis.pasttest;

import ai.tradepilot.analysis.judge.SetupRequest;
import java.util.Objects;

/**
 * One question about a past moment (ADR-0137).
 *
 * @param key the caller's id, given back with the answer; letters, digits, dash and underscore
 * @param request what was known at that moment, built like a live read, or {@code null}
 * @param text the same as plain text, for a market without live reads (ADR-0200), or {@code null}
 */
public record PastQuestion(String key, SetupRequest request, String text) {

  /** Rejects a question without a key or facts. */
  public PastQuestion {
    Objects.requireNonNull(key, "key");
    if ((request == null) == (text == null)) {
      throw new IllegalArgumentException("A question needs either a request or a text");
    }
  }

  /**
   * A question built like a live read.
   *
   * @param key the caller's id
   * @param request what was known at that moment
   */
  public PastQuestion(String key, SetupRequest request) {
    this(key, request, null);
  }

  /**
   * A question in plain text.
   *
   * @param key the caller's id
   * @param text what was known at that moment
   * @return the question
   */
  public static PastQuestion ofText(String key, String text) {
    return new PastQuestion(key, null, text);
  }
}
