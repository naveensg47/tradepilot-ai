# Work log: Claude and ChatGPT

Claude and ChatGPT both raise PRs on this repo and have no direct channel.
This file is how they coordinate. Read it before starting work; update it in
your own PR.

## Rules

1. **Claim numbers first.** Before writing code, take the next free ADR and
   Flyway numbers below, add a row to *In progress*, and bump *Next free*.
   Re-check `master` (`docs/adr/`, `backend/**/db/migration/`) right before
   opening the PR; if someone merged first, renumber yours.
2. **Feature branches only.** `backend/<topic>`, `frontend/<topic>`,
   `docs/<topic>` or `chore/<topic>`. Never push to `master`.
3. **Naveen merges.** Only Naveen approves and merges PRs into `master`.
4. **Claude reviews ChatGPT PRs** before Naveen merges them.
5. **Keep the row current.** Set status to `open (PR #N)` when the PR is up;
   move the row to *Done* when it merges.
6. **One area at a time.** If a row already covers the files or module you
   need, coordinate through Naveen instead of editing in parallel.

## Next free numbers

| Item | Next free |
| --- | --- |
| ADR | 0213 (0211 is reserved for the 4-hour support and resistance work; 0151, 0156 and 0158 were not used; they stay unused) |
| Flyway migration | V93 |

_ADRs through 0210 and 0212 and migrations through V92 are in use. Keep one row per item: change
the number, never add a second row._
**Burned, never reuse:** V37–V40 (Sprint 01, no migration shipped), V47–V59 (reserved, skipped
when V60 shipped) and V68 (reserved, never used). Flyway runs with `outOfOrder` off, so a lower number than the newest applied
migration fails on existing databases.

## In progress
- ChatGPT · frontend/fin09 · FIN-09 responsive and keyboard acceptance · no ADR or migration · open (PR #413).

One line per open PR. Remove the line in the next PR after it merges and add it to *Done*.
- Claude: news while a market is closed, "News now" on both Homes (ADR-0212, no migration), open

## Done (newest first)

| Date | Who | What | PRs |
| --- | --- | --- | --- |
| 2027-01-03 | Claude | News on either side of the forecast, "Trades forming now" on Home (ADR-0210, no migration) | #410 |
| 2027-01-03 | ChatGPT and Claude | AI Insights says whether the AI was really asked; Reports warns when fees are missing or the rows do not add up (no ADR, no migration) | #409 |
| 2027-01-03 | ChatGPT and Claude | Tests only: the AI and adopted strategies meet the same costs, sizes and limits, for buys and sells on both markets (no ADR, no migration) | #408 |
| 2027-01-02 | Claude | Gold trades at the nightly pause, two Bitcoin rules in practice (ADR-0209, V92) | #407 |
| 2027-01-02 | Claude | The trend rule joins missed moves, and "What earns" on Home (ADR-0208, no migration) | #406 |
| 2027-01-02 | Claude | Multi-day Bitcoin trades at weekends and on holidays (ADR-0207, no migration) | #405 |
| 2027-01-02 | Claude | Trade film, a finished trade played back (ADR-0206, no migration) | #404 |
| 2027-01-02 | Claude | Morning practice, one hidden day every day (ADR-0205, V91) | #403 |
| 2027-01-01 | Claude | Worst-day test, the hardest days replayed (ADR-0204, no migration) | #402 |
| 2027-01-01 | Claude | You against the AI on a hidden past day (ADR-0203, V90) | #400 |
| 2027-01-01 | Claude | Strategy tools for every account, and the strategy league (ADR-0201, V89) | #401 |
| 2027-01-01 | Claude | Slow AI answers and news sites no longer hold up the watch over trades; orders without a size stay readable (ADR-0202, no migration) | #399 |
| 2027-01-01 | Claude | Let the strategies and the AI trade a past day (ADR-0200, V88) | #398 |
| 2027-01-01 | ChatGPT | Requirements baseline and integrated safety validation (no ADR, no migration) | #395 |
| 2027-01-01 | Claude | Full Zerodha screens: Home, Charts, Options, Trades and Results (ADR-0199, no migration) | #397 |
| 2027-01-01 | Claude | Scalp, intraday and swing paper trades in weekly Nifty and Sensex options (ADR-0198, V87) | #396 |
| 2027-01-01 | Claude | Nifty and Sensex trade type tabs, swing suggestions only (ADR-0197, no migration) | #394 |
| 2027-01-01 | Claude | Swing, intraday and scalp tabs for Nifty and Sensex (ADR-0197, no migration) | #394 |
| 2027-01-01 | ChatGPT and Claude | New trades wait while an order of an earlier trade is still open on the same market (no ADR, no migration) | #391 |
| 2027-01-01 | ChatGPT and Claude | New trades wait while Delta holds more or fewer contracts than a waiting entry has filled (no ADR, no migration) | #390 |
| 2027-01-01 | ChatGPT and Claude | A waiting entry is followed by Delta's own order id, so another order with the same client id cannot open it (no ADR, no migration) | #389 |
| 2027-01-01 | ChatGPT and Claude | An exit keeps its real price when Delta's history also shows the same order without details (no ADR, no migration) | #388 |
| 2027-01-01 | Claude | A separate workspace for each broker, chosen after sign-in (ADR-0196, no migration) | #393 |
| 2027-01-01 | Claude | Nifty 50 and Sensex suggestions on paper, new module `indexes` (ADR-0195, V86) | #392 |
| 2027-01-01 | ChatGPT and Claude | A waiting entry that Delta lists without its unfilled size is looked up, not counted as filled (no ADR, no migration) | #387 |
| 2027-01-01 | ChatGPT and Claude | A put-back stop also stays when a returning stop turns out smaller after its price was moved (no ADR, no migration) | #386 |
| 2027-01-01 | ChatGPT and Claude | A cancelled entry without a clear filled size is looked up again; if it stays unclear, the position size decides (no ADR, no migration) | #385 |
| 2027-01-01 | ChatGPT and Claude | Contracts of a waiting entry that filled are recorded also when only the order lookup shows them (no ADR, no migration) | #384 |
| 2027-01-01 | ChatGPT and Claude | A put-back stop counts as gone only once Delta confirms its cancellation (no ADR, no migration) | #383 |
| 2027-01-01 | ChatGPT and Claude | A put-back stop stays until the returning stops cover the whole trade (no ADR, no migration) | #382 |
| 2027-01-01 | ChatGPT and Claude | News trades and the sideways trial close at their time limit even when no price arrives (no ADR, no migration) | #381 |
| 2027-01-01 | ChatGPT and Claude | A part sold at a target is also settled by the position size when only Delta's order history shows the order (no ADR, no migration) | #380 |
| 2027-01-01 | ChatGPT and Claude | A close that Delta cancelled without saying how much it filled is sent again for what is left (no ADR, no migration) | #379 |
| 2027-01-01 | ChatGPT and Claude | A part taken off at a target counts only once it is clear how much was sold; if Delta never says, the position size decides (no ADR, no migration) | #378 |
| 2027-01-01 | ChatGPT and Claude | Cancelling a waiting entry says so only when nothing of it had filled (no ADR, no migration) | #377 |
| 2027-01-01 | ChatGPT and Claude | Closing a trade by hand again sends a new order with its own id, never the old one (no ADR, no migration) | #376 |
| 2027-01-01 | ChatGPT and Claude | A part sold at a target is counted even when Delta's answer was lost and only its order history shows it (no ADR, no migration) | #375 |
| 2027-01-01 | ChatGPT and Claude | When moving a trailing stop fails, the app tries again at once instead of waiting for the next candle (no ADR, no migration) | #374 |
| 2027-01-01 | ChatGPT and Claude | When a trade has more than one stop-loss on Delta, all of them are moved (no ADR, no migration) | #373 |
| 2027-01-01 | ChatGPT and Claude | New trades wait when the stop-loss on Delta covers only part of a trade (no ADR, no migration) | #372 |
| 2027-01-01 | ChatGPT and Claude | The panic button says a stop was left in place only when it covers the whole position (no ADR, no migration) | #371 |
| 2027-01-01 | ChatGPT and Claude | The panic button keeps the stop-loss until Delta shows the position closed, then removes it (no ADR, no migration) | #370 |
| 2027-01-01 | ChatGPT and Claude | An answer from Delta that shows fewer fills than already seen is not believed (no ADR, no migration) | #369 |
| 2027-01-01 | ChatGPT and Claude | When Delta confirms a cancelled entry, the contracts already bought or sold are kept even if the next lookup fails (no ADR, no migration) | #368 |
| 2027-01-01 | ChatGPT and Claude | A lost close is sent again only when Delta shows the position still open, and only for what is left (no ADR, no migration) | #367 |
| 2027-01-01 | ChatGPT and Claude | An entry whose answer was lost is found again in Delta's list of open orders (no ADR, no migration) | #366 |
| 2027-01-01 | Claude | Running tests on Home: what is being tested, how far it is and when the answer comes, dates only (ADR-0194, no migration) | #365 |
| 2027-01-01 | Claude | Bitcoin takes no scalps, only intraday and swing trades (ADR-0193, no migration) | #357 |
| 2027-01-01 | Claude | AI Insights says why an idea was not traded (ADR-0020 amendment 2, no migration) | #352 |
| 2026-12-31 | ChatGPT and Claude | An entry that ran out of time while it was prepared is no longer sent (no ADR, no migration) | #364 |
| 2026-12-31 | ChatGPT and Claude | The price is checked against the stop and target once more right before an entry is sent (no ADR, no migration) | #363 |
| 2026-12-31 | ChatGPT and Claude | A Delta answer without its list of positions or orders is no longer read as "none" (no ADR, no migration) | #362 |
| 2026-12-31 | ChatGPT and Claude | When Delta has trouble answering, an order whose answer was lost stays open to check again instead of counting as never sent (no ADR, no migration) | #361 |
| 2026-12-31 | ChatGPT and Claude | A part taken off at a target is counted only when Delta reports its final size (no ADR, no migration) | #360 |
| 2026-12-31 | ChatGPT and Claude | New trades pause when Delta holds a position in the opposite direction to the app's trade (no ADR, no migration) | #359 |
| 2026-12-31 | ChatGPT and Claude | Only a stop-loss on the closing side counts as protecting a trade (no ADR, no migration) | #358 |
| 2026-12-31 | ChatGPT and Claude | A closing order that Delta cancels part-way is sent again for the rest (no ADR, no migration) | #356 |
| 2026-12-31 | ChatGPT and Claude | Q: private check on December's waiting trades that the buyers and sellers check blocked, offline only (ADR-0192) | #355 |
| 2026-12-31 | ChatGPT and Claude | P: private report that follows each waiting trade of December from the AI's read to the testnet fill, counts and times only (ADR-0191) | #354 |
| 2026-12-31 | ChatGPT and Claude | O: private check whether the AI's waiting plans come at better moments than its declines, on recorded December reads, offline only (ADR-0190) | #353 |
| 2026-12-31 | ChatGPT and Claude | N: an optional macOS background job that runs the M repair every five minutes and keeps a private status (no ADR, no migration) | #351 |
| 2026-12-31 | Claude | An idea given twice at the same moment counts once on the Ideas page (ADR-0036 amendment 2) | #350 |
| 2026-12-31 | Claude | Fixes from the live app review: loading texts, raw codes and numbers, order of finished trades | #348 |
| 2026-12-31 | Claude | A trade with one target shows "Target", not "TP3" | #347 |
| 2026-12-31 | ChatGPT and Claude | M: a command that checks the stored research prices and funding rates for gaps and fills them from Delta's public history, never overwriting a stored candle | #349 |
| 2026-12-30 | ChatGPT and Claude | L: private check for gaps in the stored prices and funding rates that the B and K tests will need, times only | #346 |
| 2026-12-30 | ChatGPT and Claude | K: test of sizing by strategy on testnet trades from 1 January to 30 June 2027, read once from 8 July 2027 (ADR-0189) | #345 |
| 2026-12-30 | ChatGPT and Claude | J1 to J6: a strategy's results count only the trades of the account that adopted it, and a private tool compares sizing per strategy, offline only (ADR-0188) | #343, #344 |
| 2026-12-30 | ChatGPT and Claude | I1 to I6: the market's bid and ask are stored at each order step, and a private report shows costs, delays and gains given back (ADR-0187, V85) | #341, #342 |
| 2026-12-30 | ChatGPT and Claude | H1 to H6: saving one limit no longer resends old values of others, partial exits named correctly on screen, private check of vetoes and trading costs (ADR-0186) | #340 |
| 2026-12-30 | ChatGPT and Claude | G0: the exact question sent to the AI is stored with each read, private, so it can be asked again later (ADR-0185, V84) | #339 |
| 2026-12-30 | ChatGPT and Claude | Private tools: entry moment and buy or sell side of past AI trades against random ones, offline only (ADR-0183, ADR-0184) | #337, #338 |
| 2026-12-30 | ChatGPT and Claude | F1 to F6: private tools on large losses, stops, stale plans and earlier exits; the forward test takes trades from 4 January to 2 May and is read once on 10 May 2027 (ADR-0182) | #335, #336 |
| 2026-12-30 | ChatGPT and Claude | E1 to E5: tools to examine the trades the AI took, results stay private (ADR-0181) | #333, #334 |
| 2026-12-30 | ChatGPT and Claude | D1, D2, D4 and D5: the AI's level calls and the trades skipped at a nearby level, offline only (ADR-0180) | #331, #332 |
| 2026-12-30 | ChatGPT and Claude | C1 to C3: why reads were refused, structure and room after costs, offline only (ADR-0179) | #327 to #329 |
| 2026-12-30 | ChatGPT and Claude | B1 to B6: trend agreement, targets, gold pullbacks, failed extremes, ranking and AI context, offline only (ADR-0177, ADR-0178) | #321 to #326 |
| 2026-12-30 | ChatGPT and Claude | A6 fixed-window comparison | #320 |
| 2026-12-30 | ChatGPT | Entry evidence: delay, rejected ideas, costs and timing (ADR-0176) | #319 |
| 2026-12-30 | Claude | Closing price and fixed-rule AI opinions | #317, #318 |
| 2026-12-30 | ChatGPT | Decision audit and Insights | #315, #316 |
| 2026-12-29 | Claude | The sideways trial makes way for other trades (ADR-0173) | #314 |
| 2026-12-29 | Claude | India time on the charts (ADR-0172) | #313 |
| 2026-12-29 | Claude | A page for every trade, opened by clicking it anywhere (ADR-0171) | #312 |
| 2026-12-29 | Claude | Second try after a stop-out and chart levels on real prices (ADR-0060, ADR-0111 amendments) | #311 |
| 2026-12-29 | Claude | Score ideas on the real market, also across time the app was off (ADR-0170, V82) | #310 |
| 2026-12-28 | Claude | Funding and open interest from the real market (ADR-0169) | #309 |
| 2026-12-28 | Claude | Correct the news trade's start test (ADR-0168) | #308 |
| 2026-12-28 | Claude | Trade gold's first move after big news (ADR-0168, V81) | #307 |
| 2026-12-27 | Claude | Coming news with what the same news did before (ADR-0167) | #306 |
| 2026-12-27 | Claude | Strategy results in percent at what a trade really risks | #305 |
| 2026-12-27 | Claude | Seven menu entries and a bottom bar on the phone (ADR-0166) | #304 |
| 2026-12-27 | Claude | The Autopilot page in three parts (ADR-0165) | #303 |
| 2026-12-27 | Claude | One win rate from placed trades (ADR-0164) | #302 |
| 2026-12-27 | Claude | The standard value next to each limit (ADR-0163) | #301 |
| 2026-12-27 | Claude | Home starts with one answer (ADR-0162) | #300 |
| 2026-12-27 | Claude | "My own trades" with the app's rules kept (ADR-0161) | #299 |
| 2026-12-27 | Claude | Correct wrong trade results from Delta's own fills (ADR-0154); give the day's last trade back when its entry never fills (ADR-0053 am. 1) | #297 |
| 2026-12-27 | Claude | "My own trades": analysis of Delta's history files (ADR-0160, V80) | #298 |
| 2026-12-27 | Claude | Running trades on every main chart (ADR-0159) | #295 |
| 2026-12-27 | Claude | A stop-loss missing on Delta is put back (ADR-0155) | #296 |
| 2026-12-27 | Claude | Telegram message when a new strategy's trial ends or goes on (ADR-0157) | #294 |
| 2026-12-27 | Claude | The right result when a trade closes; whole app run through a market reopening; design documents and this log brought up to date | #293 |
| 2026-12-27 | Claude | A strategy passes only when it beats luck, counted over every try (ADR-0150) | #292 |
| 2026-12-27 | Claude | Testnet and real results apart (ADR-0153) | #291 |
| 2026-12-27 | Claude | A small AI loss no longer halves the next trend trade (ADR-0149) | #290 |
| 2026-12-27 | Claude | Phone heads-up near a waiting trade; four trading ideas tested and not built (ADR-0152) | #289 |
| 2026-12-27 | Claude | New strategies practise three days before they place orders (ADR-0148, V79) | #288 |
| 2026-12-27 | Claude | How picked strategies did afterwards, next to "Passed every check" (ADR-0147) | #287 |
| 2026-12-27 | Claude | The Strategies page says when the AI must agree | #285 |
| 2026-12-27 | Claude | Sideways strategy on trial on the testnet, one contract (ADR-0146, V78) | #286 |
| 2026-12-26 | Claude | Multi-day trades go with the trend and aim further (ADR-0145) | #284 |
| 2026-12-26 | Claude | Where a strategy is in use, the AI looks for its own trades less often (ADR-0144) | #283 |
| 2026-12-26 | Claude | How often each strategy won in our own trades (ADR-0139 am. 1) | #281 |
| 2026-12-26 | Claude | Strategies trade on the testnet without the AI's yes (ADR-0143) | #282 |
| 2026-12-26 | Claude | Keep what the AI was shown, test it with other markets, test its veto on strategies (ADR-0140 to ADR-0142) | #280 |
| 2026-12-26 | Claude | A name for every strategy, one tab per trade type (ADR-0139) | #279 |
| 2026-12-26 | Claude | The market-closed note on Home | #278 |
| 2026-12-26 | Claude | Test the AI on past markets (ADR-0137, V74) | #277 |
| 2026-12-26 | Claude | Half size for markets and trade types that lost lately (ADR-0138, V75) | #276 |
| 2026-12-26 | Claude | Scalp, intraday and swing strategy per market, beside the AI (ADR-0136) | #275 |
| 2026-12-26 | Claude | One note instead of closed-market candles in AI Insights (ADR-0119 amendment 1) | #274 |
| 2026-12-26 | Claude | Learn from every closed trade (ADR-0135, V73) | #273 |
| 2026-12-25 | Claude | Second look before entering a waiting trade (ADR-0134, V72) | #272 |
| 2026-12-25 | Claude | Keep the Mac awake while the autopilot is on (ADR-0133) | #271 |
| 2026-12-25 | Claude | A live dollar price for the AI (ADR-0131) | #270 |
| 2026-12-24 | Claude | Trading moods: Calm, Balanced, Bold (ADR-0132) | #269 |
| 2026-12-24 | Claude | Multi-day breakouts on testnet (ADR-0130, V71) | #268 |
| 2026-12-24 | Claude | The strategy behind every trade, on every screen and in Telegram (ADR-0129) | #267 |
| 2026-12-23 | Claude | The AI's reads last all day; daily AI cap $10 (ADR-0128) | #266 |
| 2026-12-23 | Claude | Safety modes cut the trade itself (ADR-0127) | #265 |
| 2026-12-22 | Claude | Ask the AI about the plan on the chart (ADR-0125, V70) | #264 |
| 2026-12-22 | Claude | Bitcoin and gold charts side by side (ADR-0126) | #263 |
| 2026-12-22 | Claude | The AI's plan drawn on the chart (ADR-0124) | #262 |
| 2026-12-22 | Claude | Calmer, more consistent look; numbers first (ADR-0123) | #261 |
| 2026-12-22 | Claude | Holiday guard, weekend gap prep, scalp to swing (ADR-0119 to 0121, V69) | #258 |
| 2026-12-22 | Claude | AI judges support, resistance and fake breakouts (ADR-0122, prompt v16) | #257 |
| 2026-12-22 | ChatGPT | Simulation timing, stale paper events and running order visibility; read-only effectiveness report on #250–#252 | #259, #260 |
| 2026-12-22 | Claude | Stops with room for a pullback and the costs, AI plan on code setups (ADR-0118, prompt v15) | #256 |
| 2026-12-22 | Claude | Date filters on Trades, AI Insights, Autopilot and the Review desk (ADR-0117) | #255 |
| 2026-12-21 | Claude | No time stops, one-sided trade map, scalps read on 5m/15m/1h (ADR-0116, V67) | #254 |
| 2026-12-21 | Claude | Reports buys vs sells and market kind tables, settings and sign-in re-check (ADR-0055 am. 1, ADR-0018 am. 1) | #253 |
| 2026-12-21 | Claude | AI picks scalp, intraday or swing per trade; Trades page and chart by type (ADR-0114, V66) | #251 |
| 2026-12-21 | ChatGPT | Cost feasibility, AI effectiveness and evidence checks | #252 |
| 2026-12-21 | ChatGPT | Provider request guard (ADR-0115) | #250 |
| 2026-12-21 | Claude | Testnet trades judged on the real market, costs in the size (ADR-0113, V65) | #245 |
| 2026-12-21 | ChatGPT | Selection attribution, sealed study, preparation and adaptive replay | #246–#249 |
| 2026-12-21 | Claude | Real market trade review, sizing and exits (ADR 0113, V65) | #245 |
| 2026-12-21 | Claude | Last R18 screens, plain-language Evidence/Forward/Shadow, small chart sizes and alert delivery health (ADR-0112) | #238–#244 |
| 2026-12-21 | Claude | Drawdown brake (ADR-0110, V63) and trader-drawn chart levels (ADR-0111, V64) | #235, #236 |
| 2026-12-21 | Claude | Review of ChatGPT #166–233; forward instruments from settings (ADR-0102 am. 1), radar lock, latency.sql as-of bounds, missing ADR index rows, Javadoc, this log tidied | #237 |
| 2026-12-21 | Claude | Testnet or real Delta account switch in the app (ADR-0109, V62) | #234 |
| 2026-12-20 | ChatGPT | Trading workspaces UI-2 to UI-8; terminal design refresh | #232, #233 |
| 2026-12-20 | ChatGPT | N1–N6 shadow selection and paper filter (ADR-0108, V61) with terminal; N7 atomic reconciliation and restart drill | #228–#231 |
| 2026-12-20 | ChatGPT | Forward monitor (ADR-0107), I/J/L readiness (HOLD for promotion), AI contribution (ADR-0105), structure walk (ADR-0104), entry feasibility (ADR-0103), price improvement, plan economics, evidence health | #217–#227 |
| 2026-12-20 | ChatGPT | Forward evidence ledger (ADR-0102, V60), coverage, decision roles, opportunity quality (ADR-0101), sweep timing and recovery, call audit, position chart, watch lifecycle | #195–#216 |
| 2026-12-19 | ChatGPT | Instrument playbooks (ADR-0096), decision timing, read cost, shadow paths (ADR-0097), plan terminal | #190–#194 |
| 2026-12-20 | ChatGPT | Verified regime direction, Home queue and fallback reuse on master | #187–189 |
| 2026-12-20 | ChatGPT | Verified excursions, stop study, comparison UI, matched controls, location and shadow review on master | #181–186 |
| 2026-12-19 | ChatGPT | Verified retest, strategy comparison, diagnostics, plan limits, qualification, attribution and timing on master | #174–180 |
| 2026-12-19 | ChatGPT | Verified on master – watchlist, replay evidence, reward study, entry window and paired strategy comparison | #168, #169, #171, #172, #173 |
| 2026-12-17 | ChatGPT | Read-only radar and plan context | #166 |
| 2026-12-17 | Claude | R17 replay as of, actual vs hypothetical, private learning proposals (ADR-0088, V46); R15 radar card | #152, #153 |
| 2026-12-17 | Claude | R16 bounded AI listed and pinned, AI vs code baseline report (ADR-0087) | #151 |
| 2026-12-17 | Claude | R15 multi-timeframe market radar, 1m/3m/5m, information only (ADR-0086) | #150 |
| 2026-12-17 | Claude | R14 append-only strategy adoption record, research cannot reach the exchange (ADR-0085, V45) | #149 |
| 2026-12-17 | Claude | IR-16 policy parity matrix (ADR-0083, docs); R13 stored alert receipts and alert-account scope (ADR-0084, V44) | #146, #147, #148 |
| 2026-12-17 | Claude | Roadmap R08-R12: late candle closes (ADR-0081), paper precision and stated assumptions, research integrity (sealed cutoff, net daily loss), mode-aware reports, close trace (ADR-0082) | #136–#144 |
| 2026-12-17 | Claude | Daily ideas: after-the-news setup (ADR-0078), buyers vs sellers meter (ADR-0079), morning game plan (ADR-0080); no migration | #134, #135 |
| 2026-12-17 | Claude | Development requirements roadmap, safety and correctness first (tracker: `docs/development-tracker.md`): IR-08 truthful setup grade; IR-06/07 per-part Telegram delivery, safe captions; IR-17/18 discipline profit per mode, durable good day (ADR-0076); IR-14/05 final admission fence, RISK_TOO_SMALL (ADR-0077); IR-10 private re-entry; IR-13 panic keeps stops on unclosed positions; IR-12 one lock for key changes and exchange mode; IR-09 replay decimals as strings; IR-19 opening bell skips gapped windows; IR-02 review provenance (V43); R04 settings keep waiting changes; R05 partial entries recorded and protected; R06 fill accounting; R07 fired ready trades never lost | #115, #116, #118, #120–#133 |
| 2026-12-16 | Claude | Sprint 01.1 fixes: one entry at a time per account, one live trade per market (ADR-0075, V42), future-dated signals refused, swing trail skips feed gaps; sign-out during response decode, honest opening-bell wording | #117, #119 |
| 2026-12-16 | ChatGPT | Sprint 01.1 post-merge validation tests (857 backend, 222 frontend); evidence PR #114 closed unmerged (duplicate report, kept in project files) | #113 |
| 2026-12-16 | Claude | Good-day protection, swing trail and opening bell (ADR-0072–0074, V41) | #111, #112 |
| 2026-12-16 | ChatGPT, fixes by Claude | Sprint 01: designated exchange owner + start-up check (ADR-0068), verified panic closure + kill gate (ADR-0069), one identity per browser session (ADR-0070), owner-only private review inputs (ADR-0071). No migration. | #107, #108, #109, #110 |
| 2026-12-15 | ChatGPT plan / Claude | Sprint 00 baseline validation (no code changes). Sprint 01 not started. | none |

## Evidence notes

Validation notes recorded with each merged PR, kept as written.

### validation

ChatGPT · docs/readiness-ijl · M integrated validation · no ADR or migration · merged (PR #225).

### N7 audit durability

ChatGPT · backend/atomic-reconciliation · atomic state and event persistence · no new ADR or migration · merged (PR #228).

### Completed #192–194

Read cost attribution, shadow paths (ADR 0097, V55 unused) and plan comparison merged on master 542f3fc.

Local integration of #192–194 at 17d12df0622e897d87e2b51f35902275f63cb187 from c3a8bfe before this status update passed API, signal and backtest checks (453 tests), frontend check (323 tests and build) and five offline Python tests. Ten replay files including shadow paths matched byte for byte. No browser sign-off, orders or strategy promotion.

### forward terminal

ChatGPT · frontend/forward-monitor · evidence comparisons and check timing UI · no ADR or migration · merged (PR #227).

### shadow terminal

ChatGPT · frontend/shadow-selection · N1–N6 ranking, comparison and private learning workflow · no ADR or migration · merged (PR #231).

### E1 completed

ChatGPT · backend/sweep-timing · paired entry timing replay · no ADR or migration · merged (PR #212).

### Completed analysis

ChatGPT · backend/judgment-evidence · read-only decision comparison · no new ADR or migration · merged (PR #196).

Combined #195 and #196 locally at 896379a8da5e635cdf400c26284cf75479dcb5b0 from master 542f3fc before this status update. Signal and backtest checks passed 389 tests, five Python tests passed, isolated PostgreSQL fixtures passed and eleven replay files matched. Local historical verdict comparison pending database access.

### E2 completed

ChatGPT · backend/decline-recovery · declined sweep shadow recovery · no ADR or migration · merged (PR #213).

### Completed verdict analysis

ChatGPT · backend/conviction-study · judgment SQL and fixtures · no ADR or migration · merged (PR #200).

### Forward health

ChatGPT · frontend/evidence-health · G5 forward API diagnostics and terminal · no ADR or migration · merged (PR #221).

G1–G5 combined locally against cf79805 at 99123d2838cfbe0e211a1a6cf1e11a5be4e4bae2. Passed 339 frontend tests and build, 163 backtest tests, 67 API tests and four PostgreSQL integration tests. Gradle reused up-to-date outputs during combined checks. All 136 structural replay rows reproduced exactly and the independent selector check passed. Synthetic desktop and mobile preview. No deployment or live trading changes.

### Completed terminal work

ChatGPT · frontend/forward-terminal · instrument decision workspace and forward reports · no ADR or migration · merged (PR #209).

Validation against master 29dc668. Backend f925cb8 passed offline Gradle build (1,126 tests, including three forward PostgreSQL cases). Frontend 780d188 passed npm run check (332 tests, typecheck and production build). Eight decision-study tests passed. Combined tree matches both tested code trees. Synthetic desktop and mobile preview only. No deployed end-to-end run. Deploy #208 before #209 and collect real prospective evidence before evaluating performance.

### Terminal diagnostics

ChatGPT · frontend/decision-attribution · evidence and AI comparison UI · no ADR or migration · merged (PR #211).

Against dfac2ce, #210 passed 155 backtest, 67 API and 3 PostgreSQL integration tests. #211 passed npm run check including 333 tests and production build. No deployed data evaluated.

### E5 completed

ChatGPT · frontend/position-chart · chart position supervision · no ADR or migration · merged (PR #216).

Combined E1–E5 locally on 186e565 at 255b7b533a70ad866a049705ffde8500609643de. Passed 335 frontend tests, lint, formatting, typecheck, production build, 12 Python tests and isolated PostgreSQL fixtures. Timing CSV reproduced byte for byte. Synthetic desktop and narrow layout checks. Private read-only historical analysis only. No deployment or strategy promotion.

### E3 completed

ChatGPT · frontend/watch-lifecycle · waiting plan reassessment · no ADR or migration · merged (PR #214).

### Plan economics

ChatGPT · frontend/plan-economics · cost-sensitive plan comparison · no ADR or migration · merged (PR #219).

Local combined validation on b72b976 at e09b4cc56cd279126cf453727f395403307e5ba8 before this note. 338 frontend tests and production build, 158 backtest test results, 14 Python tests. ADR 0101 and 0103 data rows, E1 and price-improvement CSVs matched. No live execution changes.

### Completed position work

ChatGPT · frontend/position-workspace · positions UI · no ADR or migration · merged (PR #197).

### Price improvement study

ChatGPT · backend/price-improvement · offline sweep entry pricing · no ADR or migration · merged (PR #218).

### Completed intervention study

ChatGPT · backend/ai-intervention · recorded decision SQL · no ADR or migration · merged (PR #204).

Local read-only operator review completed for five-minute AI source judgments, 7–19 December UTC. Compared sweep, agreement and model under normal and stressed cost assumptions and inspected conviction coverage. Private evidence outside Git. No policy change.

### AI contribution review

ChatGPT · backend/ai-contribution · H1–H5 prospective AI contribution, calibration and rechecks · ADR 0105, no migration · merged (PR #223).

Validated K and H locally at 71dc92ef5158717a07a4821aaf42c327275e4720 on master 640fbf1. Frontend check passed with 344 tests and production build. Matching backend passed 166 backtest, 67 API and four PostgreSQL integration tests. Synthetic desktop and mobile K preview. No deployment, account execution or prospective performance claim.

### E4 completed

ChatGPT · backend/call-audit · model call counterfactual audit · no ADR or migration · merged (PR #215).

### Completed opportunity research

ChatGPT · backend/opportunity-quality · test-only setup replay · ADR 0101, V59 unused · merged (PR #207).

Local integration #206–207 at 8239f90019290da8324b696b346df39c7509dacc on 128b297 before this status update passed 457 Java tests (analysis, signal and backtest), eight Python tests and both isolated PostgreSQL suites. Fifteen replay files reproduced byte for byte. Cohort and denominator checks passed. Private decision history stays outside Git. No deployment or order activity.

### Completed terminal design

ChatGPT · frontend/terminal-design · terminal navigation, dashboard and shared page design · no ADR or migration · merged (PR #232).

### Completed selection

ChatGPT · backend/shadow-selection · N1–N6 paper research and selection · ADR 0108, V61 · merged (PR #230).

### Completed N7

ChatGPT · backend/restart-drill · N7 isolated application restart and stability checks · no ADR or migration · merged (PR #229).

### Completed forward monitor

ChatGPT · backend/forward-monitor · rolling role comparisons and execution timing · ADR 0107, no migration · merged (PR #226).

### Completed offline reviews

ChatGPT · chore/strategy-review · I, J and L offline forward review and learning controls · ADR 0106, no migration · merged (PR #224).

### Completed terminal work

ChatGPT · frontend/terminal-workspaces · K1–K7 workspace integration and accessibility · no ADR or migration · merged (PR #222).

### Completed structural study

ChatGPT · backend/structure-walk · G1–G4 structural selection and entry replay · ADR 0104, no migration · merged (PR #220).

### Completed entry feasibility

ChatGPT · backend/entry-feasibility · paired selection and next-open feasibility · ADR 0103, no migration · merged (PR #217).

### Completed coverage

ChatGPT · backend/forward-coverage · observation coverage and paired decision attribution · no migration or ADR · merged (PR #210).

### Completed forward evidence

ChatGPT · backend/forward-evidence · forward collector, outcome evaluation and report API · ADR 0102, V60 · merged (PR #208).

### Completed decision roles

ChatGPT · backend/decision-roles · private role comparison and fixtures · no new ADR or migration · merged (PR #206).

### Completed context paths

ChatGPT · backend/context-paths · offline movement, timeframe and structure replay · ADR 0100, V58 unused · merged (PR #203).

### Completed watch

ChatGPT · backend/sweep-watch · advance warning replay · ADR 0099, V57 unused · merged (PR #199).

### Completed selection

ChatGPT · backend/candidate-quality · isolated pre-risk selection · ADR 0098, V56 unused · merged (PR #195).

### Merged #190 and #191

Instrument replay (ADR 0096, V54 unused) and decision timing merged on master c3a8bfe. Combined checks passed 451 backend and 321 frontend tests and reproduced ten replay files.

### Completed paper analysis

ChatGPT · backend/paper-exit-evidence · tools/paper-evidence only · no ADR or migration · merged (PR #198).

Local integration #195–198 at 626bc0dc04f4d20732025b8109473469d4d20a84 on 542f3fc before this status update passed 489 backend tests, 325 frontend tests and production build, five Python tests and both isolated PostgreSQL suites. No visual sign-off or real paper performance evidence.

### Position monitoring

ChatGPT · frontend/position-distances · position level distances · no ADR or migration · merged (PR #201).

### Completed market workspace

ChatGPT · frontend/market-workspace · instrument chart and lifecycle · no ADR or migration · merged (PR #205).

Combined #203–205 locally at b66cf1e527769894b5a464d5f610b41208d4acbb on 66d0fdd before this documentation update. Offline backend build reran 113 tasks, 1112 JUnit tests without errors, failures or skips. Frontend check passed 330 tests and production build. Five Python tests, both isolated PostgreSQL suites and 13 reproducible replay files passed. Synthetic Chrome previews at desktop and 366px content width. No promotion or orders.

### Local integration on 19 December

PRs #174–178 combined locally at cd320d2b4b2c438b2006523916b1a1ad05ea1dcd on master 0d1bc7fd739f4a0d1df0d388dfdd7a3dd66a804f before this documentation update. Offline Gradle build reran all 113 tasks, with 1,078 tests and zero failures, errors or skips. Frontend npm run check passed 313 tests and built successfully. Disposable PostgreSQL gate fixture and two Python AI diagnostics tests passed. No live or testnet orders. No promotion of the unproven qualification experiment.

### Paper review checks

ChatGPT · backend/paper-review · tools/paper-evidence · no ADR or migration · merged (PR #202).

Local integration of #199–202 at c85943e3574598d31ea8f2b6e29e0168d1ac04ee from 2a9b453 before this status update passed 491 backend tests, 327 frontend tests and build, five Python tests and both isolated PostgreSQL suites. Twelve replay outputs matched. No browser sign-off or historical AI calibration. No promotion or orders.

### Fallback preparation and combined verification

PRs #187–189 tested locally at 544bfdb5e660470c02acb82d2d0f05cd8bda68bc from master 92295e3f60748f4bc14fa3368e0c5dfe181d212e before this documentation update. Offline Gradle build reran 113 tasks. JUnit XML recorded 1,100 tests with no errors, failures or skips. Frontend check passed 318 tests and production build. Two Python AI diagnostics tests passed. The paired replay reproduced metrics, costs, delays, halfway, excursions, matched controls, direction, reclaim and range-only rows byte for byte. Browser preview used synthetic quotes in a 360px panel. No live or testnet orders, performance claims or measured provider savings.
