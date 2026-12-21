package ai.tradepilot.user.auth;

import ai.tradepilot.common.exchange.PasswordConfirmation;
import ai.tradepilot.user.UserRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Answers {@link PasswordConfirmation} from the stored password hash (ADR-0109): the trader types
 * the password again before the app may trade real money. Wrong attempts are logged, never the
 * password.
 */
@Component
public class AccountPasswordConfirmation implements PasswordConfirmation {

  private static final Logger log = LoggerFactory.getLogger(AccountPasswordConfirmation.class);

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;

  /**
   * @param users account storage
   * @param passwordEncoder checks a typed password against the stored hash
   */
  public AccountPasswordConfirmation(UserRepository users, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
  }

  /** {@inheritDoc} */
  @Override
  public boolean matches(UUID userId, String password) {
    if (password == null || password.isEmpty()) {
      return false;
    }
    boolean ok =
        users
            .findById(userId)
            .map(u -> passwordEncoder.matches(password, u.passwordHash()))
            .orElse(false);
    if (!ok) {
      log.info("User {} typed a wrong password to confirm a real-money step", userId);
    }
    return ok;
  }
}
