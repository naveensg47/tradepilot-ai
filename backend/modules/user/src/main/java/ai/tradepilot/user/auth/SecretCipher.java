package ai.tradepilot.user.auth;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Encrypts secrets before they are stored (authenticator secrets, exchange API keys), with
 * AES-256-GCM and a key that lives only in the {@code TRADEPILOT_ENCRYPTION_KEY} environment
 * variable.
 *
 * <p>Why encrypt: unlike a password, the server must be able to read the secret back to check
 * codes, so it cannot be hashed. Encrypting it means a leaked database backup alone does not let
 * anyone generate codes. GCM also detects tampering, so a changed row fails to decrypt instead of
 * quietly producing a different secret.
 *
 * <p>Stored format: {@code v1:} followed by Base64 of a random 12-byte IV and the ciphertext. The
 * version prefix lets the key or algorithm change later without guessing what an old row used.
 */
@Component
public class SecretCipher {

  private static final Logger log = LoggerFactory.getLogger(SecretCipher.class);

  private static final String PREFIX = "v1:";
  private static final int KEY_BYTES = 32;
  private static final int IV_BYTES = 12;
  private static final int TAG_BITS = 128;
  private static final SecureRandom RANDOM = new SecureRandom();

  /** Null when no key is configured: two-step sign-in is then unavailable. */
  private final SecretKey key;

  /**
   * @param properties two-step sign-in settings holding the Base64 key
   * @throws IllegalStateException when a key is set but is not Base64 of 32 bytes, so a typo is
   *     caught at start-up and not when someone tries to sign in
   */
  public SecretCipher(TwoFactorProperties properties) {
    String encoded = properties.key() == null ? "" : properties.key().strip();
    if (encoded.isEmpty()) {
      this.key = null;
      log.info(
          "Encryption key not set (TRADEPILOT_ENCRYPTION_KEY): two-step sign-in and keys saved in Settings are unavailable");
      return;
    }
    byte[] raw;
    try {
      raw = Base64.getDecoder().decode(encoded);
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("TRADEPILOT_ENCRYPTION_KEY must be Base64", e);
    }
    if (raw.length != KEY_BYTES) {
      throw new IllegalStateException(
          "TRADEPILOT_ENCRYPTION_KEY must decode to exactly 32 bytes (openssl rand -base64 32)");
    }
    this.key = new SecretKeySpec(raw, "AES");
  }

  /** Returns whether a key is configured, so two-step sign-in can be switched on. */
  public boolean available() {
    return key != null;
  }

  /**
   * Encrypts secret bytes.
   *
   * @param plain the secret
   * @return text safe to store
   */
  public String encrypt(byte[] plain) {
    requireKey();
    byte[] iv = new byte[IV_BYTES];
    RANDOM.nextBytes(iv);
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      byte[] sealed = cipher.doFinal(plain);
      byte[] out = ByteBuffer.allocate(IV_BYTES + sealed.length).put(iv).put(sealed).array();
      return PREFIX + Base64.getEncoder().encodeToString(out);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("AES-GCM encryption failed", e);
    }
  }

  /**
   * Decrypts text written by {@link #encrypt(byte[])}.
   *
   * @param stored stored text
   * @return the secret bytes
   * @throws IllegalStateException when the key changed or the row was tampered with
   */
  public byte[] decrypt(String stored) {
    requireKey();
    if (stored == null || !stored.startsWith(PREFIX)) {
      throw new IllegalStateException("Unknown secret format");
    }
    byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
      return cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(
          "Cannot decrypt a stored secret: TRADEPILOT_ENCRYPTION_KEY changed or the row was altered",
          e);
    }
  }

  /** Fails clearly when called without a key; callers check {@link #available()} first. */
  private void requireKey() {
    if (key == null) {
      throw new IllegalStateException("TRADEPILOT_ENCRYPTION_KEY is not set");
    }
  }
}
