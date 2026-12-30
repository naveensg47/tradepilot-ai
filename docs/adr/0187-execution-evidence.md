# 0187 — Observe execution without influencing it

Proposed on 7d0ea2ba. V85. The H audit found that order records could not reconstruct the spread. Historical quotes cannot be backfilled from candles or the testnet alignment shift.

Keep one latest raw quote per subscribed symbol per socket generation, with the venue selected for that connection. Never substitute the separate real-market analysis stream. Bid and ask must come together from one ticker or book message. Trade and mark updates cannot refresh either side. Discard missing timestamps, future data and out-of-order updates. Incomplete or crossed pairs cannot be stored. Accept a quote no older than five seconds by exchange time at local observation, inclusive, matching the slow ticker cadence. This measurement cutoff does not set trading freshness.

Snapshot the existing stream in memory as the application logs SENT, ACCEPTED, FILLED, EXIT_SENT and CLOSED. This is before the existing event insert. SENT precedes the exchange call. ACCEPTED can be immediate or resting. FILLED can be partial. CLOSED may follow reconciliation. None proves an exact matching-engine timestamp. Retain both receive and exchange times. No extra subscriptions, order logic, provider calls or changes to the ticker used by trading.

Only after successful event insertion and transaction commit when applicable, submit a bounded background write. Match trade, symbol, venue, event type and timestamp uniquely. Never overwrite evidence. Missing or ambiguous events, unavailable feed, clock differences, shutdown, queue saturation and storage failures can leave gaps. The recorder deliberately does not retry or delay orders for evidence. The extra memory copy and background database workload are small but not free.

Keep the table private and linked by event ID with cascading deletion. Only aggregate reports for the designated owner and TESTNET belong in the private analysis. No account results in the repository. A quote at observation time describes subsequent market conditions if a fill occurred earlier. It must never be used as a pre-order signal.
