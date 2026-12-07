# ADR-0014: Autonomous trading (autopilot) behind a discipline layer the user cannot override in the moment

**Status:** Accepted (product direction, 2026-12-07; first built in Phase 2 on the Delta testnet)

## Context
The original plan (BRD/TDD v1.0) was **human-in-the-loop**: the AI proposes a trade, the user approves
each one, then the order is placed. Naveen changed the product goal on 2026-12-07:

- Most retail traders lose money through emotion: revenge trades after a loss, random entries with no
  plan, bigger size to "win it back", and trading into news they did not see. Naveen blew an account
  this way.
- A human approving every trade keeps the human, and so the emotion, in the loop. It also misses
  setups while the user is away.
- The product should therefore **take and manage trades by itself** (entry, stop, partial exits,
  trailing stop, close) from candles, funding, open interest, news and sentiment, and should make
  undisciplined behaviour impossible rather than merely discouraged.

Every feature already planned stays: explained signals, the signal tracker, risk engine, journal,
reconciliation, Telegram, AWS deployment and Zerodha later. What changes is who presses the button
and what stops a bad day from becoming a blown account.

No system can promise a profit every day. The honest promise is **discipline**: consistent rules,
fixed risk, no emotion, and a hard stop on bad days. Product copy must say that, not "daily profit".

## Decision

1. **Autopilot is the default way to trade; approval is optional.** Each account has a trading mode:
   `OFF`, `SIGNALS_ONLY` (alerts, no orders), `APPROVE_EACH` (the old flow, optional) and `AUTOPILOT`.
   Phase 2 builds `SIGNALS_ONLY` and `AUTOPILOT`; `APPROVE_EACH` arrives with Telegram in Phase 4.

2. **The AI judges; code decides numbers; the discipline layer decides whether.** Claude classifies
   the setup (direction, setup type, conviction, invalidation, reasoning) as schema-validated JSON.
   Code computes entry, stop, targets and size (fixed-fractional risk from the stop distance). The
   discipline layer can veto any trade. The AI can never set size, widen a stop or add to a loser.

3. **A discipline layer that cannot be overridden in the moment** (module `risk`, sub-package
   `discipline`). It runs before every order, manual orders included:
   - daily loss limit; when hit, nothing new opens (open trades keep their exchange stops and stay
     managed) and trading is **locked until the next daily reset** (00:00 in the user's time zone);
   - maximum trades per day and maximum open positions;
   - cooldown after consecutive losses (default: 2 losses, then 60 minutes);
   - **no size increase after a loss** (next risk ≤ previous risk until a winning day);
   - fixed risk per trade cap and leverage cap;
   - **event blackout**: no new entries from 30 minutes before to 30 minutes after a high-impact
     event (manual calendar in Phase 2, automatic feed in Phase 3);
   - **stale or broken data stops new trades** (price older than 30 s, feed down, AI outage);
   - **kill switch**: cancel all open orders and flatten positions, for the user and platform-wide.
   - *Not overridable in the moment:* tightening a limit applies immediately; **loosening one, or
     resuming after a lockout or kill switch, only takes effect at the next daily reset.** There is
     no "just this once" button. Every veto is stored with its reason.

4. **Every trade is protected on the exchange.** Entries are bracket orders (stop-loss on the
   exchange, so a backend crash still leaves a stop). The trade manager then moves the stop only in
   the trade's favour: partial exit at T1 and stop to break-even, ATR trailing stop after that, a
   time stop if the trade goes nowhere, and an early exit if the AI reports the setup invalidated.

5. **Proof before real money (go-live gate).** Order of trust: backtest (Phase 3) → paper
   auto-trading on the Delta testnet (Phase 2 onwards) → live with reduced size (Phase 6) → normal
   size. Live trading is a separate switch (`tradepilot.trading.live-enabled`, off by default) and
   is allowed only after a strategy version passes the gate: at least 4 weeks and 50 trades on
   testnet, positive expectancy after fees, maximum drawdown within the configured limit, zero
   discipline-rule violations and zero unresolved reconciliation mismatches. Any change to the
   strategy creates a new version that starts the ladder again.

6. **Roadmap re-sequenced** (HLD "Phase roadmap"): Phase 2 becomes *signals and paper autopilot on
   the testnet* (2a signals, 2b discipline engine, 2c autopilot execution and trade management),
   then 3 news, sentiment and backtesting, 4 users, alerts and approval mode, 5 journal, reports and
   go-live gate, 6 AWS deployment and live trading.

## Alternatives considered
- *Keep approve-every-trade as the only mode (original design).* Safest for the exchange account,
  but it keeps the emotional decision with the human, misses setups while the user is away and is
  what most AI trading tools already offer. Kept as an optional mode, not the default.
- *Fully autonomous AI with no hard limits, or the AI choosing size.* Most "AI bot" products work
  like this. A language model can be confidently wrong, and size chosen by a model is the fastest
  way to blow an account. Rejected: the AI never touches size, stops only tighten, and limits are
  code.
- *Pure rule-based bot with no AI.* Fully deterministic and cheap to backtest, but cannot read news,
  sentiment or unusual context, which is what Naveen wants the system to see that a human misses.
  The deterministic parts (levels, sizing, discipline, trade management) are still pure code, so a
  rule-based baseline exists for comparison in backtests.
- *Discipline settings editable at any time.* Simple, but a user on tilt raises the daily limit and
  keeps trading, which is the failure this product exists to prevent. Rejected in favour of
  "tighten now, loosen tomorrow".
- *Backtest before any paper trading.* Usual order for rule-based systems, but backtesting an
  LLM-driven strategy over history costs one AI call per candle and is biased (the model may know
  what happened). Paper trading on the testnet costs no real money and is an honest forward test, so
  it starts first; the backtester (Phase 3) replays the deterministic parts and recorded AI
  decisions, and gates every later strategy version.
- *Simulated "paper broker" inside the app instead of the testnet.* Needed for backtests (Phase 3),
  but the testnet exercises the real order path, rejections and fills, so live trading later uses
  code that has already run against an exchange.

## Consequences
- New modules: `context` (funding, open interest, news, sentiment, event calendar; Phase 2-3) and
  `backtest` (Phase 3). `risk` gains the `discipline` package; `execution` gains the trade manager.
- New tables (planned): `discipline_profile`, `discipline_event`, `pending_setting_change`,
  `economic_event`, `managed_trade`, `news_item`, `strategy_version`, `backtest_run`.
- New web pages: **Autopilot** (status, discipline meters, kill switch, decision feed, managed
  trades); Settings gains a **Discipline** tab (shows pending loosening changes and when they apply).
  AI Insights shows skipped decisions and why, not only taken ones.
- The web UI and Telegram show the testnet/live state at all times; the kill switch is one click
  plus one confirmation, from both.
- Every decision (taken, skipped, vetoed, exited) is auditable, which is also what the journal,
  reports and go-live gate are computed from.
- Marketing and UI copy promise discipline and transparency, never daily profit.
