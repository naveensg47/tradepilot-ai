package ai.tradepilot.user.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Two-step sign-in settings, bound from {@code tradepilot.security.two-factor.*} (ADR-0054).
 *
 * @param key Base64 AES key of exactly 32 bytes that encrypts each authenticator secret at rest,
 *     from {@code TRADEPILOT_ENCRYPTION_KEY}; blank means two-step sign-in cannot be switched on
 *     (see docs/setup/credentials.md)
 * @param issuer name the authenticator app shows next to the code
 * @param challengeTtl how long the "type your code" step stays open after the password was right
 * @param maxCodeAttempts wrong codes allowed in one sign-in before the password must be typed again
 * @param recoveryCodes how many one-time recovery codes are handed out when it is switched on
 */
@ConfigurationProperties("tradepilot.security.two-factor")
public record TwoFactorProperties(
    @DefaultValue("") String key,
    @DefaultValue("TradePilot") String issuer,
    @DefaultValue("5m") Duration challengeTtl,
    @DefaultValue("5") int maxCodeAttempts,
    @DefaultValue("10") int recoveryCodes) {}
