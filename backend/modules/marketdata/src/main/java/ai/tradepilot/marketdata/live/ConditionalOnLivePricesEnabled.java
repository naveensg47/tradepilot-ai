package ai.tradepilot.marketdata.live;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Registers the annotated component only when live prices are on ({@code
 * tradepilot.marketdata.live.enabled}, default {@code true}). Tests switch it off so no WebSocket
 * or Redis connection is opened. Public, because the api module's price endpoints share it.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(
    prefix = "tradepilot.marketdata.live",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public @interface ConditionalOnLivePricesEnabled {}
