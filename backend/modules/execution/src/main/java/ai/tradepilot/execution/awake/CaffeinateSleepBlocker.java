package ai.tradepilot.execution.awake;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Holds a Mac awake with {@code caffeinate}, the tool Apple ships for this.
 *
 * <p>{@code -i} stops only the idle sleep: the screen still turns off. {@code -w <our pid>} makes
 * it end with this app, even when the app is killed, so a Mac is never left awake by a dead app. No
 * option stops the sleep that follows closing the lid, the Apple menu's Sleep or an empty battery.
 */
@Component
public class CaffeinateSleepBlocker implements SleepBlocker {

  private static final Logger log = LoggerFactory.getLogger(CaffeinateSleepBlocker.class);

  private final KeepAwakeSettings settings;
  private Process process;

  /**
   * @param settings where the tool is
   */
  public CaffeinateSleepBlocker(KeepAwakeSettings settings) {
    this.settings = settings;
  }

  /** {@inheritDoc} */
  @Override
  public boolean supported() {
    return Files.isExecutable(Path.of(settings.command()));
  }

  /** {@inheritDoc} */
  @Override
  public synchronized boolean hold() {
    if (process != null && process.isAlive()) {
      return true;
    }
    try {
      process =
          new ProcessBuilder(
                  settings.command(), "-i", "-w", Long.toString(ProcessHandle.current().pid()))
              .redirectOutput(ProcessBuilder.Redirect.DISCARD)
              .redirectError(ProcessBuilder.Redirect.DISCARD)
              .start();
      log.info("Keeping this computer awake while the autopilot is on (lid open)");
      return true;
    } catch (IOException e) {
      process = null;
      log.warn("Could not keep this computer awake: {}", e.getMessage());
      return false;
    }
  }

  /** {@inheritDoc} */
  @Override
  @PreDestroy
  public synchronized void release() {
    if (process != null) {
      process.destroy();
      process = null;
      log.info("This computer may sleep again");
    }
  }
}
