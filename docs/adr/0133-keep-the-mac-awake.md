# ADR-0133: Keep the Mac awake while the autopilot is on, and say when it slept

**Status:** Accepted (2026-12-25; idea 3 of that day's product ideas, agreed by Naveen)

## Context
The app runs on Naveen's MacBook, so a sleeping Mac is a stopped autopilot. On 23 December it slept
from 9:30 AM to 4:24 PM with a Bitcoin trade open, guarded only by its orders on Delta. The Mac's
power log for 23 to 25 December shows two causes: *Idle Sleep* (nobody touched it; for example 2:07 to
7:44 AM on the 25th) and *Clamshell Sleep* (the lid was closed). During a sleep macOS wakes for some
seconds every 15 minutes or so and sleeps again.

## Decision
1. **Hold the Mac awake with Apple's own `caffeinate -i -w <our pid>`** (`execution/awake`). `-i` stops
   idle sleep only, so the screen still turns off. `-w` ends it with the app, even after a crash.
2. **While the autopilot is on**, which is everything but the kill switch: a cooldown or a locked day
   ends by itself and needs a running app. After a kill it is held only while a trade is open or a
   resume is waiting. A database problem changes nothing.
3. **Notice sleep by comparing two clocks.** The wall clock runs on during sleep; Java's
   `System.nanoTime()` stops. The difference is the time asleep, so a slow or paused app is never
   mistaken for sleep. Checked on Naveen's Mac: 35,851 s after starting up, `nanoTime` read 15,888 s.
4. **Telegram message after waking** (alert type "Delta or price problems"): how long, from when to
   when, and what that meant for trades. Sent once the Mac has stayed awake for 90 s, so the short
   wake-ups count as one sleep, and at most once an hour.
5. **The existing "live prices stopped" alert stays** (after 60 s, 5 minutes in sleep mode). Time
   asleep no longer counts towards those limits, so it does not fire at each short wake-up.
6. **Shown on the Autopilot page**: whether the Mac is kept awake, and any sleep in the last day.

Switch: `TRADEPILOT_KEEP_AWAKE_ENABLED=false`. On other systems nothing is held.

## What this cannot do
- **A closed lid still puts the Mac to sleep**, and so do the Apple menu's Sleep and an empty battery.
- **No alert can leave a sleeping Mac.** The message comes after it wakes.
- On battery it now runs until the battery is empty, so the charger matters more.

## Alternatives considered
- **`pmset disablesleep`** also covers a closed lid, but needs an administrator password, changes the
  whole Mac, stays on after a crash, and a closed laptop can overheat in a bag.
- **An outside service that messages when the app goes quiet** (a "dead man's switch"). The only way
  to hear about it during the sleep. Not built: it needs another account. A good next step.
- **Run the app on a small cloud server.** The real cure for sleep, planned as a later phase; costs money.

## Consequences
- The Mac uses more battery, because it no longer sleeps by itself while the app runs.
- The last sleep is kept in memory, so restarting the app forgets it. No migration.
