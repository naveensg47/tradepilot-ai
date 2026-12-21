package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.anthropic.errors.AnthropicServiceException;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RequestGuardTest {
  private final Instant now = Instant.EPOCH;
  private final RequestGuard guard = new RequestGuard("configured-id", "MEDIUM", 100);

  private AnthropicServiceException failure(String message) {
    var error = mock(AnthropicServiceException.class);
    when(error.apiMessage()).thenReturn(Optional.of(message));
    return error;
  }

  @Test
  void validatesConfigurationWithoutInventingModelAllowlist() {
    assertThat(guard.blocked(now)).isNull();
    assertThat(new RequestGuard("two words", "low", 10).blocked(now)).contains("model");
    assertThat(new RequestGuard("id", "invalid", 10).blocked(now)).contains("effort");
    assertThat(new RequestGuard("id", "low", 0).blocked(now)).contains("token");
  }

  @Test
  void expiryResetAndUnrelatedPrompts() {
    var billing = failure("insufficient credits");
    var length = failure("prompt is too long");
    guard.rejected(length, now);
    guard.rejected(length, now);
    assertThat(guard.blocked(now)).isNull();
    guard.rejected(billing, now);
    guard.rejected(billing, now.plusSeconds(610));
    assertThat(guard.blocked(now.plusSeconds(611))).isNull();
    guard.rejected(billing, now.plusSeconds(620));
    assertThat(guard.blocked(now.plusSeconds(919))).contains("billing");
    assertThat(guard.blocked(now.plusSeconds(920))).isNull();
    guard.reset();
    guard.rejected(billing, now.plusSeconds(921));
    assertThat(guard.blocked(now.plusSeconds(922))).isNull();
  }
}
