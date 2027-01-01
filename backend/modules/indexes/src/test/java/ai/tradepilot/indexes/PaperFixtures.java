package ai.tradepilot.indexes;

import java.time.DayOfWeek;
import java.util.List;

/** The shipped option settings. */
final class PaperFixtures {

  private PaperFixtures() {}

  /** Nifty options that expire on Tuesday and Sensex options that expire on Thursday. */
  static IndexOptionSettings options() {
    return new IndexOptionSettings(
        true,
        "https://feed.test/{symbol}?interval={interval}&range={range}",
        "^INDIAVIX",
        0.85,
        List.of(
            new IndexOptionSettings.Contract("NIFTY50", DayOfWeek.TUESDAY, 50),
            new IndexOptionSettings.Contract("SENSEX", DayOfWeek.THURSDAY, 100)));
  }
}
