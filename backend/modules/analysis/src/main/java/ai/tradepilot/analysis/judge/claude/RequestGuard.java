package ai.tradepilot.analysis.judge.claude;

import com.anthropic.errors.AnthropicServiceException;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;

/** One instance per request type and model lane. Stores no payloads or provider messages. */
final class RequestGuard {
  private static final Set<String> EFFORTS = Set.of("low", "medium", "high", "xhigh", "max");
  private final String invalid;
  private String previous;
  private Instant last;
  private Instant until;

  RequestGuard(String model, String effort, long tokens) {
    invalid =
        model == null
                || model.isBlank()
                || model
                    .chars()
                    .anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c))
            ? "Invalid AI model setting"
            : effort == null || !EFFORTS.contains(effort.toLowerCase(Locale.ROOT))
                ? "Invalid AI effort setting"
                : tokens < 1 ? "Invalid AI output token limit" : null;
  }

  synchronized String blocked(Instant now) {
    if (invalid != null) return invalid;
    if (until != null && now.isBefore(until))
      return "Repeated request rejection (" + previous + "). Next attempt allowed at " + until;
    return null;
  }

  synchronized void reset() {
    previous = null;
    last = null;
    until = null;
  }

  synchronized String rejected(AnthropicServiceException failure, Instant now) {
    String detail =
        ClaudeSetupJudge.rejectDetail(failure.apiMessage().orElseGet(failure::getMessage));
    // Input length and unknown 400s can be specific to one market or prompt.
    if (!Set.of(
            "Claude API error 400 (billing)",
            "Claude API error 400 (model)",
            "Claude API error 400 (output schema)")
        .contains(detail)) {
      reset();
      return detail;
    }
    if (detail.equals(previous)
        && !now.isBefore(last)
        && now.isBefore(last.plus(Duration.ofMinutes(10)))) {
      until = now.plus(Duration.ofMinutes(5));
    }
    previous = detail;
    last = now;
    return detail;
  }
}
