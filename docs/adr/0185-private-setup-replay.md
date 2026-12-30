# 0185 — Preserve the request sent by the setup judge

Proposed for G0 on master 78b664e8. Extends ADR 0140. V84 adds a private child of ai_read_facts.

## Scope

A SetupRequest preserves the market facts. Rebuilding it with today's templates, schema or model settings can change the question. For future stored decisions, keep the SDK request body as UTF-8 JSON text inside a versioned envelope. This covers regular pipeline reads, confirmation reads and adopted strategy reads that ask the setup judge. Exclude ad hoc analysis with no saved decision, unrelated AI tasks, disabled calls and code-only answers. No backfill.

## Capture

Each InvocationPrompt retains its already assembled parameters until the judgment ends. Record the attempted routes in order, start times, requested models, response models where available, and whether the final answer was usable. Store system and user text including the original lessons, output schema, effort, token limit, cache directives and provider fallback policy as sent. Capture the endpoint, API version and beta flags. No extra rendering, market queries or inference. No change to selection, order submission, retry or budget policy. Transport retries of the same request are not separate reads.

Serialize after budget settlement. Save once after attaching the original facts. A failure leaves a gap and does not replace the judgment. This adds serialization and an insert to the recording path. V84 uses TEXT so JSON normalization cannot change the payload. The SHA-256 digest detects accidental damage, not malicious changes by a database writer. Rows follow their facts on deletion. No API reader or public grant. Existing database operators must protect these records and backups like the private facts, including review text. Disable bind-value tracing. Storage grows with reads and can contain two full requests on fallback.

## Verification and limits

The loopback SDK test checks the actual request bytes, API version, path and beta flags. Treat a change in these as a capture format review before an SDK upgrade. The [offline verifier](../../tools/read-replay/README.md) validates the checksum and decision linkage and recovers the original bytes without reserializing JSON. Only inference inputs are preserved. Credentials, transport headers, provider internals, cache state and model weights are outside scope. Reproduction of the question cannot guarantee identical answers.

Use the exact historical brief to locate rendered closed-trade reviews, repeated patterns and daily lessons. Their presence documents what was visible at request time. No lookup against current reviews or claim about individual source row IDs. Ambiguous boundaries need separate review before any lesson experiment. No G1 or G4 study, selection of moments, paid runner or live change is authorized by this decision.
