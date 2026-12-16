# ADR-0068: Designated exchange execution owner

Status: Proposed (owner approved design; implementation pending review)

Configure `tradepilot.trading.exchange-owner-id` with the UUID of the designated account (environment variable `TRADEPILOT_TRADING_EXCHANGE_OWNER_ID`). Unset denies new exchange placements and emergency exchange actions; personal pause remains available. Existing paper settings are unchanged. Only the designated owner's saved key is selected, independent of trading mode. Existing environment credential fallback remains; the operator must ensure it belongs to the same exchange account. Do not change the designated owner or credentials while exposure exists. Verify existing exposure and configuration offline before deploying. No database migration is required; V37 was reserved but not used.

Alternatives: current mode as authority loses ownership on switching to paper; full per-account gateways require a larger redesign. Neither is selected. This PR is a first authorization layer, not proof of complete isolation: existing reconciliation, key mutation and shared controls require review, and emergency closure verification is separate. No live operations authorized.

Follow-up: manager and reconciliation are scoped to the configured UUID, including manual closes. Reconciliation remains active in paper mode for existing exposure. Legacy foreign trades require operator reconciliation before rollout. Module tests passed locally, integration validation pending.

The wallet endpoint requires the designated UUID even in paper mode. Ignore stale non-owner exchange modes when sizing. Reject owner key changes during active exchange mode or locally recorded live trades. Unreadable saved credentials block signing. Environment fallback remains for absent keys. This check cannot detect untracked venue exposure or serialize separate server instances.

New exchange placements require successful reconciliation on this instance. Startup, failed reads, an incomplete pass, foreign live records or orphan orders prevent new entries. This does not authorize auto-closing or reassigning legacy exposure. Verify venue state independently before deployment.
