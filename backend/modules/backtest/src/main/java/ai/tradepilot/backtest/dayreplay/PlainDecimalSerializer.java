package ai.tradepilot.backtest.dayreplay;

import java.math.BigDecimal;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Writes a {@link BigDecimal} as a plain decimal string, such as {@code "2650.5"} (IR-09).
 *
 * <p>The app sends money and exchange prices as decimal strings so the browser never rounds them
 * through a floating-point number, and the day-replay types in the frontend already say so. Plain
 * form, never {@code "2.65E+3"}, so the screen can show the value as it is.
 */
public final class PlainDecimalSerializer extends StdSerializer<BigDecimal> {

  /** Used by Jackson through {@code @JsonSerialize}. */
  public PlainDecimalSerializer() {
    super(BigDecimal.class);
  }

  /**
   * Writes the value as its plain string.
   *
   * @param value the decimal, never null (Jackson writes null itself)
   * @param gen where the JSON goes
   * @param ctxt serialization context, unused
   */
  @Override
  public void serialize(BigDecimal value, JsonGenerator gen, SerializationContext ctxt) {
    gen.writeString(value.toPlainString());
  }
}
