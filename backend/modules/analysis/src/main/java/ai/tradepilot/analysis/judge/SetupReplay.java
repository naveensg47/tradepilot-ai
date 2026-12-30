package ai.tradepilot.analysis.judge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Private, immutable capture. Never expose the envelope via a decision, DTO or log. */
public final class SetupReplay {
  private final String envelope;
  private final String checksum;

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

  public String envelope() {
    return envelope;
  }

  public String checksum() {
    return checksum;
  }

  @Override
  public String toString() {
    return "SetupReplay[private]";
  }
}
