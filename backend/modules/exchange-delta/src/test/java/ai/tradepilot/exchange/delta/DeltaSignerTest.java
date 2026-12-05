package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Verifies the signature format against an independently computed HMAC (Python hmac module). */
class DeltaSignerTest {

  private static final Clock FIXED =
      Clock.fixed(Instant.ofEpochSecond(1542110948L), ZoneOffset.UTC);

  @Test
  void signsMethodTimestampPathQueryAndBody() {
    var signer = new DeltaSigner(new DeltaCredentials("key-1234", "test-secret"), FIXED);

    DeltaSigner.SignedHeaders headers =
        signer.sign("GET", "/v2/orders", "?product_id=1&state=open", "");

    assertThat(headers.apiKey()).isEqualTo("key-1234");
    assertThat(headers.timestamp()).isEqualTo("1542110948");
    assertThat(headers.signature())
        .isEqualTo("0d782b80c7da29f8316fb50c2bf9caf1fdf95a7036e3d2e9b6c2f232d87f9cd5");
  }

  @Test
  void refusesToSignWithoutCredentials() {
    var signer = new DeltaSigner(new DeltaCredentials("", null), FIXED);
    assertThat(signer.canSign()).isFalse();
    assertThatThrownBy(() -> signer.sign("GET", "/v2/orders", "", ""))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void toStringNeverLeaksSecrets() {
    var credentials = new DeltaCredentials("abcdefgh1234", "super-secret");
    assertThat(credentials.toString()).doesNotContain("super-secret").contains("****1234");
    var signer = new DeltaSigner(credentials, FIXED);
    assertThat(signer.sign("GET", "/v2/x", "", "").toString()).doesNotContain("signature=");
  }
}
