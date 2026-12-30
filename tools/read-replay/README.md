# G0 · Verify stored setup reads privately

Use a trusted local terminal with authorized read-only PostgreSQL access after V84 is deployed. SQL output contains private prompts. Pipe it directly to the verifier. Do not run the SQL alone, tee the stream, upload records, or use it in public CI.

```sh
cd tools/read-replay
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -f verify.sql | python3 -B verify.py
```

No API key, provider, application or exchange is used. The command emits aggregate counts only. The query checks BTCUSD and XAUTUSD decisions with saved facts and a recorded model or capture. It cannot count missing facts. Earlier rows without a snapshot remain missing. Never infer their original settings.

- **verified** counts intact envelopes. **attempts** includes both lanes on fallback. restore returns the path, inference headers and original POST body bytes in memory. It never sends them.
- **invalid** includes checksum, model, decision linkage, schema or format errors. The verifier exits nonzero for any invalid record or no verified records.
- **no_verdict** means an attempted read without a usable answer. **missing** means there is no capture. Neither belongs in a paired study.
- **lesson_blocks** counts judged reads with recognizable lesson sections. **no_lessons** and **ambiguous_lessons** must stay out of a lesson comparison. The ranges refer to Unicode offsets in the rendered user message, located using the original brief and the headings emitted by TradeLessons and RecentCalls. Treat those ranges as candidates for review. An intact capture alone does not establish that lesson removal is unambiguous.

Run synthetic checks from this directory with `python3 -B -m unittest discover`. The Java SetupReplayTest uses a loopback HTTP server to compare SDK bytes, including Unicode text, on successful and rejected responses. ReplayStorageTest exercises the insert failure path. No study or spending is scheduled.
