package ai.tradepilot.risk.quiet;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link QuietMarketRepository} on table {@code quiet_market}. Why the
 * table exists is documented on {@link QuietMarketSettings}.
 */
@Repository
public class JdbcQuietMarketRepository implements QuietMarketRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcQuietMarketRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<QuietMarketSettings> find() {
    return jdbc.sql(
            "SELECT holiday_mode, weekend_prep, scalp_to_swing FROM quiet_market WHERE id = 1")
        .query((rs, n) ->
            new QuietMarketSettings(
                HolidayMode.valueOf(rs.getString("holiday_mode")),
                rs.getBoolean("weekend_prep"),
                rs.getBoolean("scalp_to_swing")))
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void save(QuietMarketSettings s, Instant at) {
    jdbc.sql(
            """
            INSERT INTO quiet_market (id, holiday_mode, weekend_prep, scalp_to_swing, changed_at)
            VALUES (1, :mode, :prep, :swing, :at)
            ON CONFLICT (id) DO UPDATE SET holiday_mode = EXCLUDED.holiday_mode,
                weekend_prep = EXCLUDED.weekend_prep, scalp_to_swing = EXCLUDED.scalp_to_swing,
                changed_at = EXCLUDED.changed_at
            """)
        .param("mode", s.holidayMode().name())
        .param("prep", s.weekendPrep())
        .param("swing", s.scalpToSwing())
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }
}
