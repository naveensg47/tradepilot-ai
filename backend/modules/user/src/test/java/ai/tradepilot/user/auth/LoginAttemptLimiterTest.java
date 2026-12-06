package ai.tradepilot.user.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Brute-force protection: lock after N failures, unlock after the lockout. */
class LoginAttemptLimiterTest {

  private final MutableClock clock = new MutableClock(Instant.parse("2026-12-05T10:00:00Z"));
  private final LoginAttemptLimiter limiter =
      new LoginAttemptLimiter(
          new SecurityProperties(
              new SecurityProperties.Jwt("", "tradepilot", Duration.ofMinutes(15), true),
              Duration.ofDays(14),
              false,
              new SecurityProperties.Login(3, Duration.ofMinutes(15))),
          clock);

  @Test
  void locksAfterMaxFailuresAndUnlocksAfterLockout() {
    for (int i = 0; i < 3; i++) {
      limiter.checkAllowed("a@x.io");
      limiter.recordFailure("a@x.io");
    }

    assertThatThrownBy(() -> limiter.checkAllowed("a@x.io"))
        .isInstanceOfSatisfying(
            AuthException.class,
            e -> {
              org.assertj.core.api.Assertions.assertThat(e.reason())
                  .isEqualTo(AuthException.Reason.LOGIN_LOCKED);
              org.assertj.core.api.Assertions.assertThat(e.retryAfter())
                  .isEqualTo(Duration.ofMinutes(15));
            });
    assertThatCode(() -> limiter.checkAllowed("other@x.io")).doesNotThrowAnyException();

    clock.advance(Duration.ofMinutes(15));
    assertThatCode(() -> limiter.checkAllowed("a@x.io")).doesNotThrowAnyException();
  }

  @Test
  void successResetsTheCounter() {
    limiter.recordFailure("a@x.io");
    limiter.recordFailure("a@x.io");
    limiter.recordSuccess("a@x.io");
    limiter.recordFailure("a@x.io");

    assertThatCode(() -> limiter.checkAllowed("a@x.io")).doesNotThrowAnyException();
  }

  @Test
  void failuresOutsideTheWindowDoNotAddUp() {
    limiter.recordFailure("a@x.io");
    limiter.recordFailure("a@x.io");
    clock.advance(Duration.ofMinutes(16));
    limiter.recordFailure("a@x.io");

    assertThatCode(() -> limiter.checkAllowed("a@x.io")).doesNotThrowAnyException();
  }
}
