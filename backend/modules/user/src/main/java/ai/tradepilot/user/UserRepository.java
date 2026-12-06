package ai.tradepilot.user;

import java.util.Optional;
import java.util.UUID;

/** Storage port for {@link AppUser} accounts (repository pattern: callers never see SQL). */
public interface UserRepository {

  /**
   * Inserts a new account.
   *
   * @param user the account to store
   * @throws org.springframework.dao.DuplicateKeyException if the email is already registered
   */
  void insert(AppUser user);

  /**
   * Finds an account by its normalised email.
   *
   * @param email email as returned by {@link AppUser#normaliseEmail(String)}
   * @return the account, or empty when no account uses that email
   */
  Optional<AppUser> findByEmail(String email);

  /**
   * Finds an account by id.
   *
   * @param id account id
   * @return the account, or empty when it does not exist
   */
  Optional<AppUser> findById(UUID id);
}
