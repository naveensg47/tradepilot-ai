package ai.tradepilot.analysis.judge;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Outcome of asking the setup judge: a validated verdict, or the reason there is none. A sealed
 * interface, so the caller's {@code switch} must handle both cases.
 */
public sealed interface JudgeResult {
  /** Internal attachment for storage alongside the facts, never a response field. */
  @JsonIgnore
  SetupReplay replay();

  /** The same answer with the sent request attached, so it can be stored with the decision. */
  default JudgeResult withReplay(SetupReplay snapshot) {
    return switch (this) {
      case Judged j -> new Judged(j.judgement(), j.call(), snapshot);
      case Unavailable u -> new Unavailable(u.code(), u.detail(), u.call(), snapshot);
    };
  }

  /**
   * The AI answered with a valid verdict.
   *
   * @param judgement the verdict
   * @param call audit facts about the call
   * @param replay the request as sent, or {@code null} when it was not captured
   */
  record Judged(SetupJudgement judgement, AiCallInfo call, @JsonIgnore SetupReplay replay)
      implements JudgeResult {
    /** An answer without a captured request. */
    public Judged(SetupJudgement judgement, AiCallInfo call) {
      this(judgement, call, null);
    }
  }

  /**
   * No usable verdict. The decision is skipped with this reason; with no verdict, nothing trades.
   *
   * @param code short machine-readable reason, for example {@code AI_DISABLED}
   * @param detail human-readable explanation
   * @param call audit facts when a call was made, otherwise {@code null}
   * @param replay the request as sent, or {@code null} when nothing was sent or captured
   */
  record Unavailable(String code, String detail, AiCallInfo call, @JsonIgnore SetupReplay replay)
      implements JudgeResult {
    /** A missing answer without a captured request. */
    public Unavailable(String code, String detail, AiCallInfo call) {
      this(code, detail, call, null);
    }
  }
}
