package ai.tradepilot.analysis.judge;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * A setup that code rules found before the AI is asked (ADR-0029). The AI is only called when code
 * sees a candidate whose stop, targets and reward-to-risk already pass the trader's style, so the
 * daily AI budget is spent on real chances and the AI's job is to confirm or reject one concrete
 * plan rather than search every candle.
 *
 * @param style the trader's style name, for example {@code SCALP}
 * @param direction the direction code proposes
 * @param setupType the pattern code recognised
 * @param reason one line on why code sees a setup
 * @param entry planned entry (the close)
 * @param stop planned stop
 * @param target1 first target
 * @param rewardToRisk reward-to-risk code measured
 */
public record CodeCandidate(
    String style,
    Direction direction,
    SetupType setupType,
    String reason,
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target1,
    BigDecimal rewardToRisk) {

  /** Validates mandatory fields. */
  public CodeCandidate {
    Objects.requireNonNull(style, "style");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(setupType, "setupType");
    Objects.requireNonNull(reason, "reason");
  }
}
