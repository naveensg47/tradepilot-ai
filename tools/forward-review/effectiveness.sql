-- Issuance cohorts, all signal simulations. No account joins or routing assertions.
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL statement_timeout = '30s';
WITH cohort AS (
  SELECT s.id, s.symbol, coalesce(s.trading_style,'UNASSIGNED') style, s.setup_type setup,
    CASE WHEN activated_at < to_timestamp(:cutoff) THEN activated_at END filled,
    a.decided_at,
    CASE WHEN closed_at < to_timestamp(:cutoff) THEN closed_at END exited,
    result_r, risk_per_unit, entry_price, exit_price
  FROM signal s JOIN analysis_run a ON a.id=s.analysis_run_id
  WHERE s.symbol IN ('BTCUSD','XAUTUSD')
    AND s.created_at >= to_timestamp(:start) AND s.created_at < to_timestamp(:cutoff)
), priced AS (
  -- ForwardModel and ForwardReports.Check.net, including flat eight-hour funding.
  SELECT *, CASE WHEN exited >= filled AND filled >= decided_at AND risk_per_unit > 0 AND exit_price > 0 THEN
    (CASE symbol WHEN 'BTCUSD' THEN 2 ELSE 0.12 END
      + (entry_price+exit_price)*1.18*(CASE symbol WHEN 'BTCUSD' THEN .0005 ELSE .0001 END)
      + entry_price*.0001*(floor(extract(epoch from exited)/28800)
                         - floor(extract(epoch from filled)/28800))) / risk_per_unit END friction
  FROM cohort
), curve AS (
  SELECT *, result_r-friction net,
    sum(result_r-friction) OVER (PARTITION BY symbol,style,setup ORDER BY exited,id) equity
  FROM priced
), peaks AS (
  SELECT *, greatest(0,max(equity) OVER (PARTITION BY symbol,style,setup ORDER BY exited,id)) peak
  FROM curve
)
SELECT row_to_json(summary) FROM (
 SELECT symbol,style,setup,count(*) issued,count(filled) activated,
   percentile_cont(.5) WITHIN GROUP (ORDER BY extract(epoch FROM filled-decided_at)) median_seconds,
   count(*) FILTER (WHERE filled IS NULL AND exited IS NOT NULL) unfilled_closed,
   count(*) FILTER (WHERE filled IS NOT NULL AND exited IS NULL) running,
   count(*) FILTER (WHERE filled IS NOT NULL AND exited IS NOT NULL AND net IS NULL) unpriced,
   count(net) scored,count(*) FILTER (WHERE net>0) wins,
   sum(result_r) FILTER (WHERE net IS NOT NULL) gross_r,
   sum(net) net_r,sum(result_r-1.5*friction) stressed_r,
   max(peak-equity) FILTER (WHERE net IS NOT NULL) max_drawdown_r
 FROM peaks GROUP BY symbol,style,setup ORDER BY symbol,style,setup
) summary;
ROLLBACK;
