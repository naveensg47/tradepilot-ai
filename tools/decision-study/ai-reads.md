# Measure judge activity

ClaudeSetupJudge emits an AI_READ_V1 summary at INFO when a judgment returns, including disabled or budget-refused reads. Each event has a unique invocation ID, symbol, frame, candle-open epoch second, own-read or setup route, strong and standard attempt statuses, individual durations and final outcome. Durations use a monotonic clock. The new event excludes prompts, verdict content, order details, failure text and account credentials. Keep application logs local because other events may include private data.

Run the following locally with a bounded interval of logs from one deployment and one mode. Avoid mixing paper and exchange sessions.

```sh
python3 tools/decision-study/ai_reads.py < /private/path/interval.log
python3 -B tools/decision-study/test_ai_reads.py
```

- adapter_attempts counts calls into the Claude adapter, including preparation failures. SDK transport retries and provider-internal retries are invisible.
- fallbacks counts judgments using both tiers. A strong failure followed by budget refusal is a single attempt.
- extra_same_candle_decisions counts additional attempted judgments for the same instrument, candle size, open time and route. Repeated copies of the same invocation ID are excluded. New evidence or a changed prompt may justify another call.
- p95_elapsed_ms measures the full judgment for attempted reads, including any fallback. Budget refusals with no call are excluded. No attempted data gives null.
- Empty groups mean no usable events. Review malformed lines, process restarts, log rotation and time range before drawing conclusions. A missing event cannot establish an absent attempt.

There is no deduplication in the trading path. No budget, cadence, key moment, prompt, fallback or trade admission rule changes. The read-only analysis_run study remains useful for historical cohorts that lack these events.

### Where judge time went

Within each symbol, frame and route, timing partitions attempted decisions by candle multiplicity and single versus fallback path. Compare elapsed_ms, adapter_ms and judged counts across buckets. Every attempted decision appears once. Repeated groups include the first decision. They can reflect changed inputs. Summed time can overlap across concurrent decisions and cannot estimate savings. The residual is elapsed less adapter time, floored at zero per decision. Check inconsistent_clocks for rounding or timing discrepancies before interpreting it. No production trace was supplied for this study.
