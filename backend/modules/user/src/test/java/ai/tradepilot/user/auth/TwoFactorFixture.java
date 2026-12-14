package ai.tradepilot.user.auth;

import java.time.Duration;
import java.util.Base64;

/** Shared two-step sign-in settings for tests: a fixed all-zero test key, never used for real. */
final class TwoFactorFixture {

  static final TwoFactorProperties SETTINGS =
      new TwoFactorProperties(
          Base64.getEncoder().encodeToString(new byte[32]),
          "TradePilot",
          Duration.ofMinutes(5),
          3,
          4);

  private TwoFactorFixture() {}
}
