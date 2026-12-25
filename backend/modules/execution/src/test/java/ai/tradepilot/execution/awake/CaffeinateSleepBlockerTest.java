package ai.tradepilot.execution.awake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Runs {@link CaffeinateSleepBlocker} against a stand-in script, so no real Mac is held awake. */
@DisabledOnOs(OS.WINDOWS)
class CaffeinateSleepBlockerTest {

  @TempDir private Path dir;

  @Test
  void startsOneProcessTiedToThisAppAndEndsIt() throws Exception {
    Path args = dir.resolve("args");
    Path tool = dir.resolve("caffeinate");
    Files.writeString(tool, "#!/bin/sh\necho \"$@\" >> '" + args + "'\nexec sleep 60\n");
    assertThat(tool.toFile().setExecutable(true)).isTrue();
    CaffeinateSleepBlocker blocker = blocker(tool);

    assertThat(blocker.supported()).isTrue();
    assertThat(blocker.hold()).isTrue();
    assertThat(blocker.hold()).isTrue();
    String expected = "-i -w " + ProcessHandle.current().pid();
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> assertThat(args).exists().hasContent(expected));
    List<ProcessHandle> children = ProcessHandle.current().children().toList();
    assertThat(children).isNotEmpty();

    blocker.release();

    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> children.stream().noneMatch(ProcessHandle::isAlive));
  }

  @Test
  void aComputerWithoutTheToolIsNotSupportedAndNeverFails() {
    CaffeinateSleepBlocker blocker = blocker(dir.resolve("missing"));

    assertThat(blocker.supported()).isFalse();
    assertThat(blocker.hold()).isFalse();
    blocker.release();
  }

  private static CaffeinateSleepBlocker blocker(Path tool) {
    return new CaffeinateSleepBlocker(
        new KeepAwakeSettings(
            true, tool.toString(), Duration.ofSeconds(60), Duration.ofSeconds(90)));
  }
}
