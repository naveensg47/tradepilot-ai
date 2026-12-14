package ai.tradepilot.notification;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/** Test double for {@link AlertPreferenceRepository}. */
public class InMemoryAlertPreferences implements AlertPreferenceRepository {

  private final Map<AlertType, Boolean> values = new EnumMap<>(AlertType.class);

  /** {@inheritDoc} */
  @Override
  public Map<AlertType, Boolean> stored() {
    return new EnumMap<>(values);
  }

  /** {@inheritDoc} */
  @Override
  public void save(AlertType type, boolean enabled, Instant at) {
    values.put(type, enabled);
  }
}
