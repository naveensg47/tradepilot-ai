package ai.tradepilot.risk.discipline;

import java.util.List;

/**
 * What happened to a settings update.
 *
 * @param settings limits in force after the update (tightenings included)
 * @param tightened settings made stricter, applied now
 * @param pending looser settings now waiting for the next reset (all waiting changes, old ones
 *     included)
 */
public record SettingsChangeResult(
    DisciplineSettings settings,
    List<DisciplineSetting> tightened,
    List<PendingSettingChange> pending) {

  /** Copies the lists. */
  public SettingsChangeResult {
    tightened = List.copyOf(tightened);
    pending = List.copyOf(pending);
  }
}
