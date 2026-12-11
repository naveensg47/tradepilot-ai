package ai.tradepilot.context.orderbook;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Order book liquidity, under {@code tradepilot.context.order-book} (ADR-0047).
 *
 * @param enabled read the book at all
 * @param baseUrl Delta's public REST host for the real market (no key needed)
 * @param depth levels asked for per side
 * @param bandPct only levels within this percent of the mid price count (far junk orders are
 *     ignored)
 * @param nearPct the "near the price" band, in percent
 * @param walls biggest resting orders listed per side
 * @param wallMultiple a level counts as a wall only at this many times the median level size
 * @param cacheFor how long one read of the book is reused
 */
@ConfigurationProperties("tradepilot.context.order-book")
public record OrderBookSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("https://api.india.delta.exchange") String baseUrl,
    @DefaultValue("1000") int depth,
    @DefaultValue("1.0") BigDecimal bandPct,
    @DefaultValue("0.25") BigDecimal nearPct,
    @DefaultValue("2") int walls,
    @DefaultValue("3") BigDecimal wallMultiple,
    @DefaultValue("20s") Duration cacheFor) {}
