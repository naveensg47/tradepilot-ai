# ADR-0085: Strategy adoption record, and research cannot trade

**Status:** Accepted (2026-12-17; roadmap item R14, scoped from the requirement document's short
description because the Phase 6 file it cites is not available). The question of who may promote
a strategy is open on Naveen's decision card; this ADR implements the recommended option, "keep
auto-switch, record every switch".

## Context
R14, "Authorized strategy experiments": "Version experiments and promotion authority; shadow
adapters cannot execute. Acceptance: shadow zero exchange calls; immutable experiment and approval
record."

At master after #146:
- Strategies are adopted by the trader in the app, or by the daily strategy health check, which
  replaces a weakening or broken strategy when `TRADEPILOT_STRATEGY_AUTO_ADAPT` is true (the
  default; ADR-0067). `adopted_strategy` keeps what is in use now and when it was retired. It does
  not say who made a change or why.
- Searches already carry their research rules version (`research-v2`, R12).
- Research, backtests and replays never place orders, but nothing pinned that.

## Decision
1. **Append-only adoption record (Flyway V45, `strategy_adoption_record`).** Every adoption and
   every retirement writes one line in the same transaction. A line holds the action (ADOPTED or
   RETIRED), the actor (TRADER or HEALTH_CHECK), the adoption, instrument and style, the search,
   candidate and playbook, the research rules version, a plain reason and the time. A database
   trigger refuses UPDATE and DELETE on the table.
2. **The health check states its reason.** For example: "Daily health check: the strategy in use
   was broken and this one passed every check: …".
3. **Read it.** `GET /api/v1/adopted-strategies/record?limit=50` returns the signed-in account's
   lines, newest first.
4. **Promotion authority stays as configured.** The health check adopts by itself only while
   `TRADEPILOT_STRATEGY_AUTO_ADAPT` is true. Set it to false and the check only suggests. Naveen's
   answer on the card decides whether that default changes.
5. **Research cannot trade (test).** `ResearchCannotTradeTest` scans every class of the backtest
   module. None may hold the exchange gateway, directly or through a collaborator it is built
   with. The one exception is the instrument catalog, and a second test checks that it only reads
   contract details.

## Alternatives considered
- **Shadow strategies tracked live.** Naveen skipped shadow mode on 2026-12-14. It is offered
  again on the card.
- **Version every experiment in its own table.** Searches already store their request, result
  and rules version. The record links to them instead of copying them.

## Consequences
- Every change of strategy can be explained afterwards, including the automatic ones.
- Rollback: revert the code. V45 can stay, because it is only appended to.

## Amendment 1 (2026-12-17): the trader's manual pick overrides the AI's switching

Naveen answered the promotion-authority question: "AI can analyse the current market and can
adapt the strategy, and the user can override it manually also." So:

- The daily health check keeps adapting by itself (replace a weakening or broken strategy, or stop
  a broken one) for strategies it or nobody in particular adopted.
- A strategy whose ADOPTED line names the **trader** is never replaced or stopped by the health
  check. It still runs the focused search and records **SUGGESTED** with plain words ("You picked
  this strategy yourself, so it was not switched…" / "…keeps running although it looks broken.
  Stop it in the app if you agree."). The trader adopts the suggestion or stops it by hand.
- Once the health check adopts a replacement, that replacement is the AI's again; adopting by hand
  makes it the trader's.
- Adoptions made before the record existed have no ADOPTED line and are treated as the AI's, as
  before.

Code: `AdoptionRecordRepository.adoptedBy`, `AdoptionService.chosenByTrader`, a guard at the top
of `StrategyHealthService.adapt`. No migration.
