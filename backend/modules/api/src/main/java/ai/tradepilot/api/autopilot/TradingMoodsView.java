package ai.tradepilot.api.autopilot;

import ai.tradepilot.risk.discipline.DisciplineSetting;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.SettingsChangeResult;
import ai.tradepilot.risk.discipline.TradingMood;
import ai.tradepilot.risk.quality.SetupQualitySettings;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * The trading moods for Settings and Home (ADR-0132).
 *
 * @param current the mood the trader's limits add up to, counting looser values still waiting;
 *     {@code null} when they are the trader's own mix
 * @param waiting {@code true} when part of the current mood only starts at the next reset
 * @param risk what a trade really risks with the limits in force
 * @param moods every mood with what it would change
 * @param nextReset when looser values start
 */
public record TradingMoodsView(
    String current, boolean waiting, RiskView risk, List<MoodView> moods, Instant nextReset) {

  /**
   * Builds the view.
   *
   * @param r limits in force and waiting changes
   * @param requested risk every signal asks for, percent of the balance
   * @param quality how weaker setups are sized
   * @param nextReset next daily reset
   * @return the view
   */
  static TradingMoodsView from(
      SettingsChangeResult r,
      BigDecimal requested,
      SetupQualitySettings quality,
      Instant nextReset) {
    DisciplineSettings inForce = r.settings();
    TradingMood current =
        TradingMood.of(TradingMood.withPending(inForce, r.pending())).orElse(null);
    return new TradingMoodsView(
        current == null ? null : current.name(),
        current != null && !current.matches(inForce),
        RiskView.of(inForce.riskPct(), requested, quality),
        Arrays.stream(TradingMood.values())
            .map(m -> MoodView.of(m, r, requested, quality))
            .toList(),
        nextReset);
  }

  /**
   * What a trade really risks (ADR-0127): never more than its signal asks for, however high the
   * limit is, and a share of that for a weaker setup (ADR-0064). Percent of the balance.
   *
   * @param limit the trader's risk per trade limit
   * @param bestSetup most an A+ setup risks
   * @param otherSetups most any other setup risks
   */
  public record RiskView(String limit, String bestSetup, String otherSetups) {

    /** Works out the real risk behind a limit. */
    static RiskView of(BigDecimal limit, BigDecimal requested, SetupQualitySettings quality) {
      BigDecimal most = limit.min(requested);
      BigDecimal share = quality.enabled() ? quality.weakerShare() : BigDecimal.ONE;
      return new RiskView(text(limit), text(most), text(most.multiply(share)));
    }
  }

  /**
   * One mood.
   *
   * @param key CALM, BALANCED or BOLD
   * @param title name shown to the trader
   * @param line one plain sentence on what it means
   * @param risk what a trade really risks in this mood
   * @param changes what picking it would change now; empty when it is already picked
   */
  public record MoodView(
      String key, String title, String line, RiskView risk, List<ChangeView> changes) {

    /** Builds one mood with its preview. */
    static MoodView of(
        TradingMood mood,
        SettingsChangeResult r,
        BigDecimal requested,
        SetupQualitySettings quality) {
      return new MoodView(
          mood.name(),
          mood.title(),
          mood.line(),
          RiskView.of(mood.limits().get(DisciplineSetting.RISK_PCT), requested, quality),
          mood.preview(r.settings(), r.pending()).stream()
              .map(c ->
                  new ChangeView(
                      c.setting().key(), text(c.from()), text(c.to()), c.effect().name()))
              .toList());
    }
  }

  /**
   * One limit a mood would change.
   *
   * @param key the limit's JSON key, as in GET /api/v1/discipline
   * @param from value in force
   * @param to the mood's value
   * @param effect NOW, AT_RESET or WITHDRAWS_WAITING
   */
  public record ChangeView(String key, String from, String to, String effect) {}

  /** A number without trailing zeros, for example {@code 1.5}. */
  private static String text(BigDecimal value) {
    return value.stripTrailingZeros().toPlainString();
  }
}
