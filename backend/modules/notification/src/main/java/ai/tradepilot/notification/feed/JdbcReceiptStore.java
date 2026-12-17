package ai.tradepilot.notification.feed;

import ai.tradepilot.notification.DeliveryReceipt;
import ai.tradepilot.notification.DeliveryReceipt.Part;
import java.sql.Array;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@link ReceiptStore} in PostgreSQL ({@code alert_delivery_receipt}, Flyway V44, R13). */
@Repository
public class JdbcReceiptStore implements ReceiptStore {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcReceiptStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Stored load(FeedSource source, long rowId) {
    return jdbc.sql(
            "SELECT parts, attempts FROM alert_delivery_receipt"
                + " WHERE source = :source AND row_id = :row")
        .param("source", source.name())
        .param("row", rowId)
        .query((rs, n) ->
            new Stored(DeliveryReceipt.of(parts(rs.getArray("parts"))), rs.getInt("attempts")))
        .optional()
        .orElseGet(() -> new Stored(new DeliveryReceipt(), 0));
  }

  /** {@inheritDoc} */
  @Override
  public void save(FeedSource source, long rowId, DeliveryReceipt receipt, int attempts) {
    String[] parts = receipt.delivered().stream().map(Part::name).sorted().toArray(String[]::new);
    jdbc.sql(
            """
            INSERT INTO alert_delivery_receipt (source, row_id, parts, attempts, updated_at)
            VALUES (:source, :row, :parts, :attempts, now())
            ON CONFLICT (source, row_id) DO UPDATE
                SET parts = EXCLUDED.parts, attempts = EXCLUDED.attempts,
                    updated_at = EXCLUDED.updated_at
            """)
        .param("source", source.name())
        .param("row", rowId)
        .param("parts", parts)
        .param("attempts", attempts)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void clear(FeedSource source, long rowId) {
    jdbc.sql("DELETE FROM alert_delivery_receipt WHERE source = :source AND row_id = :row")
        .param("source", source.name())
        .param("row", rowId)
        .update();
  }

  /** Reads a {@code TEXT[]}; unknown names are ignored. */
  private static List<Part> parts(Array array) throws java.sql.SQLException {
    List<Part> out = new ArrayList<>();
    if (array == null) {
      return out;
    }
    for (Object o : (Object[]) array.getArray()) {
      try {
        out.add(Part.valueOf(String.valueOf(o)));
      } catch (IllegalArgumentException ignored) {
        // A part this version does not know cannot be skipped safely; treat it as not sent.
      }
    }
    return out;
  }
}
