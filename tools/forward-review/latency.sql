-- One check per row before aggregation. No account identifiers in output.
-- As of :'until': checks, fills and closes recorded later are left out, so a past window is not
-- coloured by what happened after it.
BEGIN READ ONLY;
WITH sources AS (
 SELECT DISTINCT f.decision_id, a.decided_at, f.symbol
 FROM forward_evidence f JOIN analysis_run a ON a.id=f.decision_id AND a.symbol=f.symbol
 AND a.timeframe='5m' AND a.candle_open_time=f.entry_at-interval '10 minutes'
 WHERE f.symbol=:'symbol' AND f.entry_at>=:'since' AND f.entry_at<:'until'
), links AS (
 SELECT 'direct' route, decision_id, decided_at, symbol FROM sources
 UNION
 SELECT 'plan',r.fired_decision_id,s.decided_at,s.symbol FROM sources s JOIN ready_trade r
 ON r.source_decision_id=s.decision_id AND r.symbol=s.symbol
 WHERE r.re_entry_of_trade IS NULL AND r.fired_decision_id IS NOT NULL
), checks AS (
 SELECT l.route,c.trading_mode,c.id,c.allowed,l.decided_at,c.checked_at,
 CASE WHEN c.allowed THEN min(coalesce(t.opened_at,s.activated_at)) END AS filled,
 bool_or(coalesce(t.status,s.status)='EXPIRED') expired,
 max(s.result_r) FILTER(WHERE c.allowed AND s.activated_at>=c.checked_at
 AND s.closed_at<:'until'::timestamptz
 AND s.status IN ('STOPPED','TARGET_HIT','TIMED_OUT')) paper_r,
 sum(t.pnl) FILTER(WHERE t.status='CLOSED' AND t.closed_at<:'until'::timestamptz) pnl
 FROM links l JOIN pre_trade_check c ON c.decision_id=l.decision_id
 LEFT JOIN trade t ON t.pre_trade_check_id=c.id AND t.user_id=c.user_id
 AND c.trading_mode='EXCHANGE' AND t.symbol=l.symbol
 AND (t.opened_at IS NULL OR t.opened_at<:'until'::timestamptz)
 LEFT JOIN signal s ON c.trading_mode='PAPER' AND s.analysis_run_id=c.decision_id
 AND s.symbol=l.symbol AND s.timeframe='5m'
 AND (s.activated_at IS NULL OR s.activated_at<:'until'::timestamptz)
 WHERE c.user_id=:'account' AND c.checked_at<:'until'::timestamptz
 GROUP BY l.route,c.trading_mode,c.id,c.allowed,l.decided_at,c.checked_at
)
SELECT route,trading_mode,CASE WHEN NOT allowed THEN 'blocked' WHEN filled IS NULL THEN
 CASE WHEN expired THEN 'expired' ELSE 'unfilled' END
 WHEN filled<checked_at OR checked_at<decided_at THEN 'clock_error'
 WHEN filled-checked_at>interval '1 minute' THEN 'over_60s' ELSE 'within_60s' END AS result,
 count(*) samples,count(paper_r) paper_closed,sum(paper_r) paper_r,count(pnl) exchange_closed,sum(pnl) realized,
 percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM checked_at-decided_at))
 FILTER(WHERE checked_at>=decided_at) decision_check_s,
 percentile_cont(0.95) WITHIN GROUP (ORDER BY extract(epoch FROM filled-checked_at))
 FILTER(WHERE filled>=checked_at) check_fill_p95_s,
 percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM filled-decided_at))
 FILTER(WHERE filled>=checked_at AND checked_at>=decided_at) decision_fill_s
FROM checks GROUP BY 1,2,3 ORDER BY 1,2,3;
COMMIT;
