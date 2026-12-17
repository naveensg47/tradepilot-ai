package ai.tradepilot.backtest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.marketdata.MarketDataProperties;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;
import org.springframework.util.ClassUtils;

/**
 * R14 acceptance, "shadow zero exchange calls": nothing in research, backtests or replays can send
 * an order. No class of this module holds an {@link ExchangeGateway}, directly or through a
 * collaborator it is built with, except the instrument catalog, which only reads contract details
 * (tick size, contract value) and is checked here to touch nothing else.
 */
class ResearchCannotTradeTest {

  /**
   * Collaborators allowed to hold the gateway because they only read public contract details;
   * checked by {@link #theInstrumentCatalogOnlyReadsContractDetails()}.
   */
  private static final java.util.Set<Class<?>> READ_ONLY =
      java.util.Set.of(InstrumentCatalog.class);

  @Test
  void noResearchClassCanReachTheExchange() throws Exception {
    ClassPathScanningCandidateComponentProvider scan =
        new ClassPathScanningCandidateComponentProvider(false) {
          @Override
          protected boolean isCandidateComponent(
              org.springframework.beans.factory.annotation.AnnotatedBeanDefinition d) {
            return true;
          }
        };
    scan.addIncludeFilter(new RegexPatternTypeFilter(java.util.regex.Pattern.compile(".*")));
    List<String> reaching = new ArrayList<>();
    int checked = 0;
    for (BeanDefinition d : scan.findCandidateComponents("ai.tradepilot.backtest")) {
      Class<?> type = ClassUtils.forName(d.getBeanClassName(), getClass().getClassLoader());
      if (type.getName().endsWith("Test")) {
        continue;
      }
      checked++;
      for (Class<?> dep : dependencies(type)) {
        if (ExchangeGateway.class.isAssignableFrom(dep)) {
          reaching.add(type.getSimpleName() + " holds " + dep.getSimpleName());
        } else if (dep.getName().startsWith("ai.tradepilot.") && !READ_ONLY.contains(dep)) {
          for (Class<?> second : dependencies(dep)) {
            if (ExchangeGateway.class.isAssignableFrom(second)) {
              reaching.add(type.getSimpleName() + " -> " + dep.getSimpleName() + " holds it");
            }
          }
        }
      }
    }
    assertThat(checked).as("the scan found the module's classes").isGreaterThan(50);
    assertThat(reaching).isEmpty();
  }

  /** Types of a class's fields and constructor parameters. */
  private static List<Class<?>> dependencies(Class<?> type) {
    List<Class<?>> out = new ArrayList<>();
    for (Field f : type.getDeclaredFields()) {
      out.add(f.getType());
    }
    for (Constructor<?> c : type.getDeclaredConstructors()) {
      out.addAll(List.of(c.getParameterTypes()));
    }
    return out;
  }

  @Test
  void theInstrumentCatalogOnlyReadsContractDetails() {
    ExchangeGateway exchange = mock(ExchangeGateway.class);
    when(exchange.getInstrument("BTCUSD")).thenReturn(mock(Instrument.class));
    InstrumentCatalog catalog =
        new InstrumentCatalog(
            exchange,
            new MarketDataProperties(
                true, List.of("BTCUSD"), List.of("15m"), 90, Duration.ofSeconds(15), 2),
            Clock.systemUTC());

    catalog.get("BTCUSD");
    catalog.all();

    verify(exchange, atLeastOnce()).getInstrument("BTCUSD");
    verifyNoMoreInteractions(exchange);
  }
}
