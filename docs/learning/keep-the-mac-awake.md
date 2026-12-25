# Learning note: two clocks, and a helper process that cannot outlive you

**The idea in one line:** you cannot notice that you are asleep, but you can notice that you were.

- **Wall clock and monotonic clock.** `Clock.instant()` answers "what time is it?" and jumps over a
  sleep. `System.nanoTime()` answers "how long have I been running?" and, on macOS, stands still during
  one. `SleepMonitor` subtracts one from the other. Use the monotonic clock for durations in code, and
  the wall clock for times you show people.
- **Tie a helper's life to yours.** The app starts `caffeinate` as a child process. `@PreDestroy` stops
  it on a clean exit, but a killed app runs no clean-up code. `-w <pid>` makes the helper watch us.
- **Put the operating system behind an interface.** `SleepBlocker` has one Mac implementation. The rules
  in `KeepAwakeService` are tested with a mock, and the process code with a small stand-in script.

**Explore:** `KeepAwakeService`, `CaffeinateSleepBlocker`, `SleepMonitor`, then `SleepAlert`. With the
app running, `pmset -g assertions | grep caffeinate` in Terminal shows the hold, and
`pmset -g log | grep " Sleep "` shows why the Mac slept. Decision:
[ADR-0133](../adr/0133-keep-the-mac-awake.md).
