package ai.tradepilot.workshop;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Every broker account that plugged into the workshop. */
@Component
public class StrategyAccounts {

  private final List<StrategyAccount> accounts;

  /**
   * @param accounts found by Spring
   */
  public StrategyAccounts(List<StrategyAccount> accounts) {
    this.accounts = List.copyOf(accounts);
  }

  /**
   * All of them.
   *
   * @return the accounts
   */
  public List<StrategyAccount> all() {
    return accounts;
  }

  /**
   * One account.
   *
   * @param key its key
   * @return the account, or empty
   */
  public Optional<StrategyAccount> find(String key) {
    return accounts.stream().filter(a -> a.key().equals(key)).findFirst();
  }
}
