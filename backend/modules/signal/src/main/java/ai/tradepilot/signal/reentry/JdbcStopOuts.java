package ai.tradepilot.signal.reentry;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads, never writes, table {@code trade} (owned by execution) for {@link StopOuts}. A read model
 * here keeps the signal module free of a dependency on execution, as {@code JdbcTakenCalls} does.
 *
 * <p>A testnet trade's stop is stored in the testnet's prices. It is moved back by the trade's
 * shift (ADR-0113) here, because the re-entry rule compares it with real-market candles.
 */
@Repository
public class JdbcStopOuts implements StopOuts {

  private final JdbcClient jdbc;
  private final ObjectProvider<ExchangeVenueSource> venues;

  /**
   * @param jdbc client bound to the application data source
   * @param venues which Delta account is in use; the testnet when nothing answers
   */
  public JdbcStopOuts(JdbcClient jdbc, ObjectProvider<ExchangeVenueSource> venues) {
    this.jdbc = jdbc;
    this.venues = venues;
  }

  /** {@inheritDoc} */
  @Override
  public List<StopOut> since(String symbol, Instant since) {
    ExchangeVenueSource source = venues.getIfAvailable();
    ExchangeVenue venue = source == null ? ExchangeVenue.TESTNET : source.current();
    return jdbc.sql(
            """
            SELECT t.id, t.decision_id, t.symbol, t.direction,
                   t.stop_price - COALESCE(t.price_shift, 0) AS stop, t.closed_at
            FROM trade t
            WHERE t.symbol = :symbol AND t.venue = :venue AND t.status = 'CLOSED'
              AND t.exit_reason = 'STOP_LOSS' AND t.closed_at >= :since
              AND NOT EXISTS (SELECT 1 FROM signal s WHERE s.analysis_run_id = t.decision_id
                                AND (s.setup_type IN ('MULTI_DAY_BREAKOUT', 'RANGE_TRIAL', 'NEWS_FIRST_MOVE', 'GOLD_NIGHT_RETURN')
                                     OR s.adopted_strategy_id IS NOT NULL))
              AND NOT EXISTS (SELECT 1 FROM ready_trade r WHERE r.re_entry_of_trade = t.id)
              AND NOT EXISTS (SELECT 1 FROM ready_trade r
                              WHERE r.fired_decision_id = t.decision_id
                                AND r.re_entry_of_trade IS NOT NULL)
            ORDER BY t.closed_at
            """)
        .param("symbol", symbol)
        .param("venue", venue.name())
        .param("since", since.atOffset(ZoneOffset.UTC))
        .query((rs, row) ->
            new StopOut(
                rs.getLong("id"),
                rs.getLong("decision_id"),
                rs.getString("symbol"),
                Direction.valueOf(rs.getString("direction")),
                rs.getDouble("stop"),
                rs.getObject("closed_at", OffsetDateTime.class).toInstant()))
        .list();
  }
}
