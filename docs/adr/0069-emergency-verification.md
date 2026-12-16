# ADR-0069 Emergency verification

Proposed. Require independent final snapshots of positions and orders. Suppress successes for a category if its snapshot fails or residual exposure remains. A snapshot is point-in-time only. Keep the pause and surface uncertainty without an unbounded retry loop. V38 unused.

After a clean initial result, repeat both reads after 500 ms. A late fill or interrupted verification requires operator attention. This delay is a bounded observation window, not proof of permanent closure. Scheduled reconciliation continues to guard new entries.
