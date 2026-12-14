package ai.tradepilot.user.auth;

import java.nio.ByteBuffer;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Locale;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Six-digit codes from an authenticator app (Google Authenticator, Microsoft Authenticator,
 * 1Password and the like), as defined by RFC 6238 (TOTP) on top of RFC 4226 (HOTP).
 *
 * <p>How it works: the server and the phone share a random secret. Every 30 seconds both compute
 * HMAC-SHA1(secret, number of 30-second steps since 1970) and cut the result down to six digits.
 * Nothing is sent between them, so the code works offline and a stolen password alone is not enough
 * to sign in.
 *
 * <p>One step either side of "now" is accepted so a phone clock that is a few seconds off still
 * works. The caller remembers the last step used so a code cannot be replayed.
 */
final class TotpCodes {

  /** Length of a code; every common authenticator app uses 6. */
  static final int DIGITS = 6;

  /** Seconds each code is valid for; the RFC default that every app assumes. */
  static final long PERIOD_SECONDS = 30;

  /** Steps accepted either side of now, to allow for clock drift. */
  static final int DRIFT_STEPS = 1;

  private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  private static final int MODULO = 1_000_000;

  private TotpCodes() {}

  /**
   * Returns the 30-second step a moment falls in.
   *
   * @param at the moment
   * @return seconds since 1970 divided by 30
   */
  static long step(Instant at) {
    return Math.floorDiv(at.getEpochSecond(), PERIOD_SECONDS);
  }

  /**
   * Computes the code for one step (RFC 4226 section 5.3, dynamic truncation).
   *
   * @param secret shared secret bytes
   * @param step 30-second step
   * @return the six-digit code, zero-padded
   */
  static String codeAt(byte[] secret, long step) {
    try {
      Mac mac = Mac.getInstance("HmacSHA1");
      mac.init(new SecretKeySpec(secret, "HmacSHA1"));
      byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
      int offset = hash[hash.length - 1] & 0x0f;
      int binary =
          ((hash[offset] & 0x7f) << 24)
              | ((hash[offset + 1] & 0xff) << 16)
              | ((hash[offset + 2] & 0xff) << 8)
              | (hash[offset + 3] & 0xff);
      return String.format(Locale.ROOT, "%0" + DIGITS + "d", binary % MODULO);
    } catch (NoSuchAlgorithmException | InvalidKeyException e) {
      throw new IllegalStateException("HmacSHA1 is required by every Java runtime", e);
    }
  }

  /**
   * Checks a typed code against now and one step either side.
   *
   * @param secret shared secret bytes
   * @param typed code as typed; spaces are ignored
   * @param now current time
   * @return the matching step, or empty when the code is wrong
   */
  static OptionalLong match(byte[] secret, String typed, Instant now) {
    String code = typed == null ? "" : typed.replace(" ", "");
    if (code.length() != DIGITS || !code.chars().allMatch(Character::isDigit)) {
      return OptionalLong.empty();
    }
    long current = step(now);
    for (long candidate = current - DRIFT_STEPS; candidate <= current + DRIFT_STEPS; candidate++) {
      // Constant-time comparison: response time must not reveal how many digits were right.
      if (MessageDigest.isEqual(codeAt(secret, candidate).getBytes(), code.getBytes())) {
        return OptionalLong.of(candidate);
      }
    }
    return OptionalLong.empty();
  }

  /**
   * Encodes bytes as RFC 4648 Base32 without padding, the format authenticator apps expect.
   *
   * @param bytes secret bytes
   * @return upper-case Base32 text
   */
  static String base32(byte[] bytes) {
    StringBuilder out = new StringBuilder((bytes.length * 8 + 4) / 5);
    int buffer = 0;
    int bits = 0;
    for (byte b : bytes) {
      buffer = (buffer << 8) | (b & 0xff);
      bits += 8;
      while (bits >= 5) {
        out.append(BASE32.charAt((buffer >> (bits - 5)) & 0x1f));
        bits -= 5;
      }
    }
    if (bits > 0) {
      out.append(BASE32.charAt((buffer << (5 - bits)) & 0x1f));
    }
    return out.toString();
  }

  /**
   * Decodes RFC 4648 Base32 (case, spaces and padding ignored).
   *
   * @param text Base32 text
   * @return the bytes
   * @throws IllegalArgumentException on a character outside the Base32 alphabet
   */
  static byte[] fromBase32(String text) {
    String clean = text.replace(" ", "").replace("=", "").toUpperCase(Locale.ROOT);
    ByteBuffer out = ByteBuffer.allocate(clean.length() * 5 / 8);
    int buffer = 0;
    int bits = 0;
    for (char c : clean.toCharArray()) {
      int value = BASE32.indexOf(c);
      if (value < 0) {
        throw new IllegalArgumentException("Not a Base32 character");
      }
      buffer = (buffer << 5) | value;
      bits += 5;
      if (bits >= 8) {
        out.put((byte) (buffer >> (bits - 8)));
        bits -= 8;
      }
    }
    return out.array();
  }
}
