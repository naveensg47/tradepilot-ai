package ai.tradepilot.signal.review;

import ai.tradepilot.common.exchange.ExchangeOwner;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Gives nightly reviews written before V43 to the current exchange owner, once, at start-up
 * (IR-02).
 *
 * <p>Those rows cannot say whose private inputs taught them, so V43 marks them "owner inputs, owner
 * unknown" and they stop being used. In a one-owner app the owner who wrote them is almost always
 * the owner today, so by default the first start after the upgrade stamps them with that owner and
 * the lessons and morning-report history stay. Set {@code tradepilot.review.claim-legacy=false}
 * when the owner has changed, to keep them hidden. Runs before the review job's own start-up check,
 * so tonight's review sees the same lessons as yesterday's reads. Rows already stamped are never
 * changed, so a later owner change does not move them.
 */
@Component
public class LegacyReviewClaim implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(LegacyReviewClaim.class);

  private final JdbcClient jdbc;
  private final ExchangeOwner owner;
  private final boolean enabled;

  /**
   * @param jdbc client bound to the application data source
   * @param owner the current exchange owner
   * @param enabled whether to stamp unknown-provenance reviews with that owner
   */
  public LegacyReviewClaim(
      JdbcClient jdbc,
      ExchangeOwner owner,
      @Value("${tradepilot.review.claim-legacy:true}") boolean enabled) {
    this.jdbc = jdbc;
    this.owner = owner;
    this.enabled = enabled;
  }

  /**
   * Stamps the unknown-provenance reviews, if switched on and an owner is set.
   *
   * @param args start-up arguments, unused
   */
  @Override
  public void run(ApplicationArguments args) {
    claim();
  }

  /**
   * Stamps every review with owner inputs and no known owner with the current owner.
   *
   * @return how many reviews were stamped
   */
  public int claim() {
    Optional<UUID> id = owner.id();
    if (!enabled || id.isEmpty()) {
      log.debug(
          "Legacy nightly reviews left as they are (claim {}, owner set {})",
          enabled,
          id.isPresent());
      return 0;
    }
    int stamped;
    try {
      stamped =
          jdbc.sql(
                  "UPDATE daily_review SET inputs_from = :owner"
                      + " WHERE owner_inputs AND inputs_from IS NULL"
                      + " AND EXISTS (SELECT 1 FROM app_user WHERE id = :owner)")
              .param("owner", id.get())
              .update();
    } catch (RuntimeException e) {
      log.warn("Could not claim earlier nightly reviews for the owner: {}", e.getMessage());
      return 0;
    }
    if (stamped > 0) {
      log.info(
          "Gave {} nightly review(s) written before provenance was recorded to exchange owner {}"
              + " (tradepilot.review.claim-legacy=false keeps them hidden)",
          stamped,
          id.get());
    }
    return stamped;
  }
}
