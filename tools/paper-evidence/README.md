# Paper exit comparison

Freeze the rule before viewing outcomes. Use only allowed PAPER decisions for one account. Baseline is the signal tracker's recorded result in R. Test whether two progressively worse five-minute closes against entry, the second at least half a risk unit adverse, justify a hypothetical exit at the next open. Use the first two complete bars strictly after activation. Require the activation bar and following two bars to stay inside the original stop and first target. Do not change a trade already closed by the proposed exit. Never assume a fill through a gap across either boundary.

Use the same operator-specified round-trip point cost on both arms for each symbol. Report matched mean R and closed-trade drawdown in R, including losses avoided and winners cut. Keep the rule offline. An independent forward sample must show positive net expectancy, an improvement over baseline and no worse drawdown under normal and stressed costs before considering any new review. No automatic promotion.

## Running a private report

Use PostgreSQL client settings for an authorized local TradePilot snapshot with read-only permissions. Set PAPER_ACCOUNT to the owner UUID, PAPER_START to a fixed ISO UTC timestamp, PAPER_SYMBOL to one instrument and PAPER_COST to the nonnegative decimal cost in points. No credentials go into these scripts. Use a private terminal.

Run `sh tools/paper-evidence/watch.sh` once or append `watch` for foreground reporting every five minutes until interrupted. Each poll uses a repeatable-read, read-only transaction and the same cutoff for normal then 1.5x costs. The snapshots overlap. Never add them together. No background service is installed. A SQL failure stops the loop.

The report includes only activated signals checked by the activation time. Count each signal once. Open or not yet closed at cutoff is pending. Missing required bars exclude the pair. An already closed baseline or a boundary touch retains the baseline outcome. The activation candle is a conservative veto because its intrabar ordering is unknown. The following two complete candles supply the closes. Assume an idealized next-open fill without latency. The candidate is scored only after its baseline resolves. Drawdown uses cumulative unweighted R in each arm's exit order with signal ID breaking ties. This is a closed-trade diagnostic, not account equity. Costs are a sensitivity assumption. The ADR 0067 simulator remains necessary for realistic execution validation.

Run `sh tools/paper-evidence/test.sh` on an isolated disposable PostgreSQL cluster. No historical account evidence was available during development. This experiment never submits trades or changes risk settings.

## Optional forward review checks

Before collecting a new forward sample, record the hypothesis, start time, cost assumptions and minimum counts. To opt in, set both PAPER_MIN_PAIRS (resolved comparisons) and PAPER_MIN_EXITS (actual changes) to precommitted positive integers. Omitting both preserves the original report. These counts are operator choices, not estimates of statistical power.

Each row now reports the first reason to hold the experiment. Resolve missing data or pending trades before evaluating sample size. Zero costs are diagnostic only. Candidate mean net R must be positive and higher than baseline at six decimal places. Maximum drawdown must be no worse using unrounded values. The test fixture includes a case where earlier closes cluster losses and increase drawdown despite better mean R.

Require REVIEW_ONLY on **both** normal and stressed rows before requesting an independent forward review. It does not authorize adoption. Confirm sample independence, execution realism, unchanged account settings and the ADR 0067 replay separately. Neither the watcher nor this report changes a strategy or submits an order.
