# H1–H6 · Trading controls and execution audit

Base 0ac83021. Historical diagnostics and deterministic tests. No paid calls, live configuration updates, external orders, threshold tuning or forward evaluations. This is a software audit, with no profitability or deployment verdict.

## H1 · Controls

The discipline API uses DisciplineSetting keys and ranges. The page starts with pending values where present. DisciplineSettingsService applies tighter changes now and defers loosening until daily reset. LimitPathTest exercises all 13 settings individually through the service, typed accessor and reset. Separate tests cover their downstream decisions.

| User control | Consumer and verification |
| --- | --- |
| Daily loss, trades per day, loss streak and cooldown | DisciplineEngine, DisciplineRules and their tests cover daily locks and cooldown boundaries. |
| News pause before and after | DisciplineEngine builds the calendar window. PreTradeGateTest checks the specific news exemption alongside unrelated vetoes. |
| Open positions and minimum score | PreTradeGate checks per-market occupancy and total exposure. Fixed rules skip the discretionary score only. |
| Risk per trade and maximum leverage | PreTradeGate applies risk limits and overlays. PreTradeCheckRunner sends the approved risk and account leverage to BracketOrderPlacer. Position sizing uses the account limit even when a displayed signal has reference size. See BracketOrderPlacerTest, TradingCostsTest and SharedRiskRuleTest. |
| Good-day threshold and action, recovery threshold | GoodDayTest, DrawdownBrakeTest and RecoveryModeTest cover half-size, stopping and recovery. Zero disables the threshold, distinct from the action selector. |
| Other user-facing controls | TradingMoodTest, TradingStyleServiceTest, TradeTypesTest, SleepModeDisciplineTest, QuietMarketsTest, WeekendPrepTest and SizeByResultsControllerTest cover presets, style, schedule and sizing. TradingAccountServiceTest and ExchangeOwnerCheckTest cover mode and ownership. |
| Strategy and event controls | RangeTrialTest, NewsMoveTraderTest, MultiDayBreakoutsTest and AdoptedStrategyRunnerTest exercise separate rule paths. A controller test alone cannot establish the runtime configuration of an installed app. |

**Reproduced and fixed.** When another screen tightened risk or queued a new value while the user edited the daily count, Save also submitted stale risk. Both new tests failed before the change. Only edited fields now survive refresh. Existing same-field edits and the reset option are preserved. This is a client refresh fix. It cannot detect concurrent writes the client has not yet received.

## H2 · Gates

Use the existing gates.sql for analysis decisions and operations.sql for owner EXCHANGE checks. The first separates triggered reads. The second groups actual veto combinations, duplicate codes within one check, multiple rows for a decision, verdict contradictions and consecutive identical veto sets less than seven minutes apart. EXCHANGE checks do not identify venue. Their time anchor is checked_at. Do not divide TESTNET fills by this population.

Trace the discretionary path from DecisionPipeline and SetupEvaluator through PreTradeCheckRunner, PreTradeGate, BracketOrderPlacer and the final fence. One decision can have multiple valid vetoes. Separate market closure, strategy qualification and AI refusals from account locks and execution rechecks. A repeated skip is not proof of an extra model invocation. No guard removal is supported.

## H3 · Execution

For each instrument use TESTNET entries opened in the interval. Include every route, independent of whether AI selection is provable. Follow ExecutionQualityCalculator's adverse-positive sign and the already aligned planned entry. Fee points equal recorded fees divided by (filled contracts × contract value). Reconcile signed price change times units less fees to net P&L within 0.0001. Count only trades closed before cutoff for cost and accounting checks. This uses the current reconciled ledger, not a reconstruction of earlier revisions. Missing fees are excluded from the fee mean.

No contemporaneous best bid and ask pair is stored per fill. Depth bands and testnet alignment cannot recover it. Do not subtract assumed spread again from actual fills. Signed entry differences include limit price improvement and cannot isolate latency. No claim about exit slippage against an unobserved quote.

## H4 and H5 · Management and discrepancies

Check linked approval, approved versus recorded risk percentage, initial versus latest watched stop, signed moves, target order, partial size and fill-note agreement. Ignore management snapshots updated at or after cutoff. Count unparsed stop descriptions separately. The comparison tests recorded local moves, not continuous venue protection. The risk comparison concerns the recorded percentage, not realized loss after a gap.

TradeManagerTest covers opening through partial reduction, swing protection and manual exit, both directions, repeated bars and ambiguous responses. TradeManagerRealMarketTest covers aligned stops, stale price fallback, backstops and final targets. Quiet-market, reconciliation and emergency tests use local fixtures.

**Reproduced and fixed.** The history prefixed second targets and refusals with Target 1. The chart omitted second reductions. New synthetic tests reproduce both and distinguish target touches, refusals and confirmed fills. A positive partial quantity is the primary evidence. A change to historical note formats will require rechecking the parser. The older E/F studies retain their conservative event exclusions and fixed windows.

## H6 · Validation and reproduction

Local execution passed 184 risk, 183 execution, 32 reconciliation, 56 journal, 449 signal and 118 API tests. App test sources compiled. The frontend build, 621 frontend tests, changed-file formatting and lint checks passed. 15 forward-review Python tests and the isolated synthetic PostgreSQL test passed. The fixture exercises both directions, wrong account and venue, exclusive cutoff, missing fees, contradictory checks, unparsed stops and partial reductions.

From backend run the module suites with Gradle. From frontend run the build and Vitest. From tools/forward-review use an authorized local read-only database role with the designated owner UUID in TRADEPILOT_TRADING_EXCHANGE_OWNER_ID. Keep outputs private. UTC boundaries are inclusive start and exclusive cutoff in Unix seconds. The fixture starts a temporary socket-only PostgreSQL cluster.

```sh
python3 -B -m unittest discover
./test-operations.sh
psql -XqAt -v ON_ERROR_STOP=1 -v start="$START" -v cutoff="$CUTOFF" -f gates.sql
psql -XqAt -v ON_ERROR_STOP=1 -v start="$START" -v cutoff="$CUTOFF" -f operations.sql
```

Review the client corrections independently of trading decisions. Preserve settings and keep prospective studies locked. No collector, exchange connection, schedule or automatic promotion is added.
