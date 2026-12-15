package ai.tradepilot.risk.quality;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Grades a setup for sizing (ADR-0064): an A+ setup risks the full per-trade risk, any other one a
 * share of it (half by default). A+ needs all three:
 *
 * <ul>
 *   <li>the AI's conviction at least {@code minConviction} (4 of 5);
 *   <li>the checklist score at least {@code minScore} (75);
 *   <li>the 1h and 4h trends pointing the trade's way (when {@code needBigPicture}).
 * </ul>
 *
 * <p>The grade only ever lowers risk: the share is at most 1 and is applied to the risk the
 * discipline layer allows, so the user's cap and the shared BTC/gold cap still hold. Unknown inputs
 * (no score, no trend read) count as not met, so a trade with missing facts is never sized up.
 */
@Component
public class SetupQualityRule {

  private static final Logger log = LoggerFactory.getLogger(SetupQualityRule.class);

  private final SetupQualitySettings settings;

  /**
   * @param settings thresholds and the weaker setups' share
   */
  public SetupQualityRule(SetupQualitySettings settings) {
    this.settings = settings;
  }

  /**
   * Grades one setup.
   *
   * @param conviction the AI's conviction, 1 to 5
   * @param checklistScore the checklist score, or {@code null} when the signal has none
   * @param bigPictureAgrees {@code true} when the bigger trend points the trade's way, {@code
   *     false} when it does not, {@code null} when it was not read
   * @return the grade and the share of the per-trade risk
   */
  public SetupQuality grade(int conviction, Integer checklistScore, Boolean bigPictureAgrees) {
    SetupQuality q = grade(conviction, checklistScore, bigPictureAgrees, settings);
    log.debug(
        "Setup quality {} (conviction {}, score {}, big picture agrees {}): {}",
        q.grade(),
        conviction,
        checklistScore,
        bigPictureAgrees,
        q.why());
    return q;
  }

  /**
   * The rule itself. Pure, so it is tested without Spring.
   *
   * @param conviction the AI's conviction, 1 to 5
   * @param checklistScore the checklist score, or {@code null}
   * @param bigPictureAgrees whether the bigger trend agrees, or {@code null} when unknown
   * @param s the thresholds
   * @return the grade and the share
   */
  static SetupQuality grade(
      int conviction, Integer checklistScore, Boolean bigPictureAgrees, SetupQualitySettings s) {
    if (!s.enabled()) {
      return SetupQuality.UNGRADED;
    }
    List<String> missing = new ArrayList<>();
    if (conviction < s.minConviction()) {
      missing.add("AI conviction %d/5 (A+ needs %d)".formatted(conviction, s.minConviction()));
    }
    if (checklistScore == null) {
      missing.add("no checklist score");
    } else if (checklistScore < s.minScore()) {
      missing.add("score %d (A+ needs %d)".formatted(checklistScore, s.minScore()));
    }
    if (s.needBigPicture() && !Boolean.TRUE.equals(bigPictureAgrees)) {
      missing.add(
          bigPictureAgrees == null ? "bigger trend not read" : "1h/4h trend not with the trade");
    }
    if (missing.isEmpty()) {
      return new SetupQuality(
          SetupGrade.A_PLUS,
          BigDecimal.ONE,
          "A+ setup: AI conviction %d/5, score %s, bigger trend agrees; full size."
              .formatted(conviction, checklistScore));
    }
    return new SetupQuality(
        SetupGrade.STANDARD,
        s.weakerShare(),
        "Weaker setup (%s); %s%% of the usual size."
            .formatted(
                String.join(", ", missing),
                s.weakerShare().movePointRight(2).stripTrailingZeros().toPlainString()));
  }
}
