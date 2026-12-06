package ai.tradepilot.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point of the TradePilot AI backend.
 *
 * <p>Scans the whole {@code ai.tradepilot} namespace: each module's {@code @Service},
 * {@code @Repository}, {@code @Component} and {@code @RestController} classes, its few
 * {@code @Configuration} classes for third-party objects (ADR-0013), and every
 * {@code @ConfigurationProperties} record. Modules never reference each other's internals.
 */
@SpringBootApplication(scanBasePackages = "ai.tradepilot")
@ConfigurationPropertiesScan("ai.tradepilot")
public class TradePilotApplication {

  /**
   * Starts the application.
   *
   * @param args command line arguments
   */
  public static void main(String[] args) {
    SpringApplication.run(TradePilotApplication.class, args);
  }
}
