package ai.tradepilot.notification.command;

import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.risk.discipline.DisciplineProfile;
import ai.tradepilot.risk.discipline.DisciplineRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Route phone commands to the designated owner, or the sole account for personal actions. */
@Component
public class CommandAccount {

  private final TradingAccountService accounts;
  private final DisciplineRepository profiles;

  /**
   * @param accounts knows which account trades on Delta
   * @param profiles every account with a discipline profile
   */
  public CommandAccount(TradingAccountService accounts, DisciplineRepository profiles) {
    this.accounts = accounts;
    this.profiles = profiles;
  }

  /**
   * @return the account to act on, if it is clear which one
   */
  public Optional<UUID> resolve() {
    Optional<UUID> onDelta = accounts.designatedOwner();
    if (onDelta.isPresent()) {
      return onDelta;
    }
    List<DisciplineProfile> all = profiles.findAll();
    return all.size() == 1 ? Optional.of(all.getFirst().userId()) : Optional.empty();
  }
}
