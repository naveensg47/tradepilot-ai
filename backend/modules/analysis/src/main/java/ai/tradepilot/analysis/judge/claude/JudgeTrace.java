package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupRequest;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Per-invocation metadata. Never retains a prompt, response, exception or user identifier. */
final class JudgeTrace {
  private static final Pattern SYMBOL = Pattern.compile("[A-Z0-9_-]{1,32}");
  private static final Set<String> CODES =
      Set.of(
          "AI_DISABLED",
          "AI_BUDGET_EXHAUSTED",
          "AI_RATE_LIMITED",
          "AI_AUTH_FAILED",
          "AI_ERROR",
          "AI_UNREACHABLE",
          "AI_INVALID_OUTPUT",
          "AI_REFUSED",
          "AI_TRUNCATED");
  private final long started = System.nanoTime();
  private String strong = "NONE";
  private String standard = "NONE";
  private long strongMs;
  private long standardMs;

  JudgeResult attempt(boolean useStrong, Supplier<JudgeResult> send) {
    long before = System.nanoTime();
    JudgeResult result = send.get();
    long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - before);
    if (useStrong) {
      strong = code(result);
      strongMs = duration;
    } else {
      standard = code(result);
      standardMs = duration;
    }
    return result;
  }

  private static String code(JudgeResult result) {
    if (result instanceof JudgeResult.Judged) return "JUDGED";
    if (result instanceof JudgeResult.Unavailable u && u.code() != null && CODES.contains(u.code()))
      return u.code();
    return "OTHER";
  }

  String summary(SetupRequest request, JudgeResult result) {
    String symbol = SYMBOL.matcher(request.symbol()).matches() ? request.symbol() : "UNKNOWN";
    return "AI_READ_V1 id="
        + UUID.randomUUID()
        + " symbol="
        + symbol
        + " frame="
        + request.timeframe().code()
        + " candle="
        + request.candleOpenTime().getEpochSecond()
        + " route="
        + (request.aiLed() ? "OWN" : "SETUP")
        + " strong="
        + strong
        + " strong_ms="
        + strongMs
        + " standard="
        + standard
        + " standard_ms="
        + standardMs
        + " outcome="
        + code(result)
        + " elapsed_ms="
        + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
  }
}
