package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.journal.learning.LearningProposal;
import ai.tradepilot.journal.learning.LearningProposalRepository;
import ai.tradepilot.journal.learning.LearningProposalService;
import ai.tradepilot.journal.learning.ProposalStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * R17 learning proposals against real PostgreSQL (Flyway V46): private per account, versioned,
 * decided by the trader, words never edited in place, rows never deleted, and nothing but the API
 * depends on them (no automatic adoption).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class LearningProposalIT {

  @Autowired private LearningProposalService service;
  @Autowired private LearningProposalRepository repository;
  @Autowired private JdbcClient jdbc;
  @Autowired private ConfigurableApplicationContext context;

  private static LearningProposalService.Draft draft(String title) {
    return new LearningProposalService.Draft(
        title,
        "Let the 09:30 fake-out wait one more 5m candle.",
        "The replay as of 09:35 showed the trigger fired into the sweep.",
        new LearningProposal.Evidence(
            "XAUTUSD",
            LocalDate.of(2026, 12, 16),
            Instant.parse("2026-12-16T14:35:00Z"),
            List.of(11L, 12L)));
  }

  @Test
  void versionedPrivateAndDecidedByTheTrader() {
    UUID user = user();
    UUID other = user();

    LearningProposal v1 = service.propose(user, draft("Wait a candle"));
    LearningProposal v2 = service.revise(user, v1.key(), draft("Wait one 5m candle"));
    LearningProposal decided = service.decide(user, v1.key(), ProposalStatus.ACCEPTED);

    List<LearningProposal> history = service.history(user, v1.key());
    assertThat(history).extracting(LearningProposal::version).containsExactly(1, 2);
    assertThat(history)
        .extracting(LearningProposal::status)
        .containsExactly(ProposalStatus.SUPERSEDED, ProposalStatus.ACCEPTED);
    assertThat(history.get(1).evidence().planIds()).containsExactly(11L, 12L);
    assertThat(history.get(1).evidence().asOf()).isEqualTo(Instant.parse("2026-12-16T14:35:00Z"));
    assertThat(decided.decidedAt()).isNotNull();
    assertThat(v2.version()).isEqualTo(2);
    assertThat(service.list(user))
        .singleElement()
        .extracting(LearningProposal::title)
        .isEqualTo("Wait one 5m candle");

    // Private: another account sees nothing and cannot touch it.
    assertThat(service.list(other)).isEmpty();
    assertThatThrownBy(() -> service.history(other, v1.key()))
        .isInstanceOf(NoSuchElementException.class);
    assertThatThrownBy(() -> service.decide(other, v1.key(), ProposalStatus.REJECTED))
        .isInstanceOf(NoSuchElementException.class);
    // Decided once.
    assertThatThrownBy(() -> service.decide(user, v1.key(), ProposalStatus.REJECTED))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void wordsCannotBeEditedAndRowsCannotBeDeleted() {
    UUID user = user();
    LearningProposal v1 = service.propose(user, draft("Keep words"));

    assertThatThrownBy(() ->
            jdbc.sql("UPDATE learning_proposal SET change_text = 'edited' WHERE id = :id")
                .param("id", v1.id())
                .update())
        .hasMessageContaining("cannot be edited");
    assertThatThrownBy(() ->
            jdbc.sql("DELETE FROM learning_proposal WHERE id = :id").param("id", v1.id()).update())
        .hasMessageContaining("kept");
    assertThat(repository.versions(user, v1.key()))
        .singleElement()
        .extracting(LearningProposal::change)
        .isEqualTo("Let the 09:30 fake-out wait one more 5m candle.");
  }

  @Test
  void onlyTheApiDependsOnProposals() {
    assertThat(dependents(LearningProposalService.class))
        .containsExactly("learningProposalController");
    assertThat(dependents(LearningProposalRepository.class))
        .containsExactly(beanName(LearningProposalService.class));
  }

  /** Beans that depend on the bean of a type, this test class left out. */
  private List<String> dependents(Class<?> type) {
    return Arrays.stream(context.getBeanFactory().getDependentBeans(beanName(type)))
        .filter(name -> !name.equals(getClass().getName()))
        .toList();
  }

  /** The single bean name of a type. */
  private String beanName(Class<?> type) {
    String[] names = context.getBeanNamesForType(type);
    assertThat(names).hasSize(1);
    return names[0];
  }

  private UUID user() {
    UUID user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@example.com")
        .update();
    return user;
  }
}
