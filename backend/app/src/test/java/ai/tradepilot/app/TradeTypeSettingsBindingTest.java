package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.style.TradeTypeSettings;
import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * The shipped application.yml takes no Bitcoin scalps, and one variable brings them back
 * (ADR-0193).
 */
class TradeTypeSettingsBindingTest {

  @Test
  void bitcoinTakesNoScalpsAndGoldKeepsThem() throws IOException {
    TradeTypeSettings shipped = bind(Map.of());

    assertThat(shipped.allowedOn("BTCUSD"))
        .containsExactly(TradingStyle.INTRADAY, TradingStyle.SWING);
    assertThat(shipped.allowedOn("XAUTUSD")).containsExactly(TradingStyle.values());
  }

  @Test
  void theVariableBringsBitcoinScalpsBack() throws IOException {
    TradeTypeSettings changed = bind(Map.of("TRADEPILOT_BTC_TRADE_TYPES", "SCALP,INTRADAY,SWING"));

    assertThat(changed.closedReason("BTCUSD", TradingStyle.SCALP)).isEmpty();
  }

  /** Binds the settings from the shipped file, with the given variables set. */
  private static TradeTypeSettings bind(Map<String, Object> variables) throws IOException {
    var environment = new StandardEnvironment();
    environment.getPropertySources().addFirst(new MapPropertySource("variables", variables));
    new YamlPropertySourceLoader()
        .load("shipped", new ClassPathResource("application.yml"))
        .forEach(environment.getPropertySources()::addLast);
    return Binder.get(environment)
        .bind("tradepilot.signal.trade-types", TradeTypeSettings.class)
        .get();
  }
}
