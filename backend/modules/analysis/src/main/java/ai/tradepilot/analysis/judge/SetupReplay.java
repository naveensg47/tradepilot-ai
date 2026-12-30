package ai.tradepilot.analysis.judge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Private, immutable capture. Never expose the envelope via a decision, DTO or log. */
public final class SetupReplay {
  private final String envelope;
  private final String checksum;

  /** Keeps the text and its SHA-256 checksum. */
  public SetupReplay(String envelope) {
    this.envelope = envelope;
    try {
      checksum =
          HexFormat.of()
              .formatHex(
                  MessageDigest.getInstance("SHA-256")
                      .digest(envelope.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The private JSON text. */
  public String envelope() {
    return envelope;
  }

  /** SHA-256 of the UTF-8 text, in lower-case hex. */
  public String checksum() {
    return checksum;
  }

  /** Hides the content, so a log line can never print it. */
  @Override
  public String toString() {
    return "SetupReplay[private]";
  }
}
