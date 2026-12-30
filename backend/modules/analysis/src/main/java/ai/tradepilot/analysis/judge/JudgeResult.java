package ai.tradepilot.analysis.judge;

/**
 * Outcome of asking the setup judge: a validated verdict, or the reason there is none. A sealed
 * interface, so the caller's {@code switch} must handle both cases.
 */
public sealed interface JudgeResult {
  /** Internal attachment for storage alongside the facts, never a response field. */
  @com.fasterxml.jackson.annotation.JsonIgnore
  SetupReplay replay();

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
   */
  record Judged(
      SetupJudgement judgement,
      AiCallInfo call,
      @com.fasterxml.jackson.annotation.JsonIgnore SetupReplay replay)
      implements JudgeResult {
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
   */
  record Unavailable(
      String code,
      String detail,
      AiCallInfo call,
      @com.fasterxml.jackson.annotation.JsonIgnore SetupReplay replay)
      implements JudgeResult {
    public Unavailable(String code, String detail, AiCallInfo call) {
      this(code, detail, call, null);
    }
  }
}
