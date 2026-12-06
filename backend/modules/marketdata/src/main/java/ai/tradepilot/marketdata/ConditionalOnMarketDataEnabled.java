package ai.tradepilot.marketdata;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Registers the annotated component only when candle ingestion is on ({@code
 * tradepilot.marketdata.enabled}, default {@code true}). A composed annotation, so the condition is
 * written once instead of repeated on every class.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(
    prefix = "tradepilot.marketdata",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public @interface ConditionalOnMarketDataEnabled {}
