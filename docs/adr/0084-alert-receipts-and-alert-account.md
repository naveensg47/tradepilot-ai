# ADR-0084: Stored alert receipts and one alert account

**Status:** Accepted (2026-12-17; roadmap item R13, scoped from the requirement document's short
description because the Phase 6 file it cites is not available)

## Context
R13, "Notifications and settings surfaces": "Recover delivery receipts; preserve existing photo
fallback; scope commands and credential status. Acceptance: fake channel retry, photo refusal, no
cross-account receipt or secret."

At master after #144:
- The alert poller keeps delivery receipts (IR-07) and try counts **in memory**. A restart while
  an alert is being retried forgets which part already went out, so the chart can be sent twice,
  and the try count starts again at zero.
- Telegram alerts go to one chat: the trader's, set in `.env`. But **any** signed-in account could
  switch those alerts off or send a test message to that phone (`PUT /api/v1/alerts/settings`,
  `POST /api/v1/alerts/test`).
- Phone commands already obey only the trader's own private chat (ADR-0051). The settings page
  showed one "configured" flag, so the trader could not tell which part was missing.

## Decision
1. **Stored receipts (Flyway V44, `alert_delivery_receipt`).** For each feed row being retried,
   the table keeps the parts Telegram acknowledged (`PHOTO`, `TEXT`) and the failed tries. The
   row is deleted once the alert is delivered or given up. It holds no message text, chat id or
   token. The key is the feed source and row id, which name one event, so it cannot mix up two
   accounts' receipts. After a restart, a retry sends only the missing part, and the try limit
   (`tradepilot.alerts.max-attempts`) still holds.
2. **Photo fallback kept.** `AlertService` is unchanged. A refused photo still falls back to text,
   and the receipt only records what was acknowledged.
3. **One alert account.** The account that phone commands act on (`CommandAccount`: the exchange
   owner, or the only account) is the one whose phone gets the alerts. Only that account may
   change the alert switches or send a test. Any other account gets 403 with a plain reason. When
   no account is clear (several accounts and no owner set), nobody may change them: the request
   fails closed. Every signed-in account can still read the switches.
4. **Credential status, never credentials.** `GET /api/v1/alerts/settings` adds `canChange` and
   `setup` (`botTokenSet`, `chatIdSet`, `commandsOn`) as yes or no only.

## Alternatives considered
- **Per-account alert chats.** This is the multi-account future (S00-N03). It needs a chat per
  account and its own set-up screen. Deferred, because only one trader uses the app today.
- **Keep receipts in memory and accept a duplicate chart after a restart.** That was the IR-07
  limitation; R13 asks to remove it.

## Consequences
- An account that is not the alert account sees the alert settings read-only.
- Rollback: revert the code. V44 can stay, because the table is only written while an alert is
  being retried.
