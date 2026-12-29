# Learning note: trading moods

**The idea in one line:** a preset is a shortcut for settings, not a new kind of setting.

- **Derive, don't store.** The current mood is the answer to "do the limits match one?". With no
  stored copy, a manual edit can never leave a wrong label behind.
- **One door for changes.** The mood calls the same service as the form, so "tighten now, loosen
  tomorrow" holds without writing it twice.
- **Test that a preview tells the truth.** `TradingMoodTest.savingDoesExactlyWhatThePreviewSaid`
  previews, saves, and compares, for every mood.
- **Show the effect, not the input.** 30% to 3% looks like a tenth of the size, yet a trade stays the
  same. The page shows what a trade risks and explains the limit beside it.

**Explore:** `TradingMood`, `TradingMoodController`, then `TradingMoodPicker.tsx`. Change a number in
the enum and see which tests notice. Decision: [ADR-0132](../adr/0132-trading-moods.md).
