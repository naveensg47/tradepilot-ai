package ai.tradepilot.user.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** RFC 6238 and RFC 4648 test vectors, so codes match what every authenticator app shows. */
class TotpCodesTest {

  /** The SHA-1 secret from RFC 6238 appendix B. */
  private static final byte[] RFC_SECRET =
      "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

  @Test
  void matchesRfc6238Vectors() {
    // Appendix B lists 8-digit codes; a 6-digit code is the last six digits.
    assertThat(TotpCodes.codeAt(RFC_SECRET, TotpCodes.step(Instant.ofEpochSecond(59))))
        .isEqualTo("287082");
    assertThat(TotpCodes.codeAt(RFC_SECRET, TotpCodes.step(Instant.ofEpochSecond(1111111109))))
        .isEqualTo("081804");
    assertThat(TotpCodes.codeAt(RFC_SECRET, TotpCodes.step(Instant.ofEpochSecond(1234567890))))
        .isEqualTo("005924");
    assertThat(TotpCodes.codeAt(RFC_SECRET, TotpCodes.step(Instant.ofEpochSecond(2000000000))))
        .isEqualTo("279037");
  }

  @Test
  void acceptsOneStepOfDriftButNotTwo() {
    Instant now = Instant.ofEpochSecond(1111111109);
    long step = TotpCodes.step(now);
    String previous = TotpCodes.codeAt(RFC_SECRET, step - 1);
    String twoAgo = TotpCodes.codeAt(RFC_SECRET, step - 2);

    assertThat(TotpCodes.match(RFC_SECRET, previous, now)).hasValue(step - 1);
    assertThat(TotpCodes.match(RFC_SECRET, "081 804", now)).hasValue(step);
    assertThat(TotpCodes.match(RFC_SECRET, twoAgo, now)).isEmpty();
    assertThat(TotpCodes.match(RFC_SECRET, "12345", now)).isEmpty();
    assertThat(TotpCodes.match(RFC_SECRET, "abcdef", now)).isEmpty();
    assertThat(TotpCodes.match(RFC_SECRET, null, now)).isEmpty();
  }

  @Test
  void base32RoundTripsAndMatchesRfc4648() {
    assertThat(TotpCodes.base32("foobar".getBytes(StandardCharsets.US_ASCII)))
        .isEqualTo("MZXW6YTBOI");
    assertThat(TotpCodes.fromBase32("mzxw 6ytb oi======"))
        .isEqualTo("foobar".getBytes(StandardCharsets.US_ASCII));
    assertThat(TotpCodes.fromBase32(TotpCodes.base32(RFC_SECRET))).isEqualTo(RFC_SECRET);
  }
}
