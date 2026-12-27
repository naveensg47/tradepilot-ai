package ai.tradepilot.api.autopilot;

import ai.tradepilot.risk.discipline.DisciplineSetting;
import ai.tradepilot.risk.discipline.PendingSettingChange;
import ai.tradepilot.risk.discipline.SettingsChangeResult;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Settings › Discipline: every limit with its value, range, which way is stricter, and any looser
 * value waiting for the reset.
 *
 * @param settings one row per limit
 * @param tightened keys applied at once by this request (empty for a read)
 * @param nextReset when waiting changes apply
 */
public record DisciplineSettingsView(
    List<SettingView> settings, List<String> tightened, Instant nextReset) {

  /** Converts a settings result. */
  static DisciplineSettingsView from(SettingsChangeResult r, Instant nextReset) {
    List<SettingView> rows =
        Arrays.stream(DisciplineSetting.values())
            .map(s ->
                SettingView.of(
                    s,
                    r.settings().get(s).stripTrailingZeros().toPlainString(),
                    r.pending().stream().filter(p -> p.setting() == s).findFirst().orElse(null)))
            .toList();
    return new DisciplineSettingsView(
        rows, r.tightened().stream().map(DisciplineSetting::key).toList(), nextReset);
  }

  /**
   * One limit.
   *
   * @param key JSON key, for example {@code dailyLossPct}
   * @param label plain-language name
   * @param value value in force
   * @param min smallest allowed value
   * @param max largest allowed value (hard cap)
   * @param stricter {@code HIGHER} or {@code LOWER}: which direction tightens and applies at once
   * @param pendingValue looser value waiting for the reset, null when none
   * @param pendingAppliesAt when the waiting value applies, null when none
   * @param offAtZero whether 0 turns the limit off, so 0 is its loosest value (ADR-0072)
   * @param whole whether only whole numbers are allowed, so the form can refuse 2.5 trades before
   *     saving (R04)
   * @param standard the app's own value for this limit, so the screens can show how far the
   *     trader's choice is from it (ADR-0163); it never limits the choice
   */
  public record SettingView(
      String key,
      String label,
      String value,
      String min,
      String max,
      String stricter,
      String pendingValue,
      Instant pendingAppliesAt,
      boolean offAtZero,
      boolean whole,
      String standard) {

    /** Builds one row. */
    static SettingView of(DisciplineSetting s, String value, PendingSettingChange pending) {
      return new SettingView(
          s.key(),
          s.label(),
          value,
          s.min().toPlainString(),
          s.max().toPlainString(),
          s.higherIsStricter() ? "HIGHER" : "LOWER",
          pending == null ? null : pending.newValue().stripTrailingZeros().toPlainString(),
          pending == null ? null : pending.appliesAt(),
          s.offAtZero(),
          s.whole(),
          s.defaultValue().toPlainString());
    }
  }
}
