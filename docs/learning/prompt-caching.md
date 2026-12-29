# Prompt caching (ADR-0059)

## What changed
The AI reads the market every 15 minutes. Each read starts with the same fixed instructions
(about 2,300 tokens). Those instructions are now cached by Anthropic for an hour, so after the
first read they cost 5% of the normal price. The $5 daily cap therefore covers more reads.

## How it works
```
system prompt  ──▶ text block + cache_control {ephemeral, ttl 1h}   (each model its own)
user message   ──▶ fresh market picture (never cached, comes after the breakpoint)

answer.usage
  input_tokens                 uncached part (market picture)
  cache_creation_input_tokens  written to the cache (first read, or after an hour idle)
  cache_read_input_tokens      read from the cache (every other read)
        │
        ▼
PromptCacheSettings.inputEquivalent = uncached + write x 2 + read x 0.05  (rounded up)
        │
        ▼
analysis_run.ai_input_tokens  ──▶ DailyAiBudget prices it with the normal input price
```

## Concepts
- **Prefix cache:** the API caches everything up to the `cache_control` mark. Change one byte in
  that prefix and the cache misses, so changing text (times, prices) must come after it.
- **Lifetime (TTL):** five minutes or one hour; each hit restarts it. Pick a lifetime longer than
  the gap between calls, or the cache is always cold.
- **Write premium:** writing costs more than a normal read (2x for one hour), so caching only pays
  when the prefix is read back several times.
- **Per-model caches:** a cache built on one model is not used by another. The stronger model has its
  own cache since ADR-0128, because its calls come in clusters.

## How to explore
- Look at `ClaudeSetupJudge.systemBlock` and `call()` in
  `backend/modules/analysis/.../judge/claude/`.
- Run `ClaudeSetupJudgeTest`; `cacheTokensArePricedAsInputEquivalents` shows the arithmetic.
- In the app log, the "Claude judged ..." line lists the uncached, cache write and cache read
  input tokens. Two reads in a row should show a cache read near 8,000; if it stays 0, something
  in the system prompt is changing between calls.
- Settings: `tradepilot.analysis.ai.cache.*` in `application.yml`.
