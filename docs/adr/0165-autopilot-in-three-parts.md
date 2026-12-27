# ADR-0165: The Autopilot page in three parts

**Status:** Accepted (2026-12-27; fourth of the five screen changes Naveen picked).

## Context
The page answered three different questions in one column: may it trade now, what did the AI find,
and how is it set up. On a phone it was 19 screens long with real data. The choice between the test
account and real money, the most serious one in the app, sat near the bottom.

## Decision
1. **Three parts with their own address:** Now (`/autopilot`), Ideas (`/autopilot/ideas`) and Setup
   (`/autopilot/setup`). Setup starts with the account and where orders go.
2. **A shared `PageTabs` component**, made of links, so reload, bookmarks and the back button work.
3. **Links go to the right part.** The "Testnet orders" badge on every page opens Setup; "See why on
   Autopilot" opens Ideas.
4. **Now says what the top bar says**, so a closed market is not "Ready to trade" here either
   (ADR-0162).
5. **Shorter on a phone:** the four limits two by two, and ten signals with "Show all".

## Alternatives considered
- **Folding cards.** Everything stays on one page, but the reader must still scroll past all of it,
  and a folded real-money switch is easier to miss than one with its own address.
- **Tabs kept in memory only.** Less code, but a reload would always land on Now.

## Consequences
- A new card belongs to the part whose question it answers; ask that before adding one.
- `/autopilot` still opens the status, so old links keep working.
