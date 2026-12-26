package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.tradereview.TradeCause;
import ai.tradepilot.notification.feed.AlertFeed;
import ai.tradepilot.notification.feed.Cursor;
import ai.tradepilot.notification.feed.FeedSource;
import ai.tradepilot.notification.feed.TradeReviewRow;
import ai.tradepilot.signal.tradereview.ClosedTrade;
import ai.tradepilot.signal.tradereview.PricePath;
import ai.tradepilot.signal.tradereview.TradeReview;
import ai.tradepilot.signal.tradereview.TradeReviewRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Reviews of closed trades (ADR-0135, Flyway V73) against PostgreSQL: a trade is offered once, a
 * review the AI could not write is offered again later, testnet prices come back as real-market
 * ones, tokens count in the AI budget and the Telegram feed gets only fresh reviews.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class TradeReviewIT {

  private static final int MAX = 26;

  @Autowired private JdbcTemplate jdbc;
  @Autowired private TradeReviewRepository reviews;
  @Autowired private AiSpendHistory spend;
  @Autowired private AlertFeed alerts;

  @Test
  void aClosedTradeIsReviewedFollowedAndCounted() {
    UUID user = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, email, password_hash, role, status, created_at) VALUES (?, ?, 'x', 'USER', 'ACTIVE', now())",
        user,
        user + "@example.com");
    long id = closedTrade(user, 973501);
    Instant now = Instant.now();
    Instant since = now.minus(Duration.ofDays(3));
    Cursor head = alerts.head(FeedSource.TRADE_REVIEWS);
    long calls = spend.usedSince(now.minusSeconds(60)).calls();

    ClosedTrade trade = reviews.nextToReview(user, since, now, MAX).orElseThrow();
    assertThat(trade.id()).isEqualTo(id);
    assertThat(trade.entry()).as("testnet price less its gap").isEqualByComparingTo("3600");
    assertThat(trade.stop()).isEqualByComparingTo("3594");
    assertThat(trade.target1()).isNull();
    assertThat(trade.stoppedOut()).isTrue();
    assertThat(reviews.steps(id)).hasSize(1);

    // The AI could not write it: tried again after an hour, not at once.
    reviews.save(review(trade, now, false));
    assertThat(reviews.nextToReview(user, since, now.minusSeconds(3600), MAX)).isEmpty();
    assertThat(reviews.nextToReview(user, since, now.plusSeconds(1), MAX)).isPresent();
    assertThat(reviews.nextToReview(user, since, now.plusSeconds(1), 1)).isEmpty();
    assertThat(alerts.tradeReviews(head, 10)).as("nothing to tell yet").isEmpty();

    reviews.save(review(trade, now, true));
    assertThat(reviews.nextToReview(user, since, now.plusSeconds(1), MAX)).isEmpty();
    assertThat(spend.usedSince(now.minusSeconds(60)).calls()).isEqualTo(calls + 1);
    assertThat(spend.usedSinceByModel(now.minusSeconds(60), "claude-opus-5-5").inputTokens())
        .isGreaterThanOrEqualTo(3000);
    assertThat(alerts.tradeReviews(head, 10))
        .extracting(TradeReviewRow::lesson)
        .containsExactly("A lesson.");

    List<TradeReview> toFollow = reviews.findToFollow(since, now);
    assertThat(toFollow).extracting(r -> r.trade().id()).contains(id);
    reviews.saveAfter(
        id, new PricePath.After(true, new BigDecimal("18"), new BigDecimal("3")), now);
    assertThat(reviews.findToFollow(since, now)).extracting(r -> r.trade().id()).doesNotContain(id);

    TradeReview stored = reviews.findSince(user, since).getFirst();
    assertThat(stored.cause()).isEqualTo(TradeCause.STOP_TOO_CLOSE);
    assertThat(stored.best()).isEqualByComparingTo("5");
    assertThat(stored.after().target1()).isTrue();
    assertThat(reviews.findSince(UUID.randomUUID(), since)).isEmpty();
  }

  /** A review, by the AI or without it. */
  private static TradeReview review(ClosedTrade t, Instant at, boolean byAi) {
    return new TradeReview(
        t,
        at,
        byAi,
        byAi ? TradeCause.STOP_TOO_CLOSE : null,
        byAi ? "It went up first." : null,
        byAi ? "The stop was tight." : null,
        byAi ? "A lesson." : null,
        byAi ? null : "Daily AI budget used",
        new BigDecimal("5"),
        new BigDecimal("6"),
        null,
        "facts",
        "trade-review-v1",
        byAi ? "claude-opus-5-5" : null,
        byAi ? 3000 : 0,
        byAi ? 200 : 0);
  }

  /** A gold buy stopped out on the testnet, whose prices were 5 points above the real market. */
  private long closedTrade(UUID user, long decisionId) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason) VALUES (?, 'XAUTUSD', '5m',"
            + " now() - interval '77 days', now(), 3600, 'SKIPPED', 'TEST')",
        decisionId);
    Long checkId =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (?, ?, true, 'ACTIVE', '[]',"
                + " 0.5, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            decisionId,
            user);
    Long id =
        jdbc.queryForObject(
            "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
                + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
                + " take_profit_price, entry_price, exit_price, price_shift, risk_pct,"
                + " entry_expires_at, created_at, updated_at, opened_at, closed_at, pnl, fees,"
                + " risk_amount, equity_at_entry, exit_reason)"
                + " VALUES (?, ?, ?, 'XAUTUSD', 'LONG', 'CLOSED', ?, 5, 5, 3605, 3599, 3625, 3605,"
                + " 3599, 5, 0.5, now(), now(), now(), now() - interval '10 minutes',"
                + " now() - interval '2 minutes', -5, 0.2, 5, 200, 'STOP_LOSS') RETURNING id",
            Long.class,
            checkId,
            decisionId,
            user,
            "review-" + checkId);
    jdbc.update(
        "INSERT INTO trade_event (trade_id, event_type, detail, at) VALUES (?, 'CLOSED',"
            + " 'Closed at the stop.', now())",
        id);
    return id;
  }
}
