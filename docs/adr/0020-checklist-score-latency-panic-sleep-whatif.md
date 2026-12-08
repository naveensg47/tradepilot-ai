# ADR-0020: Checklist score, latency watchdog, panic button, sleep mode and weekly "what if" report

**Status:** Accepted (product direction, 2026-12-07; builds on ADR-0014, ADR-0015 and ADR-0016)

## Context
Phase 2a is built: each candle close produces a stored decision with regime, indicators,
funding, open interest, Claude's verdict and conviction (1-5), and code-computed levels and size
(ADR-0016, ADR-0019). On 2026-12-07 Naveen approved five more features:

1. **Pre-trade checklist score:** a 0-100 score for each signal, with plain ✓/✗ reasons
   ("trend ✓, volume ✓, news ✗").
2. **Sleep mode:** tighter limits while the user is away, and phone alerts for anything unusual.
3. **Panic button:** one tap on the phone closes everything and stops the autopilot.
4. **Weekly "what if" report:** what following every signal, only high-score signals, or none would
   have returned.
5. **Latency watchdog:** pause new entries if price data falls more than one second behind.

Phase 2b (discipline layer and kill switch) starts next, so the parts that land in 2b are specified
here in enough detail to build from.

## Decision

### 1. Checklist score: Phase 2b, computed by code (`signal.checklist`)
- Every decision that has a plan (levels were computed) gets a checklist. Each item is **pass**,
  **fail** or **n/a**, and has a fixed weight:

  | Item | Passes when | Weight |
  |---|---|---|
  | Trend | Direction agrees with the regime (or regime is RANGING) | 20 |
  | Reward-to-risk | R:R ≥ 2.0 (1.5-2.0 counts half) | 15 |
  | AI conviction | Conviction ≥ 4 of 5 | 15 |
  | Volume | Signal candle volume ≥ its 20-candle average | 10 |
  | Momentum room | Long: RSI(14) < 70; short: RSI(14) > 30 | 10 |
  | Funding | Not crowded on our side: \|funding\| < 0.03% per 8 h, or funding pays our side | 10 |
  | Open interest | OI rose over the last 4 candles together with price in the trade's direction | 10 |
  | Event clear | No high-impact event within the next 2 hours | 10 |
  | News | Sentiment not against the trade (Phase 3; **n/a** until then) | 10 |

- **Score = weight passed ÷ weight applicable × 100**, rounded down. An n/a item drops out of
  both sums, so adding news later does not shift old scores.
- New discipline rule **minimum checklist score**, default **60**. Raising it is a tightening
  (immediate); lowering it is a loosening (next daily reset).
- The score is shown as one line: `Score 78 · trend ✓ R:R ✓ AI ✓ volume ✓ RSI ✓ funding ✓ OI ✗
  event ✓ news n/a`. The items, weights and threshold belong to the strategy version, so changing
  them restarts the proof ladder (ADR-0014).
- Stored on `signal` (`checklist_score`, `checklist` JSONB) and on skipped decisions that had a
  plan, so the what-if report can use them.

### 2. Latency watchdog: Phase 2b (`marketdata.health`, enforced by `risk.discipline`)
- **Feed lag** per symbol = receive time − Delta's ticker timestamp. The host clock must be
  NTP-synced (chrony locally, Amazon Time Sync on AWS). A lag below −500 ms means the clock is
  wrong, and that counts as unhealthy.
- **Trips** (state `PAUSED`, reason `LATENCY`, no new entries) when any of these holds:
  - the 95th percentile of lag over the last 10 s is above **1,000 ms**;
  - an instrument with an open trade or a pending decision has had **no tick for 5 s**;
  - **3 order acknowledgements in an hour** took longer than **3 s**.
- **Recovers by itself** after 30 s healthy. This is system health, not a user loosening, so it does
  not wait for the reset.
- Open trades keep their exchange-side stops. The trade manager keeps running and reads the
  mark price over REST while the stream is unhealthy.
- **Decision freshness:** an entry is not sent if more than 60 s have passed since the candle
  closed by the time the discipline checks run.
- The 30 s "stale" display rule from Phase 1 stays for the UI. The 1 s rule applies only to
  entries. A Micrometer timer `tradepilot.feed.lag` and the lag value on the Autopilot page make
  it visible.

### 3. Panic button: kill switch in Phase 2b, phone-first in Phase 4
- **Phase 2b:** `POST /api/v1/autopilot/kill` (web, top bar) cancels open orders, closes positions
  with reduce-only market orders, sets `KILLED` until the next daily reset, and returns a summary
  of what was cancelled and closed, plus any failure. It is idempotent: pressing it twice is safe.
- **Phase 4:**
  - **Telegram:** a `/panic` command from the linked chat answers with an inline
    "Yes, close everything" button, valid for 60 s. Only the linked Telegram user id is accepted.
  - **Phone web:** a phone-first `/panic` page with one large button and the current exposure,
    installable to the home screen as a PWA. It needs a signed-in session.
  - Both call the same endpoint and confirm with the same summary.

### 4. Sleep mode: Phase 4 (needs Telegram)
- Started from a schedule (default 23:30-07:00 IST) or with "I'm away until …". The end time is
  fixed when sleep mode starts.
- **Overlay of tighter limits** for its duration: risk per trade halved, at most 1 open position,
  minimum checklist score +15 (default 75), no new entries in the first hour after a cooldown.
  Entering is immediate. **Ending early is a loosening**, so the overlay stays until its planned
  end, which was committed in a calm moment, not in the moment.
- **Telegram alerts for unusual events only:** a move larger than 3 ATR within one candle, a
  lockout, cooldown or kill, a stuck order (entry not acknowledged within 2 min, or rejected), a
  reconciliation mismatch, latency pause over 5 min, and any position found without a stop (the
  most severe). Everything else waits for the morning summary.

### 5. Weekly "what if" report: Phase 3 (Telegram delivery from Phase 4)
- Every Sunday at 20:00 IST, `backtest` replays the week's **recorded decisions that had a plan**
  (taken, skipped for score or R:R, vetoed) through the simulated broker and the same trade
  manager, with fees and funding. No AI calls are made, because the decisions are already stored.
- **Scenarios:** *actual* (what the autopilot did), *every signal*, *high score only* (≥ 75),
  *none*, plus a sweep of minimum scores 50/60/70/80.
- For each scenario: P&L, number of trades, win rate, expectancy, maximum drawdown and an equity
  curve. AI NO_TRADE decisions have no levels and cannot be replayed; the report says how many
  there were.
- Like the debrief, any finding is a **proposal** ("a minimum score of 70 would have done better
  for 6 of the last 8 weeks"). It changes nothing until a new strategy version passes the ladder.
- Stored in `what_if_report`.

## Alternatives considered
- *Let the AI produce the 0-100 score:* simpler, but not repeatable, not backtestable and it
  would double-count conviction. Code scores; AI conviction is one item.
- *Score with learned weights (logistic regression on outcomes):* better in theory, but needs
  hundreds of trades to avoid overfitting. Fixed weights first; the what-if sweep shows if they
  need to change.
- *Latency threshold of 30 s (the old stale rule) or 250 ms:* 30 s is far too slow to trust a
  price for an entry, and 250 ms would trip on normal internet jitter between Delta and a home
  connection. One second fits 15-minute and 1-hour candles.
- *Panic button as a separate mobile app:* a native app costs a build pipeline and store
  accounts. A Telegram command and a PWA page reach the phone at no cost.
- *Sleep mode that only mutes alerts:* this misses the point that a person asleep cannot react, so
  risk must shrink too.
- *Sleep mode that can be ended at any time:* this would be a back door around the discipline
  layer. Rejected.
- *What-if in Phase 5 with reports:* it needs only the simulated broker (Phase 3) and the
  decisions already stored since 2a. Building it in Phase 3 gives tuning feedback months earlier.

## Consequences
- **Phase 2b scope grows:** checklist score and minimum-score rule, latency watchdog and decision
  freshness, kill switch summary. AI Insights and the decision feed show the score line.
- New tables and columns: `signal.checklist_score`, `signal.checklist`, `what_if_report`,
  `sleep_session`; `discipline_profile.min_checklist_score`; `discipline_event` gains the reasons
  `LATENCY` and `SLEEP`.
- The host needs a synchronised clock; `docs/setup` will say how to check it on Windows and macOS.
- New UI: score line on AI Insights and Autopilot, feed lag on Autopilot, Sleep mode in
  Settings › Discipline (Phase 4), a phone `/panic` page (Phase 4) and a What if tab on
  Strategies & Backtest (Phase 3).
