package ai.tradepilot.notification.command;

import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.risk.discipline.DisciplineProfile;
import ai.tradepilot.risk.discipline.DisciplineRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Which app account a phone command acts on. The bot has one chat (ADR-0050), and Phase 4 still
 * trades one exchange key, so the answer is: the account that sends orders to Delta; failing that,
 * the only account there is. With several accounts and none on Delta the bot cannot tell, and says
 * so instead of guessing.
 */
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
    Optional<UUID> onDelta = accounts.exchangeAccount();
    if (onDelta.isPresent()) {
      return onDelta;
    }
    List<DisciplineProfile> all = profiles.findAll();
    return all.size() == 1 ? Optional.of(all.getFirst().userId()) : Optional.empty();
  }
}
