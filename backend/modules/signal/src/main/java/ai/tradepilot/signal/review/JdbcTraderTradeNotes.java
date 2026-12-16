package ai.tradepilot.signal.review;

import java.math.BigDecimal;
import java.sql.Array;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads {@code trade_note} joined with {@code trade} for the nightly review (ADR-0056). Read only;
 * the notes are written by the journal module.
 */
@Repository
public class JdbcTraderTradeNotes implements TraderTradeNotes {

  /** Most notes put in front of the AI in one review. */
  static final int MAX_NOTES = 20;

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTraderTradeNotes(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<String> linesBetween(UUID userId, Instant from, Instant to) {
    return jdbc.sql(
            "SELECT t.symbol, t.direction, t.status, t.pnl, n.note, n.tags FROM trade_note n"
                + " JOIN trade t ON t.id = n.trade_id"
                + " WHERE n.user_id = :user AND n.updated_at >= :from AND n.updated_at < :to"
                + " ORDER BY n.updated_at DESC LIMIT :limit")
        .param("user", userId)
        .param("from", from.atOffset(ZoneOffset.UTC))
        .param("to", to.atOffset(ZoneOffset.UTC))
        .param("limit", MAX_NOTES)
        .query((rs, n) -> {
          BigDecimal pnl = rs.getBigDecimal("pnl");
          Array tags = rs.getArray("tags");
          String[] tagList = tags == null ? new String[0] : (String[]) tags.getArray();
          return line(
              rs.getString("symbol"),
              rs.getString("direction"),
              rs.getString("status"),
              pnl,
              rs.getString("note"),
              tagList);
        })
        .list();
  }

  /** One line, for example {@code BTCUSD LONG closed -12.40: late entry [late-entry]}. */
  static String line(
      String symbol, String direction, String status, BigDecimal pnl, String note, String[] tags) {
    StringBuilder s =
        new StringBuilder(symbol)
            .append(' ')
            .append(direction)
            .append(' ')
            .append(status.toLowerCase(Locale.ROOT));
    if (pnl != null) {
      s.append(' ')
          .append(pnl.signum() >= 0 ? "+" : "")
          .append(pnl.setScale(2, java.math.RoundingMode.HALF_EVEN));
    }
    s.append(": ").append(note.isBlank() ? "(no text)" : note.strip());
    if (tags.length > 0) {
      s.append(" [").append(String.join(", ", tags)).append(']');
    }
    return s.toString();
  }
}
