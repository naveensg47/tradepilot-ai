package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.notification.feed.AlertFeed;
import ai.tradepilot.notification.feed.Cursor;
import ai.tradepilot.notification.feed.ReviewRow;
import ai.tradepilot.signal.review.DailyReview;
import ai.tradepilot.signal.review.DailyReviewRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * IR-02 on a real PostgreSQL (Flyway V43): a nightly review taught by an earlier owner's private
 * inputs, or by unknown inputs (rows before V43), is kept but not fed to the AI, shown, or sent to
 * Telegram while another account is the exchange owner. Synthetic accounts; no AI or exchange.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    properties = {
      "tradepilot.trading.exchange-owner-id=" + ReviewProvenanceIT.OWNER,
      // No real nightly review racing the synthetic rows.
      "tradepilot.review.enabled=false"
    })
@Import(PostgresTestContainer.class)
class ReviewProvenanceIT {

  static final String OWNER = "00000000-0000-0000-0000-0000000000b2";
  private static final UUID OWNER_ID = UUID.fromString(OWNER);
  private static final UUID OLD_OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
  private static final Instant AT = Instant.parse("2032-05-04T01:00:00Z");

  @Autowired private DailyReviewRepository reviews;
  @Autowired private AlertFeed feed;
  @Autowired private JdbcClient jdbc;
  @Autowired private ai.tradepilot.signal.review.LegacyReviewClaim claim;

  /** Newest first: old owner's, then legacy, then the owner's own, then calls-only. */
  @Test
  void onlyTheOwnersOwnOrInputFreeReviewsAreUsed() {
    for (UUID id : List.of(OWNER_ID, OLD_OWNER)) {
      jdbc.sql(
              "INSERT INTO app_user(id,email,password_hash,role,status,created_at)"
                  + " VALUES (:id, :email,'fake','USER','ACTIVE',now()) ON CONFLICT DO NOTHING")
          .param("id", id)
          .param("email", id + "@example.invalid")
          .update();
    }
    long before = feed.head(ai.tradepilot.notification.feed.FeedSource.REVIEWS).lastId();
    reviews.save(review(LocalDate.of(2032, 5, 1), false, null, "calls only"));
    reviews.save(review(LocalDate.of(2032, 5, 2), true, OWNER_ID, "mine"));
    // A row written before V43: the defaults say "owner inputs, owner unknown".
    jdbc.sql(
            "INSERT INTO daily_review (review_date, zone, window_start, window_end, calls, wins,"
                + " losses, net_points, lessons, lessons_by_ai, report, facts, created_at)"
                + " VALUES ('2032-05-03','UTC',now(),now(),1,1,0,1,'legacy',true,'legacy',"
                + " 'facts',now())")
        .update();
    DailyReview old = reviews.save(review(LocalDate.of(2032, 5, 4), true, OLD_OWNER, "theirs"));

    assertThat(old.inputsFrom()).as("save returns the stored row").isEqualTo(OLD_OWNER);
    assertThat(reviews.latest()).get().extracting(DailyReview::lessons).isEqualTo(List.of("mine"));
    assertThat(reviews.find(LocalDate.of(2032, 5, 4))).isEmpty();
    assertThat(reviews.find(LocalDate.of(2032, 5, 3))).isEmpty();
    assertThat(reviews.find(LocalDate.of(2032, 5, 1))).isPresent();
    assertThat(
            jdbc.sql("SELECT count(*) FROM daily_review WHERE review_date >= '2032-05-01'")
                .query(Long.class)
                .single())
        .as("nothing deleted")
        .isEqualTo(4);
    assertThat(feed.reviews(new Cursor(before, null), 10))
        .extracting(ReviewRow::reviewDate)
        .containsExactly(LocalDate.of(2032, 5, 1), LocalDate.of(2032, 5, 2));

    // The start-up claim gives the unknown-provenance row to the current owner, never the
    // old owner's row.
    assertThat(claim.claim()).isEqualTo(1);
    assertThat(reviews.find(LocalDate.of(2032, 5, 3)))
        .get()
        .extracting(DailyReview::inputsFrom)
        .isEqualTo(OWNER_ID);
    assertThat(reviews.find(LocalDate.of(2032, 5, 4))).isEmpty();
    assertThat(claim.claim()).as("nothing left to claim").isZero();
  }

  /** A synthetic review with one lesson and the given provenance. */
  private static DailyReview review(LocalDate day, boolean ownerInputs, UUID from, String lesson) {
    return new DailyReview(
        null,
        day,
        "UTC",
        AT.minusSeconds(86_400),
        AT,
        1,
        1,
        0,
        BigDecimal.ONE,
        "summary",
        List.of(lesson),
        true,
        "report " + lesson,
        "facts",
        null,
        0,
        0,
        AT,
        ownerInputs,
        from);
  }
}
