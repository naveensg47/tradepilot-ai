# ADR-0070 Session identity

Proposed. Keep refresh tokens in sessionStorage per tab. Existing localStorage sessions require sign-in again. Replace the query client and remount protected UI at identity boundaries. Ignore late refreshes and prevent retries under a new identity. V39 unused.
