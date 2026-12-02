package ai.tradepilot.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the TradePilot AI backend.
 *
 * <p>Scans the whole {@code ai.tradepilot} namespace so each module contributes its own
 * {@code @Configuration}; modules never reference each other's internals.
 */
@SpringBootApplication(scanBasePackages = "ai.tradepilot")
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
