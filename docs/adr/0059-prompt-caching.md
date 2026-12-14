# ADR-0059: Cache the AI's fixed instructions for an hour

**Status:** Accepted (2026-12-14; follows ADR-0025 cost guard and ADR-0045 stronger model)

## Context
Every 15-minute read sends Claude the same system prompt (about 2,300 tokens of fixed rules and
output format) followed by the fresh market picture. At roughly 100 reads a day on
claude-opus-5-5 ($4 per million input tokens), the repeated instructions alone cost about $0.9 a
day, close to a fifth of the $5 daily cap (ADR-0025). Money spent re-sending the same text is
money not spent on extra reads, and the budget ran out early on 2026-12-14.

Anthropic's prompt caching stores a prompt prefix: a cache read costs 5% of the input price, a
write costs 1.25x (five-minute lifetime) or 2x (one-hour lifetime), and each read restarts the
lifetime. The prefix must be byte-identical and at least 512 tokens on this model.

## Decision
1. **Cache the system prompt on the usual model.** `ClaudeSetupJudge` sends the system prompt as a
   text block with `cache_control` (ephemeral, one hour) when
   `tradepilot.analysis.ai.cache.enabled` is true. The market picture stays in the user message,
   after the cached part, so it never breaks the cache.
2. **One-hour lifetime.** Reads come every 15 minutes, longer than the five-minute lifetime, so a
   five-minute cache would be rewritten (at 1.25x) on almost every read and save nothing. With one
   hour, each read refreshes it and only the first read of a quiet spell pays the 2x write.
3. **Not on the stronger model.** The stronger model (ADR-0045) runs a few times a day; caches are
   per model, so its writes (2x) would rarely be read back. It keeps sending the prompt uncached.
4. **The budget counts cache tokens honestly.** The answer reports uncached, cache-write and
   cache-read input tokens separately. `PromptCacheSettings.inputEquivalent` turns them into
   input-token equivalents (writes x2 or x1.25, reads x `read-multiple`, rounded up) and that number
   goes into `analysis_run.ai_input_tokens`, so `DailyAiBudget` keeps pricing spend with the
   existing input price and no schema change. The log line shows all three counts.

## Alternatives considered
- **Five-minute cache:** cheaper writes, but it expires between 15-minute reads, so it would cost
  more than no cache.
- **A keep-alive call every few minutes:** keeps a five-minute cache warm but adds calls and code
  for less saving than the one-hour lifetime.
- **New columns for cache tokens (a Flyway migration):** more detail in the database, but the
  budget only needs the priced total; the detail is in the logs.
- **Caching the stronger model too:** rare calls mean mostly 2x writes, a loss.
- **Automatic top-level caching:** would also try to cache the changing market picture; an
  explicit breakpoint on the system prompt is precise.

## Consequences
- About 95% less spent on the fixed instructions (roughly $0.85 a day at 100 reads), which leaves
  room for more reads within the same $5 cap.
- Any change to the system prompt text (or a timestamp put into it) silently stops cache hits;
  the log's `cacheRead=0` on back-to-back reads shows it.
- Switch it off with `tradepilot.analysis.ai.cache.enabled: false`.
  If the model changes, update `read-multiple` with its cache-read price.
